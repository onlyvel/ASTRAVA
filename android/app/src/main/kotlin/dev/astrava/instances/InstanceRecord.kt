package dev.astrava.instances

/**
 * ASTRA-owned instance metadata. A record is not proof that a Minecraft runtime
 * is installed or compatible; sourceKind and runtimeReady deliberately remain
 * separate concepts.
 */
data class InstanceRecord(
    val id: String,
    val name: String,
    val versionName: String?,
    val sourceKind: SourceKind,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val isDefault: Boolean = false
) {
    enum class SourceKind(val wireValue: String) {
        INSTALLED_REFERENCE("installed_reference"),
        IMPORTED_PACKAGE("imported_package"),
        METADATA_ONLY("metadata_only");

        companion object {
            fun fromWire(value: String): SourceKind =
                entries.firstOrNull { it.wireValue == value } ?: METADATA_ONLY
        }
    }

    val runtimeReady: Boolean get() = false
}
