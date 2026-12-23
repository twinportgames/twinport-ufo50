package io.github.twinportgames.ufo50

import org.junit.Assert.*
import org.junit.Test

class TabStripTest {
    @Test fun touchesMapToTheirTab() {
        assertEquals(Tab.INFO, TabStrip.hit(10, 230))
        assertEquals(Tab.WINS, TabStrip.hit(TabStrip.x0(1) + 50, 225))
        assertEquals(Tab.CONTROLS, TabStrip.hit(TabStrip.x0(2), 230))
        assertEquals(Tab.SHELF, TabStrip.hit(TabStrip.x1(3), TabStrip.Y1))
        assertEquals(Tab.INFO, TabStrip.hit(TabStrip.x0(0), TabStrip.Y0))
    }

    @Test fun gapsAndTheRestOfTheScreenAreNotTabs() {
        assertNull(TabStrip.hit(TabStrip.x1(0) + 1, 230)) // the gap between two tabs
        assertNull(TabStrip.hit(0, 230)); assertNull(TabStrip.hit(319, 230))
        assertNull(TabStrip.hit(50, TabStrip.Y0 - 1)); assertNull(TabStrip.hit(50, 100))
        assertNull(TabStrip.hit(50, TabStrip.Y1 + 1))
    }

    @Test fun tabsDoNotOverlapAndFitTheCanvas() {
        for (i in 0..2) assertTrue(TabStrip.x1(i) < TabStrip.x0(i + 1))
        assertTrue(TabStrip.x1(3) < 320)
        // every label fits its button at the game's 8 px font, inside the 3 px border and a pixel of air each side
        for (t in Tab.values()) assertTrue(t.label, t.label.length * 8 <= TabStrip.W - 8)
    }

    @Test fun headerLayoutsFillTheWidthWithAndWithoutFps() {
        assertEquals(312, HeaderLayout.widths(false).sum()); assertEquals(312, HeaderLayout.widths(true).sum())
        assertEquals(3, HeaderLayout.xs(true).size); assertEquals(2, HeaderLayout.xs(false).size)
        // "60 FPS" keeps the same margin on the right as on the left, and ends where the year-only layout ends (x 316).
        assertTrue(HeaderLayout.PAD + "60 FPS".length * 8 + HeaderLayout.PAD <= HeaderLayout.FPS_W)
        assertEquals(316, HeaderLayout.xs(true)[2] + HeaderLayout.widths(true)[2])
    }
}

class HubOrderTest {
    // Two different sorts of five games: by number, and an arbitrary one (what year or name order would produce).
    private val byNumber = HubOrder(listOf(0, 1, 2, 3, 4))
    private val other = HubOrder(listOf(3, 0, 4, 1, 2))

    @Test fun cursorFollowsTheGameIdNotTheSlot() {
        assertEquals(2, byNumber.cursorFor(2)); assertEquals(4, other.cursorFor(2))
        assertEquals(0, other.cursorFor(3)); assertEquals(3, other.cursorFor(1))
        for (id in 0..4) { assertEquals(id, byNumber.idAt(byNumber.cursorFor(id))); assertEquals(id, other.idAt(other.cursorFor(id))) }
    }

    @Test fun unknownGameHasNoCursor() = assertEquals(-1, other.cursorFor(9))

    @Test(expected = IllegalArgumentException::class) fun duplicateIdsAreRejected() { HubOrder(listOf(1, 1)) }

    @Test fun changingTheSortKeepsTheSelectedGame() {
        val s = ShelfModel(byNumber)
        s.down(160, 0); (s.up(160, 10) as ShelfModel.Result.Select) // tap the centred cartridge: slot 0
        s.followCursor(2)
        assertEquals(2, s.selectedId)
        s.setOrder(other)
        assertEquals(2, s.selectedId); assertEquals(4, s.selectedSlot); assertEquals(4f, s.pos, 0f)
    }

    @Test fun tapUnderADifferentSortSelectsTheGameThere() {
        val s = ShelfModel(other)
        s.down(160, 0)
        val r = s.up(160, 10) as ShelfModel.Result.Select
        assertEquals(3, r.gameId) // slot 0 of this sort holds game 3
        assertEquals(other.cursorFor(r.gameId), 0)
    }

    @Test fun defaultOrderHasFiftyDistinctGames() { assertEquals(50, HubOrder.DEFAULT.size) }
}

class ShelfGestureTest {
    private fun shelf() = ShelfModel(HubOrder.DEFAULT)

    @Test fun aTapOnACartridgeSelectsIt() {
        val s = shelf()
        val x = ShelfModel.cartX(1, 0f) + 10
        s.down(x, 0)
        val r = s.up(x + 2, 50)
        assertTrue(r is ShelfModel.Result.Select); assertEquals(1, (r as ShelfModel.Result.Select).gameId)
        assertEquals(1, s.selectedSlot)
    }

    @Test fun aShortDragWithinTheSlopIsStillATap() {
        val s = shelf(); val x = ShelfModel.cartX(1, 0f) + 10
        s.down(x, 0); s.move(x + ShelfModel.SLOP, 20)
        assertTrue(s.up(x + ShelfModel.SLOP, 40) is ShelfModel.Result.Select)
    }

