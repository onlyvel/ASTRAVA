package dev.astrava.platform

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import dev.astrava.net.Http
import dev.astrava.net.UrlPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest

/**
 * Project icons and screenshots: fetched only from the hosts [policy] allows,
 * size-capped, decoded no larger than they are shown, and kept on disk.
 */
class RemoteImages(private val directory: File, private val policy: UrlPolicy) {
    private val memory = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }
    // A low-memory phone decodes only a couple of pictures at once.
    private val slots = Semaphore(3)

    fun cached(url: String, maxSide: Int): Bitmap? = memory.get("$maxSide $url")

    suspend fun load(url: String, maxSide: Int): Bitmap? = cached(url, maxSide) ?: slots.withPermit {
        withContext(Dispatchers.IO) {
            runCatching { decode(bytes(url) ?: return@withContext null, maxSide) }.getOrNull()
                ?.also { memory.put("$maxSide $url", it) }
        }
    }

    private fun bytes(url: String): ByteArray? {
        val name = MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
            .joinToString("") { "%02x".format(it) }
        val file = File(directory, name)
        if (file.isFile) return file.readBytes()
        val bytes = Http.open(url, policy).use { response ->
            if (response.code != 200) return null
            val output = ByteArrayOutputStream()
            response.stream().use { input ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                    if (output.size() > MAX_BYTES) return null
                }
            }
            output.toByteArray()
        }
        runCatching {
            directory.mkdirs()
            file.writeBytes(bytes)
            trim()
        }
        return bytes
    }

    private fun decode(bytes: ByteArray, maxSide: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = BitmapFactory.Options()
        options.inSampleSize = generateSequence(1) { it * 2 }
            .first { maxOf(bounds.outWidth, bounds.outHeight) / (it * 2) < maxSide }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    /** Oldest pictures go first once the folder grows past its budget. */
    private fun trim() {
        val files = directory.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        var total = 0L
        for (file in files) {
            total += file.length()
            if (total > DISK_BUDGET) file.delete()
        }
    }

    private companion object {
        const val MAX_BYTES = 4 * 1024 * 1024
        const val DISK_BUDGET = 24L * 1024 * 1024
    }
}
