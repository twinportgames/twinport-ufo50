package io.github.twinportgames.ufo50

import android.view.MotionEvent
import org.junit.Assert.*
import org.junit.Test

/**
 * The companion before any game exists (main menu, opening credits, Play Forever): the launcher's cartridge toy, no tab strip, and never
 * the last game's card (user-approved mock um1 option A, ADR 0017 amendment 2026-12-25). The same toy as the launcher's.
 */
class IdleToyTest {
    @Test fun theToyShowsWhenTheLibraryIsUpButTheHubIsNot() {
        assertEquals(CompanionScreen.IDLE_TOY, CompanionTabs.screen(library = true, hubUp = false))
    }

    @Test fun theHubAndARunningGameKeepTheirCards() {
        assertEquals(CompanionScreen.CARDS, CompanionTabs.screen(library = true, hubUp = true))
        assertEquals(CompanionScreen.CARDS, CompanionTabs.screen(library = false, hubUp = false))
    }

    @Test fun theStaleCardOfTheLastGameIsNotShownOnReturnToTheTitle() {
        // Back at the title after a game: the card still knows that game, but the screen is the toy and has no tab strip.
        val m = CompanionModel(Tab.PLAYING, hubUp = false, cardKnown = true, idle = true)
        assertEquals(CompanionScreen.IDLE_TOY, UfoScreens.screenOf(m))
        assertFalse(UfoScreens.tabsShown(m))
        assertTrue(UfoScreens.tabsShown(CompanionModel(Tab.SHELF, hubUp = true)))
    }

    @Test fun theCartridgeStandsOnThePlankClearOfTheFpsBadge() {
        assertEquals(IdleToyLayout.PLANK_Y, IdleToyLayout.CART_Y + IdleToyLayout.CART_H * IdleToyLayout.SCALE)
        val half = (CartridgeDepth.HALF_W + CartridgeDepth.THICK) * IdleToyLayout.SCALE
        assertTrue(IdleToyLayout.CX - half >= 0 && IdleToyLayout.CX + half <= NativeFit.COMP_W)
        assertTrue("below the FPS segment", IdleToyLayout.CART_Y > 4 + 17)
        assertTrue(IdleToyLayout.PLANK_Y + 9 <= NativeFit.COMP_H)
    }

    @Test fun aDragOutsideTheToyIsNotHandled() {
        val t = SpinToy(IdleToyLayout.X, IdleToyLayout.Y)
        assertFalse(t.touch(MotionEvent.ACTION_DOWN, 2, 2, 0))
        assertFalse(t.touch(MotionEvent.ACTION_MOVE, 20, 2, 10))
    }

    @Test fun aDragTurnsItAndATapSwapsTheLabelOnTheSharedToy() {
        val t = SpinToy(IdleToyLayout.X, IdleToyLayout.Y)
        assertTrue(t.touch(MotionEvent.ACTION_DOWN, 160, 100, 0))
        assertTrue(t.touch(MotionEvent.ACTION_MOVE, 190, 100, 50)); assertTrue(t.spin.angle > 0f)
        assertTrue(t.touch(MotionEvent.ACTION_UP, 190, 100, 100))
        val before = t.spin.label
        assertTrue(t.touch(MotionEvent.ACTION_DOWN, 160, 100, 1000)); assertTrue(t.touch(MotionEvent.ACTION_UP, 160, 100, 1050))
        assertNotEquals(before, t.spin.label)
    }

    @Test fun aCancelledTouchNeverSwapsTheLabel() {
        val t = SpinToy(30..130, 20..95)
        t.touch(MotionEvent.ACTION_DOWN, 80, 50, 0); val l = t.spin.label
        assertTrue(t.touch(MotionEvent.ACTION_CANCEL, 80, 50, 10)); assertEquals(l, t.spin.label)
    }

    @Test fun columnsAtRestAreTheWholeFrontAndATurnAddsASide() {
        val rest = CartridgeDepth.columns(0f, 30)
        assertEquals(30, rest.size); assertTrue(rest.all { it.kind == CartridgeDepth.Kind.FRONT && it.lit })
        assertEquals((0 until 30).toList(), rest.map { it.u })
        assertTrue(CartridgeDepth.columns(0.6f, 30).any { it.kind == CartridgeDepth.Kind.LEFT })
    }

    /** Writes the idle toy's columns for three states where a desktop rasteriser can pick them up (build/idle-toy-ops.txt); no game data in it. */
    @Test fun dumpTheIdleStatesForAHeadlessRender() {
        val out = StringBuilder()
        for ((name, angle, label, fps) in listOf(Dump("menu", 0f, 0, false), Dump("credits", 0.9f, 0, false), Dump("forever", 0f, 2, true))) {
            out.append("state\t$name\t$label\t$fps\t${IdleToyLayout.CX}\t${IdleToyLayout.CART_Y}\t${IdleToyLayout.SCALE}\t${IdleToyLayout.PLANK_Y}\n")
            for (c in CartridgeDepth.columns(angle, 30)) {
                val side = if (c.kind == CartridgeDepth.Kind.LEFT || c.kind == CartridgeDepth.Kind.RIGHT) (0 until 34).joinToString(",") { "%08X".format(UfoScreens.sidePixel(c.u, it, c.lit)) } else "-"
                out.append("col\t${c.dx}\t${c.kind}\t${c.lit}\t${c.u}\t$side\n")
            }
        }
        java.io.File("build").mkdirs(); java.io.File("build/idle-toy-ops.txt").writeText(out.toString())
    }
    private data class Dump(val name: String, val angle: Float, val label: Int, val fps: Boolean)
}