    @Test fun aDragPastTheSlopNeverSelects() {
        val s = shelf(); val x = ShelfModel.cartX(1, 0f) + 10
        s.down(x, 0); s.move(x - ShelfModel.SLOP - 1, 30); s.move(x - 30, 60)
        assertTrue(s.up(x - 30, 600) is ShelfModel.Result.None) // paused before lifting: no fling either
        assertEquals(0, s.selectedSlot)
        assertTrue(s.pos > 0f)
    }

    @Test fun aDragThatEndsOverAnotherCartridgeIsNotATap() {
        val s = shelf(); val start = ShelfModel.cartX(1, 0f) + 10
        s.down(start, 0)
        s.move(start + 40, 30); s.move(start + 80, 60) // far past the slop, over another cartridge's place
        assertEquals(ShelfModel.Result.None, s.up(start + 80, 700))
        assertEquals(0, s.selectedSlot)
    }

    @Test fun dragComingBackToTheStartStaysCancelled() {
        val s = shelf(); val x = ShelfModel.cartX(1, 0f) + 10
        s.down(x, 0); s.move(x + 30, 20); s.move(x, 40)
        assertEquals(ShelfModel.Result.None, s.up(x, 600))
    }

    @Test fun aFlingCarriesOnAndSnapsOntoACartridge() {
        val s = shelf()
        s.down(250, 0); s.move(200, 16); s.move(150, 32); s.move(100, 48)
        assertEquals(ShelfModel.Result.None, s.up(80, 56))
        val before = s.pos
        repeat(600) { s.update(1 / 60f) }
        assertTrue("carried on", s.pos > before + 1f)
        assertEquals(s.pos, Math.round(s.pos).toFloat(), 0f)
        assertFalse(s.moving)
        assertEquals(0, s.selectedSlot) // flinging does not select
    }

    @Test fun edgeTapsStepOneCartridge() {
        val s = shelf()
        s.down(310, 0); assertEquals(1, (s.up(310, 20) as ShelfModel.Result.Select).gameId)
        s.down(310, 100); assertEquals(2, (s.up(310, 120) as ShelfModel.Result.Select).gameId)
        s.down(5, 200); assertEquals(1, (s.up(5, 220) as ShelfModel.Result.Select).gameId)
        repeat(300) { s.update(1 / 60f) }
        assertEquals(1f, s.pos, 0.001f)
    }

    @Test fun edgeStepsStopAtTheEnds() {
        val s = shelf()
        s.down(5, 0); assertEquals(0, (s.up(5, 20) as ShelfModel.Result.Select).gameId)
    }

    @Test fun aTapBetweenCartridgesDoesNothing() {
        val s = shelf(); val gap = ShelfModel.cartX(1, 0f) - 3
        s.down(gap, 0); assertEquals(ShelfModel.Result.None, s.up(gap, 20))
    }

    @Test fun cancelSnapsBack() {
        val s = shelf(); s.down(200, 0); s.move(150, 30); s.cancel()
        repeat(300) { s.update(1 / 60f) }
        assertEquals(s.pos, Math.round(s.pos).toFloat(), 0f)
    }

    @Test fun slotAtMatchesCartX() {
        for (slot in 0..6) assertEquals(slot, ShelfModel.slotAt(ShelfModel.cartX(slot, 2.5f) + 5, 2.5f))
        assertNull(ShelfModel.slotAt(ShelfModel.cartX(3, 0f) + ShelfModel.CART_W, 0f))
    }
}

class CartridgeSpinTest {
    @Test fun aFlickSpinsThenSettlesFaceFront() {
        val c = CartridgeSpin()
        c.down(100, 0); c.move(140, 16); c.move(180, 32); c.up(36)
        c.update(1 / 60f)
        assertTrue(c.active); assertTrue(Math.abs(c.angle) > 0.5f)
        repeat(1200) { c.update(1 / 60f) }
        assertFalse(c.active)
        assertEquals(0f, (c.angle / CartridgeSpin.TWO_PI) - Math.round(c.angle / CartridgeSpin.TWO_PI), 0.001f)
    }

    @Test fun aSlowDragReleasedAtRestJustSettles() {
        val c = CartridgeSpin()
        c.down(100, 0); c.move(110, 1000); c.up(1200)
        repeat(600) { c.update(1 / 60f) }
        assertEquals(0f, c.angle, 0.001f)
    }
}

class HubProbeTest {
    /** 50 icons ten to a row, ids placed by [idAt] (slot to id), ids offset by [base]. */
    private fun grid(base: Int = 0, idAt: (Int) -> Int = { it }): DoubleArray = DoubleArray(300).also { a ->
        // Created in a different order than the slots, like the game's instances.
        for (k in 0 until 50) { val slot = (k * 7) % 50; a[k * 6 + 3] = ((idAt(slot) * 7) % 50 + 1).toDouble(); a[k * 6] = (idAt(slot) + base).toDouble(); a[k * 6 + 1] = 16.0 + 36.0 * (slot % 10); a[k * 6 + 2] = 8.0 + 38.0 * (slot / 10) }
    }

