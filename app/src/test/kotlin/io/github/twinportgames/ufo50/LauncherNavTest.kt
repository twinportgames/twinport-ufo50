package io.github.twinportgames.ufo50

import org.junit.Assert.*
import org.junit.Test

/** Controller navigation on the launcher's single-column lists, and the logo fallback. */
class LauncherNavTest {
    @Test fun upAndDownWrapOnEveryPageSize() {
        for (n in listOf(3, 7)) for (i in 0 until n) {
            assertEquals((i + 1) % n, LauncherNav.neighbour(n, i, Nav.DOWN))
            assertEquals((i + n - 1) % n, LauncherNav.neighbour(n, i, Nav.UP))
        }
        assertEquals(0, LauncherNav.neighbour(7, 6, Nav.DOWN)); assertEquals(6, LauncherNav.neighbour(7, 0, Nav.UP))
    }

    @Test fun emptyAndOutOfRangeSelectionsAreSafe() {
        assertEquals(0, LauncherNav.neighbour(0, 0, Nav.DOWN)); assertEquals(-1, LauncherNav.first(0))
        assertEquals(0, LauncherNav.neighbour(3, 9, Nav.UP)); assertEquals(0, LauncherNav.first(3))
        assertEquals(0, LauncherNav.neighbour(1, 0, Nav.DOWN))
    }

    @Test fun stickGivesOneStepPerPush() {
        val s = LauncherNav.Stepper()
        assertNull(s.feed(0f, 0.2f))
        assertEquals(Nav.DOWN, s.feed(0f, 0.9f))
        assertNull(s.feed(0f, 1f)); assertNull(s.feed(0f, 0.7f)) // held: no repeat
        assertNull(s.feed(0f, 0.4f)) // inside the hysteresis band: still held
        assertNull(s.feed(0f, 0.1f)) // released
        assertEquals(Nav.DOWN, s.feed(0f, 0.8f)) // the next push steps again
        assertEquals(Nav.UP, s.feed(0f, -0.8f)) // straight through to the other side
    }

    @Test fun deadzoneAndSidewaysDoNothing() {
        val s = LauncherNav.Stepper()
        for (v in listOf(0f, 0.1f, -0.3f, 0.5f, -0.59f)) assertNull(s.feed(0f, v))
    }

    @Test fun hatSteps_andWinsOverTheStick() {
        val s = LauncherNav.Stepper()
        assertEquals(Nav.UP, s.feed(-1f, 0f))
        assertNull(s.feed(-1f, 0f))
        assertNull(s.feed(0f, 0f))
        assertEquals(Nav.DOWN, s.feed(1f, -0.9f))
    }

    @Test fun logoOnlyAfterImport() {
        val sUFO50 = Any()
        assertSame(sUFO50, LauncherTitle.logoFor(true, sUFO50))
        assertNull(LauncherTitle.logoFor(false, sUFO50)) // before import: the text title
        assertNull(LauncherTitle.logoFor(true, null)) // imported but sUFO50 not read: still the text title
        assertNull(LauncherTitle.logoFor(false, null))
    }
}
