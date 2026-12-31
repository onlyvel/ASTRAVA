package dev.astrava.instances

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InstanceRecordTest {
    @Test
    fun metadataOnlyInstancesAreNeverReportedRuntimeReady() {
        val instance = InstanceRecord(
            id = "test-instance",
            name = "Test",
            versionName = null,
            sourceKind = InstanceRecord.SourceKind.METADATA_ONLY,
            createdAtEpochMs = 1L,
            updatedAtEpochMs = 1L
        )
        assertFalse(instance.runtimeReady)
    }

    @Test
    fun installedReferenceIsDistinctFromImportedPackage() {
        assertTrue(
            InstanceRecord.SourceKind.INSTALLED_REFERENCE !=
                InstanceRecord.SourceKind.IMPORTED_PACKAGE
        )
    }
}