    @Test fun readsTheHubStateInNumberOrder() {
        val s = HubProbe.parse(doubleArrayOf(7.0), intArrayOf(1), grid())
        assertTrue(s.up); assertEquals(7, s.cursor); assertTrue(s.orderKnown)
        assertEquals((0..49).toList(), s.order!!.ids)
    }

    @Test fun anotherSortGivesAnotherOrderMappedByGameId() {
        val reversed = grid { 49 - it }
        val s = HubProbe.parse(doubleArrayOf(7.0), intArrayOf(1), reversed)
        assertEquals((49 downTo 0).toList(), s.order!!.ids)
        assertEquals(42, s.order!!.cursorFor(7)) // game 7 sits in slot 42 under this sort
        val rot = grid { (it + 5) % 50 }
        assertEquals(45, HubProbe.parse(doubleArrayOf(0.0), intArrayOf(1), rot).order!!.cursorFor(0))
    }

    @Test fun idsCountingFromOneAreNormalised() {
        val s = HubProbe.parse(doubleArrayOf(8.0), intArrayOf(1), grid(base = 1))
        assertEquals(1, s.base); assertEquals(7, s.cursor); assertEquals(8, s.toGameValue(7))
        assertEquals((0..49).toList(), s.order!!.ids)
    }

    @Test fun hubIsDownWhileItsIconsAreGone() {
        // The title and profile screens keep oLibrary alive with no icons: not the hub, so the companion shows nothing of it.
        assertFalse(HubProbe.parse(doubleArrayOf(2.0), intArrayOf(1)).up)
        assertTrue(HubProbe.parse(doubleArrayOf(2.0), intArrayOf(1), grid()).up)
    }

    @Test fun incompleteIconsMeanNoOrder() {
        val g = grid().copyOf(297)
        val s = HubProbe.parse(doubleArrayOf(3.0), intArrayOf(1), g)
        assertNull(s.order); assertFalse(s.orderKnown); assertEquals(3, s.cursor)
        val dup = grid(); dup[6] = dup[0]
        assertNull(HubProbe.orderFromIcons(dup))
    }

    @Test fun noHubMeansNothingIsKnown() {
        val s = HubProbe.parse(doubleArrayOf(Double.NaN), intArrayOf(0))
        assertFalse(s.up); assertNull(s.cursor); assertFalse(s.orderKnown)
    }

    @Test fun cursorOutOfRangeIsIgnored() {
        assertNull(HubProbe.parse(doubleArrayOf(50.0), intArrayOf(1)).cursor)
        assertNull(HubProbe.parse(doubleArrayOf(-1.0), intArrayOf(1)).cursor)
    }

    @Test fun shortArraysDoNotCrash() = assertFalse(HubProbe.parse(DoubleArray(0), IntArray(0)).up)
}

