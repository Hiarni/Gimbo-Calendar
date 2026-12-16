package de.luma.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdaterTest {
    @Test fun comparesVersionsNumerically() {
        assertTrue(Updater.newer("0.9.3-alpha", "1.0.0"))
        assertTrue(Updater.newer("1.0.0", "1.0.10"))
        assertTrue(Updater.newer("1.0.0-alpha", "1.0.0"))
        assertFalse(Updater.newer("1.0.0", "1.0.0"))
        assertFalse(Updater.newer("1.2.0", "1.1.9"))
    }

    @Test fun readsHiddenNotesAndChangelog() {
        assertEquals(listOf("Neuer Look" to "New look"), Updater.notes("<!--\n- Neuer Look · New look\n-->\n\n* Neuer Look"))
        val entries = Changelog.parse("# x\n## 1.0.0\n\n- Eins\n- Zwei\n| <picture><img></picture> | Fix |\n## 0.9.3-alpha\n- Alt\n")
        assertEquals(listOf("1.0.0", "0.9.3-alpha"), entries.map { it.version })
        assertEquals(listOf("Eins", "Zwei"), entries.first().points)
        assertEquals(listOf("Fix"), entries.first().fixes)
    }
}
