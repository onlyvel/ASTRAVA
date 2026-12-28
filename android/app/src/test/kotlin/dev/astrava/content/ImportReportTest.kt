package dev.astrava.content

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportReportTest {
    @Test
    fun namesWhatHappened() {
        val report = ImportReport(added = listOf("A", "B"), skipped = listOf("C"))
        assertEquals("Added 2 packs (A, B). Already in the library: C.", report.message())
        assertTrue(!report.isFailure)
    }

    @Test
    fun onlyAnImportThatBroughtNothingInIsAFailure() {
        assertTrue(ImportReport(failed = listOf("A (bad)")).isFailure)
        assertTrue(!ImportReport(worlds = listOf("W"), failed = listOf("A (bad)")).isFailure)
        assertTrue(!ImportReport(skipped = listOf("A")).isFailure)
    }
}