class ControlTextTest {
    @org.junit.Test fun iconThenLabel() {
        // The game's default pad map: "2" is gp_face1 (frame 4), "1" is gp_face3 (frame 6).
        assertEquals(listOf(ControlText.Token("", 4), ControlText.Token(" JUMP", null)), ControlText.split("[2: JUMP"))
    }
    @org.junit.Test fun holdPrefix() {
        assertEquals(listOf(ControlText.Token("HOLD ", null), ControlText.Token("", 6), ControlText.Token(" SACRIFICE", null)), ControlText.split("HOLD [1: SACRIFICE"))
    }
    @org.junit.Test fun dpadAndStartAreIconsToo() {
        assertEquals(listOf(ControlText.Token("", 1), ControlText.Token(" BUY MODULES", null)), ControlText.split("[D: BUY MODULES"))
        assertEquals(listOf(0, 2, 3, 13, 13), listOf("[U:", "[L:", "[R:", "[S:", "[E:").map { ControlText.split(it).single().icon })
        // Unknown after "[": the game swallows both characters and draws nothing with a pad in use ("[e]" and "[F]" are keyboard keys).
        assertEquals(listOf(ControlText.Token(": ?", null)), ControlText.split("[X: ?"))
        assertEquals(listOf(ControlText.Token("PRESS  NOW", null)), ControlText.split("PRESS [F] NOW"))
    }
    private fun icons(line: String) = ControlText.split(line).map { it.icon ?: it.text }
    @org.junit.Test fun aTokenNeedsNoColon() {
        // Paint Chase (user bug 2026-12-24): only the token in front of the colon became an icon.
        assertEquals(listOf<Any>(0, "/", 1, "/", 2, "/", 3, " TURN / BRAKE"), icons("[U/[D/[L/[R: TURN / BRAKE"))
        assertEquals(listOf<Any>(1, 3, "/", 1, 2, " DODGE"), icons("[D[R/[D[L: DODGE"))
        assertEquals(listOf<Any>(6, "+", 4, " SPIN ATTACK"), icons("[1+[2: SPIN ATTACK"))
        assertEquals(listOf<Any>(4, " IN AIR: GRAVITY FLIP"), icons("[2 IN AIR: GRAVITY FLIP"))
        assertEquals(listOf<Any>("DBL TAP ", 2, "/", 3, " RUN"), icons("DBL TAP [L/[R: RUN"))
    }
    @org.junit.Test fun bracketedAndBracedTokens() {
        assertEquals(listOf<Any>("PRESS ", 1, " + ", 6, " TO BREAK FLOOR."), icons("PRESS {D} + [1] TO BREAK FLOOR."))
        assertEquals(listOf<Any>("TAKE {0}"), icons("TAKE {0}")) // a number placeholder, not an input
        assertEquals(listOf<Any>("DAY {}:"), icons("DAY {}:"))
    }
    @org.junit.Test fun everyTokenInTheGamesTextIsAnIcon() {
        val rows = javaClass.getResourceAsStream("/ufo50-input-tokens.tsv")!!.bufferedReader().readLines().filter { it.isNotBlank() && !it.startsWith("#") }.map { it.split('\t') }
        assertEquals(25, rows.size)
        for ((token, frame) in rows) for (line in listOf(token, "HOLD $token", "$token MOVE", "A$token/${token}B")) {
            val parts = ControlText.split(line)
            assertEquals("$line: icons", List(if (line.startsWith("A")) 2 else 1) { frame.toInt() }, parts.mapNotNull { it.icon })
            for (t in parts) assertTrue("$line: raw token text '${t.text}'", t.text.none { it in "[]{}" })
        }
    }
    @org.junit.Test fun layoutPutsDpadIconsSideBySide() {
        // In a chain an icon takes the game's own 8 pixels; the last one, in front of the label, the companion's 18.
        val got = ControlText.layout("[U/[D/[L/[R: TURN", 20)
        assertEquals(listOf(20 to 0, 36 to 1, 52 to 2, 68 to 3), got.filter { it.icon != null }.map { it.x to it.icon })
        assertEquals(listOf(28 to "/", 44 to "/", 60 to "/", 86 to " TURN"), got.filter { it.icon == null }.map { it.x to it.text })
        assertEquals(3 * 16 + 18 + 5 * 8, ControlText.width("[U/[D/[L/[R: TURN"))
    }
    @org.junit.Test fun aSingleIconKeepsItsSpacing() {
        assertEquals(listOf(ControlText.Piece(20, "", 4), ControlText.Piece(38, " JUMP", null)), ControlText.layout("[2: JUMP", 20))
        assertEquals(listOf(ControlText.Piece(20, "HOLD ", null), ControlText.Piece(60, "", 6), ControlText.Piece(78, " SACRIFICE", null)), ControlText.layout("HOLD [1: SACRIFICE", 20))
        assertEquals(listOf(20, 28, 36), ControlText.layout("[D[R/", 20).map { it.x }) // two icons side by side
        assertEquals(18, ControlText.width("[S"))
    }
}

class FontCacheKeyTest {
    @org.junit.Test fun everyGlyphAndColourHasItsOwnKey() {
        val keys = HashSet<Long>()
        for (i in 1 until 95) for (c in listOf<Int?>(null, 0, 0xFFFFE850.toInt(), 0xFF000000.toInt())) assertTrue("dup $i $c", keys.add(UfoFont.cacheKey(i, c)))
    }
    @org.junit.Test fun neighbouringLettersDiffer() {
        for (ch in "MNRSXGDC") assertTrue(UfoFont.cacheKey(ch.code - 32, null) != UfoFont.cacheKey(ch.code - 32 xor 1, null))
    }
}

class OrderDebounceTest {
    @org.junit.Test fun adoptsOnlyAfterThreeSameReadings() {
        val d = OrderDebounce(3); val a = listOf(1, 2); val b = listOf(2, 1)
        assertEquals(null, d.offer(a)); assertEquals(null, d.offer(b)); assertEquals(null, d.offer(a)); assertEquals(null, d.offer(a))
        assertEquals(a, d.offer(a))
    }
    @org.junit.Test fun unreadableResetsTheCount() {
        val d = OrderDebounce(2); val a = listOf(1)
        d.offer(a); d.offer(null); assertEquals(null, d.offer(a)); assertEquals(a, d.offer(a))
    }
    @org.junit.Test fun liftedIconStaysInItsRow() {
        // 10 columns x 5 rows, ids row-major, but the selected icon (id 3) is lifted 6 px and one icon bobs 4 px: order unchanged.
        val icons = DoubleArray(300)
        for (i in 0 until 50) { icons[i * 6] = i + 1.0; icons[i * 6 + 3] = i + 1.0; icons[i * 6 + 1] = (i % 10) * 36.0; icons[i * 6 + 2] = (i / 10) * 48.0 + (if (i == 3) -6.0 else if (i == 27) 4.0 else 0.0) }
        assertEquals((0 until 50).toList(), HubProbe.orderFromIcons(icons)!!.second.ids)
    }
}

