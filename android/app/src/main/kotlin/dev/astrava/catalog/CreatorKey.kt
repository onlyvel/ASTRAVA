package dev.astrava.catalog

import dev.astrava.github.Repository
import java.io.File
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * This installation's proof of being a creator. The secret stays in ASTRA's private
 * storage; only its hash is committed to a repository, which takes write access.
 */
class CreatorKey(private val file: File) {
    fun value(): String = synchronized(this) {
        runCatching { file.readText().trim() }.getOrNull()?.takeIf { KEY.matches(it) } ?: run {
            val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val created = hex(bytes)
            file.parentFile?.mkdirs()
            file.writeText(created)
            created
        }
    }

    fun exists(): Boolean = file.isFile

    /** The line that goes into `.astra-verify`. */
    fun verificationLine(): String =
        "astra-verify=" + hex(MessageDigest.getInstance("SHA-256").digest(value().toByteArray()))

    /** GitHub's "new file" page with the name and content already filled in. */
    fun newFileUrl(repository: Repository): String =
        "${repository.ref.webUrl}/new/${encode(repository.defaultBranch).replace("%2F", "/")}" +
            "?filename=${encode(FILE_NAME)}&value=${encode(verificationLine() + "\n")}"

    private fun encode(text: String) = URLEncoder.encode(text, "UTF-8").replace("+", "%20")

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }

    companion object {
        const val FILE_NAME = ".astra-verify"
        private val KEY = Regex("[0-9a-f]{64}")
    }
}
