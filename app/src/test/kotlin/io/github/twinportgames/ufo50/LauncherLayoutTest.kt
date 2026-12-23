package io.github.twinportgames.ufo50

import org.junit.Assert.*
import org.junit.Test

/** Nothing on the launcher's main screen overlaps the hand pointer, on any of the seven rows (the LICENSES row used to). */
class LauncherLayoutTest {
    private val versions = listOf("TWINPORT V0.1.0-rc5", "TWINPORT V0.1.0", "TWINPORT V10.22.33-rc12")
    private val files = listOf(
        listOf("50 FILES", "123 MB ON SD CARD"),
        listOf("1234 FILES", "1234 MB ON INTERNAL"),
    )

    @Test fun noRowsHandOverlapsAnyLeftColumnLine() {
        for (v in versions) for (f in files) {
            val lines = LauncherLayout.leftColumn(v, f)
            for (row in 0 until 7) for (l in lines) assertFalse("row $row hand over '${l.text}' (v=$v)", LauncherLayout.overlaps(l, LauncherLayout.handRect(row)))
        }
    }

    @Test fun theLicensesRowSpecifically() {
        val lines = LauncherLayout.leftColumn("TWINPORT V0.1.0-rc5", listOf("50 FILES", "123 MB ON INTERNAL"))
        val hand = LauncherLayout.handRect(6)
        assertTrue(lines.any { it.y < hand[3] && it.bottom > hand[1] }) // text does sit beside the row: the fix is in x
        assertTrue(lines.all { it.right < hand[0] })
    }

    @Test fun leftColumnFitsTheScreenAndKeepsAllText() {
        for (v in versions) for (f in files) {
            val lines = LauncherLayout.leftColumn(v, f)
            assertTrue(lines.last().bottom <= LauncherLayout.SCREEN_H)
            assertEquals((listOf(v) + f).joinToString("").replace(" ", ""), lines.joinToString("") { it.text }.replace(" ", ""))
        }
    }

    @Test fun handStaysInsideTheMenuPanelColumn() {
        for (row in 0 until 7) { val h = LauncherLayout.handRect(row); assertTrue(h[2] <= 174 && h[3] <= LauncherLayout.SCREEN_H) }
    }
}