class MonoIconTest {
    @org.junit.Test fun labelIsTheHubsOneBasedMonoIconMinusOneAndPlayedIsDustedOff() {
        val a = DoubleArray(300)
        for (k in 0 until 50) { a[k * 6] = k.toDouble(); a[k * 6 + 1] = (k % 10) * 36.0; a[k * 6 + 2] = (k / 10) * 48.0; a[k * 6 + 3] = ((k * 7) % 50 + 1).toDouble(); a[k * 6 + 4] = if (k % 3 == 0) 1.0 else 0.0 }
        val (mono, played) = HubProbe.labelsFromIcons(a)!!
        assertEquals(0, mono[0]); assertEquals(7, mono[1]); assertEquals(14, mono[2])
        assertTrue(played[0]); assertFalse(played[1]); assertTrue(played[3])
    }
    @org.junit.Test fun unreadablePlayedFlagNeverCostsTheOrderOrLabels() {
        val a = DoubleArray(300)
        for (k in 0 until 50) { a[k * 6] = k.toDouble(); a[k * 6 + 1] = (k % 10) * 36.0; a[k * 6 + 2] = (k / 10) * 48.0; a[k * 6 + 3] = k + 1.0; a[k * 6 + 4] = Double.NaN }
        assertEquals((0 until 50).toList(), HubProbe.orderFromIcons(a)!!.second.ids)
        val (mono, played) = HubProbe.labelsFromIcons(a)!!
        assertEquals(5, mono[5]); assertFalse(played.any { it })
    }
}

class FilterMirrorTest {
    /**
     * 50 icons as the game lays them out under a filter: the visible games first in [shown] order, then the excluded ones at the end
     * (the hub draws empty tiles there), ten to a row, created in a scrambled order. Ids count from 1 like the game's.
     */
    private fun hub(shown: List<Int>, excludedFlag: Double = 1.0): DoubleArray {
        val slots = shown + (0 until 50).filter { it !in shown }
        return DoubleArray(300).also { a ->
            for (k in 0 until 50) {
                val slot = (k * 7) % 50; val id = slots[slot]
                a[k * 6] = id + 1.0; a[k * 6 + 1] = 16.0 + 36.0 * (slot % 10); a[k * 6 + 2] = 8.0 + 38.0 * (slot / 10)
                a[k * 6 + 3] = id + 1.0; a[k * 6 + 4] = 0.0; a[k * 6 + 5] = if (id in shown) 0.0 else excludedFlag
            }
        }
    }

    @org.junit.Test fun shelfShowsOnlyTheCartridgesTheFilterShows() {
        val shown = listOf(1, 4, 9, 13, 20, 31, 44)
        val s = HubProbe.parse(doubleArrayOf(5.0), intArrayOf(1), hub(shown))
        assertTrue(s.up); assertEquals(shown, s.order!!.ids)
        assertEquals(-1, s.order!!.cursorFor(0)) // Barbuta is filtered out: not on the shelf
        // Labels and played flags still cover every game, so a later filter change needs no new read.
        assertEquals(50, s.mono!!.size)
    }

    @org.junit.Test fun unreadableExcludedFlagCountsAsShown() {
        val s = HubProbe.parse(doubleArrayOf(1.0), intArrayOf(1), hub(listOf(2, 3), excludedFlag = Double.NaN))
        assertEquals(50, s.order!!.size)
    }

    @org.junit.Test fun newFilterCentresOnTheHubSelectionInOneStep() {
        val shelf = ShelfModel(HubOrder((0 until 50).toList()))
        shelf.followCursor(3); repeat(100) { shelf.update(0.016f) }
        assertEquals(3f, shelf.pos)
        val filtered = HubOrder(listOf(1, 4, 9, 13, 20))
        shelf.setOrder(filtered, prefer = 13)
        assertEquals(13, shelf.selectedId); assertEquals(3f, shelf.pos) // slot of 13, placed at once
        assertFalse(shelf.moving) // no slide from the old place, so no flicker
        // The hub's selection is not given or not shown: keep the current game if it is shown, else the first.
        shelf.setOrder(HubOrder(listOf(20, 13, 4)), prefer = 0)
        assertEquals(13, shelf.selectedId); assertEquals(1f, shelf.pos)
        shelf.setOrder(HubOrder(listOf(7, 8)))
        assertEquals(7, shelf.selectedId); assertEquals(0f, shelf.pos)
    }

    @org.junit.Test fun emptyFilterResultIsAnEmptyShelfThatSurvivesTouches() {
        val s = HubProbe.parse(doubleArrayOf(1.0), intArrayOf(1), hub(emptyList()))
        assertTrue(s.up); assertTrue(s.orderKnown); assertEquals(0, s.order!!.size)
        val shelf = ShelfModel(HubOrder((0 until 50).toList()))
        shelf.setOrder(s.order!!, prefer = s.cursor)
        assertTrue(shelf.empty); assertEquals(-1, shelf.selectedId)
        assertEquals(ShelfModel.Result.None, run { shelf.down(160, 0); shelf.up(160, 10) }) // tap
        assertEquals(ShelfModel.Result.None, run { shelf.down(4, 0); shelf.up(4, 10) }) // edge step
        shelf.down(200, 0); shelf.move(100, 16); shelf.up(60, 32); repeat(20) { shelf.update(0.016f) } // fling
        assertEquals(0f, shelf.pos)
        shelf.followCursor(4) // nothing to follow
        assertEquals(-1, shelf.selectedId)
        shelf.setOrder(HubOrder(listOf(2, 4, 6)), prefer = 4) // the filter shows games again
        assertEquals(4, shelf.selectedId); assertEquals(1f, shelf.pos)
    }

