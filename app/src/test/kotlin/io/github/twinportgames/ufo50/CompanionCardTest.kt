package io.github.twinportgames.ufo50

import io.github.twinportgames.ufo50.engine.GameText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * While a game runs, and while its pause or settings menu is open, the hub (oLibrary and its icons) is gone. The companion keeps the
 * game it last showed: every tab keeps its content, never a blank panel (user, 2026-12-24).
 */
class CompanionCardTest {
    /** 50 icons ten to a row, ids from [base]. */
    private fun grid(base: Int): DoubleArray = DoubleArray(300).also { a ->
        for (k in 0 until 50) { a[k * 6] = (k + base).toDouble(); a[k * 6 + 1] = 16.0 + 36.0 * (k % 10); a[k * 6 + 2] = 8.0 + 38.0 * (k / 10); a[k * 6 + 3] = (k + 1).toDouble() }
    }
    private val hubOnGame4 = HubProbe.parse(doubleArrayOf(5.0), intArrayOf(1), grid(base = 1))
    private val inGame = HubProbe.parse(doubleArrayOf(5.0), intArrayOf(0))
    private val pauseMenu = HubProbe.parse(doubleArrayOf(Double.NaN), intArrayOf(0))
    private val text = GameText("BARBUTA", 1983, "A DESCRIPTION", "A HISTORY", listOf("[1: JUMP", "[2: ATTACK"))

    @Test fun theGameKeepsItsTextIdOnceTheHubIsGone() {
        val card = CompanionCard()
        card.offer(hubOnGame4)
        assertEquals(5, card.iconId(4))
        card.offer(inGame); assertEquals("in the game", 5, card.iconId(4))
        card.offer(pauseMenu); assertEquals("in its pause menu", 5, card.iconId(4))
        assertTrue(card.known)
    }

    @Test fun beforeTheHubNothingIsKnown() {
        val card = CompanionCard()
        card.offer(pauseMenu)
        assertFalse(card.known)
    }

    private fun model(tab: Tab, shelf: ShelfModel? = null) =
        CompanionModel(tab, fps = 60, hubUp = false, shelf = shelf, selectedGame = 4, text = text, cardKnown = true)

    @Test fun everyTabKeepsItsContentInTheGame() {
        assertEquals("CONTROLS", text.controls, UfoScreens.controlLines(model(Tab.CONTROLS)))
        assertEquals("INFO", text, UfoScreens.infoText(model(Tab.INFO)))
        assertEquals("header", "05 BARBUTA", UfoScreens.title(model(Tab.INFO), 4))
        val shelf = ShelfModel().apply { setOrder(HubOrder((0 until 50).toList()), 4) }
        assertTrue("SHELF", UfoScreens.shelfShowing(model(Tab.SHELF, shelf)))
        assertFalse("no RANDOM outside the hub", UfoScreens.randomShown(model(Tab.SHELF, shelf)))
    }

    @Test fun beforeAnyGameTheCardStaysEmpty() {
        val m = CompanionModel(Tab.CONTROLS, hubUp = false, text = text)
        assertTrue(UfoScreens.controlLines(m).isEmpty())
    }

    @Test fun fpsHoldsTheLastMeasuredValue() {
        val card = CompanionCard()
        assertEquals("nothing measured yet", "-- FPS", UfoScreens.fpsLabel(card.fps(0)))
        assertEquals("59 FPS", UfoScreens.fpsLabel(card.fps(59)))
        assertEquals("a window with no swapped frame keeps the last value", "59 FPS", UfoScreens.fpsLabel(card.fps(0)))
    }
}
