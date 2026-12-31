package dev.astrava.instances

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.UUID
import java.nio.file.Files

/**
 * Manages ASTRA-owned instance metadata and isolated directories.
 *
 * This class never opens Minecraft's private data directory and never copies
 * files from the installed Minecraft package. INSTALLED_REFERENCE is metadata
 * obtained from PackageManager only.
 */
class InstanceManager(context: Context) {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val instancesRoot = File(appContext.filesDir, ROOT_DIRECTORY)
    private val lock = Any()

    data class StorageLayout(
        val root: File,
        val files: File,
        val cache: File,
        val config: File,
        val content: File
    )

    fun list(): List<InstanceRecord> = synchronized(lock) {
        readRecords().sortedWith(
            compareByDescending<InstanceRecord> { it.isDefault }
                .thenBy { it.name.lowercase() }
        )
    }

    fun selected(): InstanceRecord = synchronized(lock) {
        val records = readRecords()
        val selectedId = preferences.getString(KEY_SELECTED_ID, null)
        records.firstOrNull { it.id == selectedId }
            ?: records.firstOrNull { it.isDefault }
            ?: ensureDefaultLocked()
    }

    /** Creates an ASTRA metadata-only instance with its own private directories. */
    @Throws(IOException::class, IllegalArgumentException::class)
    fun create(name: String): InstanceRecord = synchronized(lock) {
        val cleanName = validateName(name)
        val records = readRecords()
        require(records.none { it.name.equals(cleanName, ignoreCase = true) }) {
            "An instance with this name already exists."
        }
        val now = System.currentTimeMillis()
        val record = InstanceRecord(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            versionName = null,
            sourceKind = InstanceRecord.SourceKind.METADATA_ONLY,
            createdAtEpochMs = now,
            updatedAtEpochMs = now
        )
        ensureStorage(record.id)
        writeRecords(records + record)
        record
    }

    @Throws(IOException::class, IllegalArgumentException::class)
    fun rename(id: String, name: String): InstanceRecord = synchronized(lock) {
        val cleanName = validateName(name)
        val records = readRecords()
        val target = records.firstOrNull { it.id == id } ?: error("Instance not found.")
        require(records.none { it.id != id && it.name.equals(cleanName, ignoreCase = true) }) {
            "An instance with this name already exists."
        }
        val updated = target.copy(name = cleanName, updatedAtEpochMs = System.currentTimeMillis())
        writeRecords(records.map { if (it.id == id) updated else it })
        updated
    }

    @Throws(IOException::class)
    fun select(id: String): InstanceRecord = synchronized(lock) {
        val record = readRecords().firstOrNull { it.id == id } ?: error("Instance not found.")
        ensureStorage(record.id)
        check(preferences.edit().putString(KEY_SELECTED_ID, id).commit()) {
            "Unable to save selected instance."
        }
        record
    }

    /**
     * Deletes only the selected ASTRA-owned instance directory. The default
     * instance is protected. No Minecraft package-owned path is accepted.
     */
    @Throws(IOException::class)
    fun delete(id: String) = synchronized(lock) {
        val records = readRecords()
        val target = records.firstOrNull { it.id == id } ?: error("Instance not found.")
        require(!target.isDefault) { "The default instance cannot be deleted." }

        val directory = instanceDirectory(id)
        if (directory.exists()) deleteTreeInsideRoot(directory)
        val remaining = records.filterNot { it.id == id }
        writeRecords(remaining)
        if (preferences.getString(KEY_SELECTED_ID, null) == id) {
            val fallback = remaining.firstOrNull { it.isDefault } ?: remaining.firstOrNull()
            check(preferences.edit().putString(KEY_SELECTED_ID, fallback?.id).commit()) {
                "Instance was deleted, but the selected instance could not be updated."
            }
        }
    }