    @org.junit.Test fun textFollowsTheShelfWhenTheFilterHidesTheHubCursor() {
        val shelf = ShelfModel(HubOrder((0 until 50).toList()))
        assertEquals(0, shelf.shown(0))
        shelf.setOrder(HubOrder(listOf(1, 4, 9)), prefer = 0) // Barbuta (0) filtered out, the hub cursor still on it
        assertEquals(1, shelf.shown(0)) // name, number and INFO all show the shelf's centred game, never "02 BARBUTA"
        assertEquals(4, shelf.shown(4))
        shelf.setOrder(HubOrder(emptyList()), prefer = 0)
        assertNull(shelf.shown(0))
    }

    @org.junit.Test fun aFilterChangeIsAdoptedOnlyOnceStable() {
        val d = OrderDebounce(3)
        val all = (0 until 50).toList(); val some = listOf(1, 4, 9)
        assertEquals(null, d.offer(all)); assertEquals(null, d.offer(all)); assertEquals(all, d.offer(all))
        assertEquals(null, d.offer(some)); assertEquals(null, d.offer(all)) // a mid-animation reading resets
        assertEquals(null, d.offer(some)); assertEquals(null, d.offer(some)); assertEquals(some, d.offer(some))
        assertEquals(null, d.offer(emptyList())); assertEquals(null, d.offer(emptyList())); assertEquals(emptyList<Int>(), d.offer(emptyList()))
    }
}

class PauseLayoutTest {
    @org.junit.Test fun fourRowsFitTheMainCanvasAndTheLongestLabelFitsThePanel() {
        val L = UfoScreens.PauseLayout
        assertTrue(L.panelBottom(4) < NativeFit.MAIN_H)
        assertTrue(L.rowY(1) - L.rowY(0) >= 20) // the grey bar (20 px) of one row never covers the next
        assertTrue("QUIT TO LAUNCHER".length * 8 + 2 * 24 <= L.X1 - L.X0) // room for the arrow on both sides
        assertTrue("FPS COUNTER: OFF".length * 8 + 2 * 24 <= L.X1 - L.X0)
    }
}

class CobwebTest {
    @org.junit.Test fun eachCartridgeWearsTheHubsOwnCobwebFrameIconIdModSix() {
        // On the Duo hub (iconIDs from 1): Bug Hunter (game 1, iconID 2) has its web bottom-left, Ninpek (game 2, iconID 3) top-right.
        assertEquals(2, Cobweb.frame(1, base = 1))
        assertEquals(3, Cobweb.frame(2, base = 1))
        assertEquals(0, Cobweb.frame(5, base = 1))
        assertEquals(5, Cobweb.frame(5, base = 0))
        assertEquals(setOf(0, 1, 2, 3, 4, 5), (0 until 50).map { Cobweb.frame(it, 1) }.toSet())
    }
}

class RandomTest {
    @org.junit.Test fun randomNeverPicksTheCurrentGameAndStaysInTheFilter() {
        val shown = listOf(1, 4, 9, 20)
        val seen = HashSet<Int>()
        val rnd = kotlin.random.Random(7)
        repeat(400) { val p = RandomPick.other(shown, 4, rnd)!!; assertTrue(p in shown && p != 4); seen += p }
        assertEquals(setOf(1, 9, 20), seen)
        assertNull(RandomPick.other(listOf(4), 4))
        assertNull(RandomPick.other(emptyList(), -1))
    }

    @org.junit.Test fun randomOnTheShelfSelectsLikeATap() {
        val shelf = ShelfModel(HubOrder(listOf(1, 4, 9)))
        val r = shelf.selectGame(9)
        assertTrue(r is ShelfModel.Result.Select && r.gameId == 9)
        assertEquals(9, shelf.selectedId)
        assertTrue(shelf.selectGame(30) is ShelfModel.Result.None) // filtered out: never sent to the hub
    }

    @org.junit.Test fun randomButtonSitsClearOfTheNameLineTheTabsAndTheScreenEdge() {
        assertTrue(RandomButton.X + RandomButton.W <= 316)
        assertTrue(RandomButton.Y + RandomButton.H <= TabStrip.TOP_OF_STRIP)
        assertTrue(RandomButton.X >= 160 + 12 * 8 / 2 + 8) // the centred "NO. 02  1983" line ends at 208
    }

    @org.junit.Test fun aTapOnTheLauncherCartridgeRollsAnotherLabelADragDoesNot() {
        val s = CartridgeSpin()
        s.down(80, 0); assertTrue(s.up(100, kotlin.random.Random(1))); val l1 = s.label; assertTrue(l1 != 0 && l1 in 0 until 50)
        s.down(80, 1000); s.move(95, 1050); assertFalse(s.up(1100)); assertEquals(l1, s.label)
    }
}

