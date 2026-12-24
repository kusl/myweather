package com.kusl.myweather.ui.backup

import com.kusl.myweather.domain.model.ExportOutcome
import com.kusl.myweather.domain.model.ImportOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupOutcomeTextTest {

    @Test
    fun `says what happened in plain words`() {
        assertEquals("Exported 1 location.", ExportOutcome.Exported(1).describe())
        assertEquals("Added 2 locations. 1 already saved.", ImportOutcome.Imported(2, 1, 0).describe())
        assertEquals("Nothing new to add. 3 already saved.", ImportOutcome.Imported(0, 3, 0).describe())
        assertEquals(
            "Added 1 location. 2 skipped because the entry was incomplete.",
            ImportOutcome.Imported(1, 0, 2).describe(),
        )
    }

    @Test
    fun `only real results count as success`() {
        assertTrue(ExportOutcome.Exported(1).succeeded)
        assertTrue(ImportOutcome.Imported(0, 1, 0).succeeded)
        assertFalse(ExportOutcome.NothingToExport.succeeded)
        assertFalse(ImportOutcome.Rejected("no").succeeded)
        assertFalse(ExportOutcome.Failed("no").succeeded)
    }
}