    /** Refreshes version metadata for the installed reference without touching app data. */
    fun refreshInstalledReference(): InstanceRecord = synchronized(lock) {
        val packageInfo = try {
            if (Build.VERSION.SDK_INT >= 33) {
                appContext.packageManager.getPackageInfo(
                    MINECRAFT_PACKAGE,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                appContext.packageManager.getPackageInfo(MINECRAFT_PACKAGE, 0)
            }
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }

        val records = readRecords()
        val existing = records.firstOrNull { it.isDefault }
        val now = System.currentTimeMillis()
        val version = packageInfo?.versionName
        val installed = (existing ?: InstanceRecord(
            id = DEFAULT_INSTANCE_ID,
            name = DEFAULT_INSTANCE_NAME,
            versionName = null,
            sourceKind = InstanceRecord.SourceKind.INSTALLED_REFERENCE,
            createdAtEpochMs = now,
            updatedAtEpochMs = now,
            isDefault = true
        )).copy(
            versionName = version,
            sourceKind = InstanceRecord.SourceKind.INSTALLED_REFERENCE,
            updatedAtEpochMs = now
        )
        ensureStorage(installed.id)
        writeRecords(if (existing == null) records + installed else records.map {
            if (it.id == existing.id) installed else it
        })
        installed
    }

    @Throws(IOException::class)
    fun storageFor(id: String): StorageLayout = synchronized(lock) {
        require(readRecords().any { it.id == id }) { "Instance not found." }
        ensureStorage(id)
    }

    private fun ensureDefaultLocked(): InstanceRecord {
        val existing = readRecords().firstOrNull { it.isDefault }
        if (existing != null) return existing
        val now = System.currentTimeMillis()
        val record = InstanceRecord(
            id = DEFAULT_INSTANCE_ID,
            name = DEFAULT_INSTANCE_NAME,
            versionName = null,
            sourceKind = InstanceRecord.SourceKind.INSTALLED_REFERENCE,
            createdAtEpochMs = now,
            updatedAtEpochMs = now,
            isDefault = true
        )
        ensureStorage(record.id)
        writeRecords(readRecords() + record)
        preferences.edit().putString(KEY_SELECTED_ID, record.id).apply()
        return record
    }

    private fun ensureStorage(id: String): StorageLayout {
        require(ID_PATTERN.matches(id)) { "Invalid instance ID." }
        val root = instanceDirectory(id)
        val files = File(root, "files")
        val cache = File(root, "cache")
        val config = File(root, "config")
        val content = File(root, "content")
        listOf(root, files, cache, config, content).forEach { directory ->
            verifyInsideRoot(directory)
            if (!directory.exists() && !directory.mkdirs() && !directory.isDirectory) {
                throw IOException("Unable to create instance storage.")
            }
            if (!directory.isDirectory) throw IOException("Instance storage path is not a directory.")
        }
        return StorageLayout(root, files, cache, config, content)
    }

    private fun instanceDirectory(id: String): File {
        require(ID_PATTERN.matches(id)) { "Invalid instance ID." }
        return File(instancesRoot, id)
    }

    private fun verifyInsideRoot(candidate: File) {
        require(!Files.isSymbolicLink(candidate.toPath())) { "Symbolic links are not allowed in instance storage." }
        val rootPath = instancesRoot.canonicalFile.toPath()
        val candidatePath = candidate.canonicalFile.toPath()
        require(candidatePath != rootPath && candidatePath.startsWith(rootPath)) {
            "Instance path escapes ASTRA storage."
        }
    }

    private fun deleteTreeInsideRoot(target: File) {
        verifyInsideRoot(target)
        if (target.isDirectory) {
            val children = target.listFiles() ?: throw IOException("Unable to list instance storage.")
            children.forEach { child ->
                verifyInsideRoot(child)
                if (child.isDirectory) deleteTreeInsideRoot(child)
                else if (!child.delete()) throw IOException("Unable to delete instance file.")
            }
        }
        if (!target.delete()) throw IOException("Unable to delete instance storage.")
    }

    private fun validateName(name: String): String {
        val clean = name.trim()
        require(clean.isNotEmpty() && clean.length <= MAX_NAME_LENGTH) {
            "Instance name must contain 1–40 characters."
        }
        require(clean.none { it.isISOControl() }) { "Instance name contains unsupported characters." }
        return clean
    }

    private fun readRecords(): List<InstanceRecord> {
        val json = preferences.getString(KEY_RECORDS, null) ?: return emptyList()
        return try {
            val array = JSONArray(json)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val id = item.optString("id")
                    if (!ID_PATTERN.matches(id)) continue
                    add(
                        InstanceRecord(
                            id = id,
                            name = item.optString("name", DEFAULT_INSTANCE_NAME),
                            versionName = item.optString("versionName").takeIf { it.isNotBlank() },
                            sourceKind = InstanceRecord.SourceKind.fromWire(item.optString("sourceKind")),
                            createdAtEpochMs = item.optLong("createdAt"),
                            updatedAtEpochMs = item.optLong("updatedAt"),
                            isDefault = item.optBoolean("isDefault")
                        )
                    )
                }
            }.distinctBy { it.id }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun writeRecords(records: List<InstanceRecord>) {
        val array = JSONArray()
        records.forEach { record ->
            array.put(
                JSONObject()
                    .put("id", record.id)
                    .put("name", record.name)
                    .put("versionName", record.versionName ?: JSONObject.NULL)
                    .put("sourceKind", record.sourceKind.wireValue)
                    .put("createdAt", record.createdAtEpochMs)
                    .put("updatedAt", record.updatedAtEpochMs)
                    .put("isDefault", record.isDefault)
            )
        }
        check(preferences.edit().putString(KEY_RECORDS, array.toString()).commit()) {
            "Unable to save instance metadata."
        }
    }

    companion object {
        const val MINECRAFT_PACKAGE = "com.mojang.minecraftpe"
        private const val PREFS_NAME = "astra_instances_v1"
        private const val KEY_RECORDS = "records"
        private const val KEY_SELECTED_ID = "selected_id"
        private const val ROOT_DIRECTORY = "instances"
        private const val DEFAULT_INSTANCE_ID = "default"
        private const val DEFAULT_INSTANCE_NAME = "Minecraft"
        private const val MAX_NAME_LENGTH = 40
        private val ID_PATTERN = Regex("[a-zA-Z0-9-]{1,64}")
    }
}