class CartridgeDepthTest {
    @org.junit.Test fun faceOnShowsOnlyTheFrontAndATurnShowsASide() {
        val f0 = CartridgeDepth.faces(0f)
        assertEquals(1, f0.size); assertEquals(CartridgeDepth.Kind.FRONT, f0[0].kind); assertEquals(30, f0[0].x1 - f0[0].x0)
        val f1 = CartridgeDepth.faces(0.6f).map { it.kind }.toSet()
        assertEquals(setOf(CartridgeDepth.Kind.FRONT, CartridgeDepth.Kind.LEFT), f1)
        val side = CartridgeDepth.faces((Math.PI / 2).toFloat()).single { it.kind == CartridgeDepth.Kind.LEFT }
        assertEquals(CartridgeDepth.THICK, side.x1 - side.x0) // edge-on: the full thickness
        assertEquals(setOf(CartridgeDepth.Kind.BACK, CartridgeDepth.Kind.RIGHT), CartridgeDepth.faces(3.6f).map { it.kind }.toSet())
    }

    @org.junit.Test fun facesNeverOverlapAndStayNarrowerThanTheCanvas() {
        for (i in 0 until 360) {
            val fs = CartridgeDepth.faces(Math.toRadians(i.toDouble()).toFloat()).sortedBy { it.x0 }
            for (k in 1 until fs.size) assertTrue(fs[k].x0 >= fs[k - 1].x1)
            assertTrue(fs.first().x0 >= -20 && fs.last().x1 <= 20)
        }
    }
}

class TextFitTest {
    private val n = UfoScreens.MSG_CHARS

    @org.junit.Test fun everyLineFitsTheBoxForTheLongestStatusStrings() {
        val worst = listOf(
            "CHECKING AUDIOGROUP_BGM26.DAT...",
            "COPYING AUDIOGROUP_BGM41.DAT  (41/519)", "206 OF 390 MB",
            "IMPORT DONE: 519 FILES COPIED AND VERIFIED (SIZE + MD5) ON THE SD CARD.",
            "IMPORT FAILED", "IOEXCEPTION: CLOSE FAILED: EIO (I/O ERROR)",
            "/STORAGE/6132-6335/TWINPORT/UFO50-GAME/TEXTURES/TEXTURE_PAGE_0042_VERY_LONG_NAME.PNG",
        )
        val out = TextFit.lines(worst, n, 14)
        assertTrue(out.all { it.length <= n })
        assertTrue(out.size <= 14)
        assertEquals(listOf("CHECKING", "AUDIOGROUP_BGM26.DAT..."), TextFit.wrap("CHECKING AUDIOGROUP_BGM26.DAT...", 23))
    }

    @org.junit.Test fun pathsBreakAfterASeparatorAndNothingIsLost() {
        val p = "/STORAGE/6132-6335/TWINPORT/UFO50-GAME/DATA.WIN"
        val w = TextFit.wrap(p, n)
        assertEquals(p, w.joinToString(""))
        assertTrue(w.dropLast(1).all { it.last() in "/_.-" })
    }

    @org.junit.Test fun tooManyLinesEndInAnEllipsis() {
        val out = TextFit.lines((1..30).map { "PROBLEM $it" }, n, 14)
        assertEquals(14, out.size); assertTrue(out.last().endsWith("..."))
        assertEquals(listOf(""), TextFit.wrap("", n)) // blank lines stay as spacing
    }

    /** RANDOM jitter (user, 2026-12-22): the hub cursor is read up to a poll late, and the stale reading pulled the shelf back. */
    @Test fun aChoiceOnTheShelfIsNotUndoneByALateHubReading() {
        val shelf = ShelfModel(HubOrder((0 until 50).toList()))
        shelf.followCursor(3); repeat(100) { shelf.update(0.016f) }
        assertTrue(shelf.selectGame(40) is ShelfModel.Result.Select) // RANDOM rolled 40; the hub is told, but still reports 3
        shelf.followCursor(3); shelf.update(0.016f)
        assertEquals(40, shelf.selectedId)
        val p1 = shelf.pos
        shelf.followCursor(3); shelf.update(0.016f)
        assertTrue("keeps moving towards the roll, never back", shelf.pos > p1)
        shelf.followCursor(40) // the hub caught up
        repeat(200) { shelf.update(0.016f) }
        assertEquals(40f, shelf.pos)
        shelf.followCursor(3) // now a real move by controller back to 3 is followed at once
        assertEquals(3, shelf.selectedId)
    }

    @Test fun aControllerMoveRightAfterAChoiceIsStillFollowed() {
        val shelf = ShelfModel(HubOrder((0 until 50).toList()))
        shelf.followCursor(3)
        shelf.selectGame(40)
        shelf.followCursor(41) // neither the old cartridge nor the choice: the player moved on the top screen
        assertEquals(41, shelf.selectedId)
    }

    @Test fun aHubThatNeverTakesTheChoiceWinsAfterAFewReadings() {
        val shelf = ShelfModel(HubOrder((0 until 50).toList()))
        shelf.followCursor(3)
        shelf.selectGame(40)
        repeat(ShelfModel.PENDING_READS - 1) { shelf.followCursor(3); assertEquals(40, shelf.selectedId) }
        shelf.followCursor(3)
        assertEquals(3, shelf.selectedId)
    }
}

class PadGlyphsTest {
    private val retroid = io.github.twinportgames.buttons.LayoutDetector.buttonLayout(
        io.github.twinportgames.buttons.LayoutSetting.AUTO, io.github.twinportgames.buttons.PadInfo(0x2022, 0x3001, "Retroid Pocket Controller"))
    private val xbox = io.github.twinportgames.buttons.LayoutDetector.buttonLayout(
        io.github.twinportgames.buttons.LayoutSetting.AUTO, io.github.twinportgames.buttons.PadInfo(0x045E, 0x0B13, "Xbox Wireless Controller"))
    private val positionalNintendo = io.github.twinportgames.buttons.ButtonLayout(io.github.twinportgames.buttons.Layout.NINTENDO, systemSwapActive = false)
    private fun icon(token: String) = ControlText.split(token).single().icon!!
    /** The letter a set shows on a face frame. */
    private fun letter(set: PadGlyphs.IconSet, frame: Int) = set.faces[frame - 4]

    @org.junit.Test fun retroidGetsSwitchIcons() {
        assertEquals(PadGlyphs.IconSet.SWITCH, PadGlyphs.setFor(retroid, 0))
        assertEquals(PadGlyphs.IconSet.SWITCH, PadGlyphs.setFor(retroid, null)) // the pad wins over the game's own choice
    }
    @org.junit.Test fun xboxPadGetsXboxIcons() {
        assertEquals(PadGlyphs.IconSet.XBOX, PadGlyphs.setFor(xbox, 2))
    }
    @org.junit.Test fun noPadFallsBackToTheGamesSet() {
        assertEquals(PadGlyphs.IconSet.XBOX, PadGlyphs.setFor(null, 0))
        assertEquals(PadGlyphs.IconSet.PLAYSTATION, PadGlyphs.setFor(null, 1))
        assertEquals(PadGlyphs.IconSet.GENERIC, PadGlyphs.setFor(null, 2))
        assertEquals(PadGlyphs.IconSet.GENERIC, PadGlyphs.setFor(null, null))
    }
    @org.junit.Test fun retroidShowsTheSameLettersAsTheTopScreen() {
        // The top screen draws the Xbox set with the game's frames: "[2:" is A, "[1:" is X. The Retroid pad sends keycodes by
        // printed label, so those are the buttons printed A and X; the Switch set must show the same letters.
        for (token in listOf("[1:", "[2:")) {
            val game = icon(token)
            val drawn = PadGlyphs.frame(PadGlyphs.IconSet.SWITCH, retroid, game)
            assertEquals(letter(PadGlyphs.IconSet.XBOX, game), letter(PadGlyphs.IconSet.SWITCH, drawn))
        }
        assertEquals(5, PadGlyphs.frame(PadGlyphs.IconSet.SWITCH, retroid, icon("[2:"))) // the Switch set's A
        assertEquals(7, PadGlyphs.frame(PadGlyphs.IconSet.SWITCH, retroid, icon("[1:"))) // the Switch set's X
    }
    @org.junit.Test fun xboxPadKeepsTheGamesFrames() {
        for (f in 0..14) assertEquals(f, PadGlyphs.frame(PadGlyphs.IconSet.XBOX, xbox, f))
    }
    @org.junit.Test fun positionalNintendoPadShowsItsPrintedLetters() {
        // gp_face1 is the south button there, printed B: the Switch set's own frame for it.
        assertEquals('B', letter(PadGlyphs.IconSet.SWITCH, PadGlyphs.frame(PadGlyphs.IconSet.SWITCH, positionalNintendo, 4)))
        assertEquals('Y', letter(PadGlyphs.IconSet.SWITCH, PadGlyphs.frame(PadGlyphs.IconSet.SWITCH, positionalNintendo, 6)))
    }
    @org.junit.Test fun dpadShouldersAndStartKeepTheirFrames() {
        for (f in listOf(0, 1, 2, 3, 8, 9, 10, 11, 12, 13)) assertEquals(f, PadGlyphs.frame(PadGlyphs.IconSet.SWITCH, retroid, f))
    }
    @org.junit.Test fun setsWithoutLettersKeepTheGamesFrames() {
        for (f in 4..7) {
            assertEquals(f, PadGlyphs.frame(PadGlyphs.IconSet.GENERIC, retroid, f))
            assertEquals(f, PadGlyphs.frame(PadGlyphs.IconSet.PLAYSTATION, null, f))
        }
    }
    @org.junit.Test fun gameSetFollowsTheGamesOwnOrder() {
        // scrDefineIconStyles: JOY_TYPE_XBOX 0, JOY_TYPE_PLAYSTATION 1, JOY_TYPE_GENERIC 2.
        assertEquals(listOf(6102, 6100, 6099), listOf(0, 1, 2).map { PadGlyphs.gameSet(it).sprite })
    }
}
