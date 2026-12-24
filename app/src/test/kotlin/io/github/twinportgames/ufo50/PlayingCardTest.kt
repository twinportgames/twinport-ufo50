package io.github.twinportgames.ufo50

import io.github.twinportgames.ufo50.engine.GameText
import org.junit.Assert.*
import org.junit.Test

/**
 * The companion while a game runs (the hub is gone and the card knows its game): the strip is PLAYING / INFO / WINS and PLAYING is one
 * page with the cartridge, our session clock, the game's controls, its goals and its records (user-approved mock, 2026-12-24).
 * The save is built from the format, never a player's save.
 */
class PlayingCardTest {
    private val hub = mapOf(
        "info_head_awards" to "WINS", "info_head_garden" to "GARDEN", "info_head_time_spent" to "TIME SPENT", "info_head_statistics" to "STATISTICS",
        "info_head_controls" to "CONTROLS",
        "info_awd_gold_goal" to "FOR *...", "info_awd_gold_time" to "* BEST TIME...", "info_awd_cherry_goal" to "FOR *...", "info_awd_cherry_time" to "* BEST TIME...",
        "info_awd_empty" to "-NO RECORD-", "info_garden_goal" to "TO GIVE A @ GIFT...", "info_garden_gift" to "@ GAVE *************", "info_garden_empty" to "-NO RECORD-",
        "info_time_plays" to "NUMBER OF PLAYS:", "info_time_total_playtime" to "TOTAL PLAYTIME:", "info_time_ranking" to "RANKING:", "info_time_empty" to "-NO RECORD-",
        "info_time_rank_1st" to "MOST PLAYED!", "info_time_rank_th" to "**TH MOST PLAYED", "info_stat_empty" to "-NO RECORD-",
    )
    private val game = mapOf("gold_goal" to "LIBERATE THE CASTLE", "cherry_goal" to "WIN WITH MAX EGGS", "garden_goal" to "VISIT AT LEAST ** ROOMS",
        "detail_1" to "ROOMS SEEN", "detail_2" to "ITEMS FOUND")
    /** The mock's save: played 3 times for 0:48:02, not yet won. */
    private val beforeGold = mapOf(
        "game0_gameRunCount40" to "3", "game0_gameTimeSum40" to "2882000",
        "game0_valueGoldGoal40" to "0", "game0_valueCherryGoal40" to "0", "game0_valueGardenGoal40" to "25",
        "game0_detailValue140" to "12", "game0_detailValue240" to "2",
    )
    private val afterGold = beforeGold + mapOf("game0_gameWin40" to "1", "game0_goldTime40" to "2535370", "game0_gardenTime40" to "5")
    private val text = GameText("BARBUTA", 1982, "A DESCRIPTION", "A HISTORY", listOf("[2: JUMP", "[1: ATTACK"))

    private fun wins(save: Map<String, String>) = PlayingCard.wins(WinsSource(40, save, game, hub, "TRAPDOOR"))
    private fun card(save: Map<String, String> = beforeGold, t: GameText? = text, sessionMs: Long = 760_000) = PlayingCard.build(t, wins(save), sessionMs)
    private fun headings(ops: List<PlayingOp>) = ops.filterIsInstance<PlayingOp.Heading>()
    private fun texts(ops: List<PlayingOp>) = ops.filterIsInstance<PlayingOp.Text>()

    // ---- the session clock ----

    @Test fun theSessionStartsWhenTheHubClosesIntoAGame() {
        val c = SessionClock()
        assertFalse(c.offer(inGame = false, nowMs = 1_000)); assertEquals(0, c.ms)
        assertTrue("a new session", c.offer(inGame = true, nowMs = 1_200)); assertEquals(0, c.ms)
        assertFalse(c.offer(inGame = true, nowMs = 1_400)); assertEquals(200, c.ms)
        c.offer(inGame = true, nowMs = 1_600); assertEquals(400, c.ms)
    }

    @Test fun timeWhileTheRunnerIsPausedIsNotCounted() {
        val c = SessionClock()
        c.offer(false, 0); c.offer(true, 200); c.offer(true, 400)
        // The runner was paused for ten minutes: no reading came. The next one adds one reading's worth at most.
        c.offer(true, 600_400)
        assertEquals(200 + SessionClock.CAP_MS, c.ms)
        c.offer(true, 600_600); assertEquals(400 + SessionClock.CAP_MS, c.ms)
    }

    @Test fun aNewGameFromTheHubStartsANewSession() {
        val c = SessionClock()
        c.offer(false, 0); c.offer(true, 200); c.offer(true, 400); c.offer(true, 600)
        c.offer(false, 800); assertEquals("back in the hub the value stays", 400, c.ms)
        assertTrue(c.offer(true, 1_000)); assertEquals(0, c.ms)
    }

    @Test fun aClockThatGoesBackAddsNothing() {
        val c = SessionClock()
        c.offer(false, 0); c.offer(true, 1_000); c.offer(true, 900)
        assertEquals(0, c.ms)
    }

    @Test fun theSessionReadsAsHoursMinutesSeconds() {
        assertEquals("0:00:00", SessionClock.format(0))
        assertEquals("0:12:40", SessionClock.format(760_000))
        assertEquals("0:12:40", SessionClock.format(760_999))
        assertEquals("12:03:09", SessionClock.format(((12 * 60 + 3) * 60 + 9) * 1000L))
    }

    // ---- the tab strip ----

    @Test fun inTheHubTheStripIsInfoControlsShelf() {
        assertEquals(listOf(Tab.INFO, Tab.CONTROLS, Tab.SHELF), CompanionTabs.strip(inGame = false))
    }

    @Test fun inAGameTheStripIsPlayingInfoWins() {
        assertEquals(listOf(Tab.PLAYING, Tab.INFO, Tab.WINS), CompanionTabs.strip(inGame = true))
        assertEquals("PLAYING", Tab.PLAYING.label)
    }

    /** 50 icons ten to a row, ids from 1. */
    private val icons = DoubleArray(300).also { a ->
        for (k in 0 until 50) { a[k * 6] = k + 1.0; a[k * 6 + 1] = 16.0 + 36.0 * (k % 10); a[k * 6 + 2] = 8.0 + 38.0 * (k / 10); a[k * 6 + 3] = k + 1.0 }
    }

    @Test fun aGameIsRunningOnceTheHubsObjectIsGoneAndTheCardKnowsItsGame() {
        val hubUp = HubProbe.parse(doubleArrayOf(5.0), intArrayOf(1), icons)
        val profileScreen = HubProbe.parse(doubleArrayOf(5.0), intArrayOf(1)) // oLibrary runs the title and profile screens, its icons gone
        val game = HubProbe.parse(doubleArrayOf(5.0), intArrayOf(0))
        assertTrue(hubUp.up); assertTrue(hubUp.library)
        assertFalse(profileScreen.up); assertTrue(profileScreen.library)
        assertFalse(game.up); assertFalse(game.library)
        assertTrue(CompanionTabs.inGame(game.library, cardKnown = true))
        assertFalse("the hub", CompanionTabs.inGame(hubUp.library, cardKnown = true))
        assertFalse("the profile screen is not a game", CompanionTabs.inGame(profileScreen.library, cardKnown = true))
        assertFalse("before the hub: the intro", CompanionTabs.inGame(game.library, cardKnown = false))
        assertTrue(CompanionModel(hubUp = false, cardKnown = true).inGame)
        assertFalse(CompanionModel(hubUp = false, cardKnown = true, inGame = false).inGame)
    }

    @Test fun eachStripKeepsItsOwnChoiceAndAGameOpensOnPlaying() {
        val t = TabChoice()
        assertEquals(Tab.SHELF, t.shown(inGame = false)); assertEquals(Tab.PLAYING, t.shown(inGame = true))
        t.tap(0, inGame = false); assertEquals(Tab.INFO, t.shown(false))
        t.tap(2, inGame = true); assertEquals(Tab.WINS, t.shown(true))
        assertEquals("the hub's choice is its own", Tab.INFO, t.shown(false))
        t.gameStarted(); assertEquals(Tab.PLAYING, t.shown(true)); assertEquals(Tab.INFO, t.shown(false))
        t.tap(7, inGame = true); assertEquals("no such slot", Tab.PLAYING, t.shown(true))
    }

    @Test fun threeTabsFitTheStripWithTheirLabels() {
        assertEquals(0, TabStrip.slot(10, 230)); assertEquals(1, TabStrip.slot(TabStrip.x0(1) + 50, 225)); assertEquals(2, TabStrip.slot(TabStrip.x1(2), TabStrip.Y1))
        assertNull(TabStrip.slot(TabStrip.x1(0) + 1, 230)); assertNull(TabStrip.slot(50, TabStrip.Y0 - 1))
        assertTrue(TabStrip.x1(2) < 320)
        for (t in Tab.values()) assertTrue(t.label, t.label.length * 8 <= TabStrip.W - 8)
    }

    // ---- what the card says ----

    @Test fun theCardCarriesTheSaveTheGoalsAndTheRecords() {
        val c = card()
        assertEquals(0, c.win)
        assertEquals("0:12:40", c.session)
        assertEquals("0:48:02", c.total); assertEquals("3", c.plays)
        assertEquals("CONTROLS", c.controlsHead)
        assertEquals(listOf("[2: JUMP", "[1: ATTACK"), c.controls)
        assertEquals(listOf("FOR *...", "LIBERATE THE CASTLE"), c.wins!!.awards.map { it.text })
        assertEquals(listOf("TO GIVE A @ GIFT...", "VISIT AT LEAST 25 ROOMS"), c.wins!!.garden.map { it.text })
        assertEquals(listOf("ROOMS SEEN" to "12", "ITEMS FOUND" to "2"), c.stats)
    }

    @Test fun theGoalsFollowTheGamesOwnGating() {
        val c = card(afterGold)
        assertEquals("the gold cartridge", 1, c.win)
        assertEquals(listOf("* BEST TIME...", "00:42:15.370", "FOR *...", "WIN WITH MAX EGGS"), c.wins!!.awards.map { it.text })
        assertEquals(listOf("TO GIVE A @ GIFT...", "VISIT AT LEAST 25 ROOMS", "@ GAVE TRAPDOOR"), c.wins!!.garden.map { it.text })
    }

    @Test fun onlyTheFirstFourControlLinesShowAndGapsAreLeftOut() {
        val t = GameText("X", 1984, null, null, listOf("[1: A", "", "[2: B", "{L}{R}: C", "", "[S: D", "[1+[2: E"))
        assertEquals(listOf("[1: A", "[2: B", "{L}{R}: C", "[S: D"), card(t = t).controls)
    }

    @Test fun goalLinesWrapToTheRightColumn() {
        val long = game + ("gold_goal" to "DEFEAT THE VERY LAST BOSS OF THE CASTLE")
        val c = PlayingCard.build(text, PlayingCard.wins(WinsSource(40, beforeGold, long, hub, null)), 0)
        assertEquals(listOf("FOR *...", "DEFEAT THE VERY LAST", "BOSS OF THE CASTLE"), c.wins!!.awards.map { it.text })
        assertTrue(c.wins!!.awards.all { it.text.length <= PlayingLayout.CHARS })
    }

    // ---- where it goes: the mock's places (spikes/um1/ufo50_ingame.py, opt_a) ----

    @Test fun theMockSaveLandsOnTheMocksPixels() {
        val ops = PlayingLayout.ops(card())
        assertEquals(PlayingOp.Cart(14, 36, 3, 0), ops.filterIsInstance<PlayingOp.Cart>().single())
        assertEquals(listOf(
            PlayingOp.Heading(14, 146, 2, "SESSION"), PlayingOp.Heading(118, 36, 1, "CONTROLS"), PlayingOp.Heading(118, 80, 4, "WINS"),
            PlayingOp.Heading(118, 122, 5, "GARDEN"), PlayingOp.Heading(118, 164, 3, "STATISTICS")), headings(ops))
        assertEquals(listOf(PlayingOp.Control(118, 50, "[2: JUMP"), PlayingOp.Control(118, 62, "[1: ATTACK")), ops.filterIsInstance<PlayingOp.Control>())
        val t = texts(ops)
        fun at(x: Int, y: Int) = t.single { it.x == x && it.y == y }
        assertEquals("0:12:40", at(14, 160).text)
        assertEquals(PlayingOp.Text(14, 176, "TOTAL:", UfoColors.LAVENDER), at(14, 176)); assertEquals("0:48:02", at(14, 186).text)
        assertEquals(PlayingOp.Text(14, 200, "PLAYS:", UfoColors.LAVENDER), at(14, 200)); assertEquals("3", at(70, 200).text)
        assertEquals(PlayingOp.Text(118, 94, "FOR *...", UfoColors.YELLOW, star = 1), at(118, 94))
        assertEquals(PlayingOp.Text(118, 104, "LIBERATE THE CASTLE", UfoColors.YELLOW, star = 1), at(118, 104))
        assertEquals(PlayingOp.Text(118, 136, "TO GIVE A @ GIFT...", null, at = 3), at(118, 136))
        assertEquals("VISIT AT LEAST 25 ROOMS", at(118, 146).text)
        assertEquals("ROOMS SEEN", at(118, 178).text); assertEquals("12", at(306 - 16, 178).text)
        assertEquals("ITEMS FOUND", at(118, 188).text); assertEquals("2", at(306 - 8, 188).text)
    }

    @Test fun aFullCardNeverDrawsBelowThePanelAndKeepsWholeRecords() {
        val t = GameText("X", 1984, null, null, listOf("[1: A", "[2: B", "{L}{R}: C", "[S: D"))
        val save = afterGold + (3..10).associate { "game0_detailValue${it}40" to "$it" }
        val g = game + (3..10).associate { "detail_$it" to "RECORD $it" }
        val ops = PlayingLayout.ops(PlayingCard.build(t, PlayingCard.wins(WinsSource(40, save, g, hub, "TRAPDOOR")), 0))
        for (op in ops) when (op) {
            is PlayingOp.Text -> { assertTrue("$op", op.y + 8 <= PlayingLayout.BOTTOM); assertTrue("$op", op.x + 8 * op.text.length <= PlayingLayout.RIGHT) }
            is PlayingOp.Heading -> assertTrue("$op", op.y + 9 <= PlayingLayout.BOTTOM)
            is PlayingOp.Control -> assertTrue("$op", op.y + 8 <= PlayingLayout.BOTTOM)
            is PlayingOp.Cart -> {}
        }
        // The goals stay: WINS and GARDEN are whole; STATISTICS gives way (it is all on the WINS tab).
        assertTrue(texts(ops).any { it.text == "WIN WITH MAX EGGS" }); assertTrue(texts(ops).any { it.text == "@ GAVE TRAPDOOR" })
        val h = headings(ops)
        // A heading is never left alone at the bottom.
        h.filter { it.x == PlayingLayout.X }.forEach { hd -> assertTrue("$hd", ops.any { (it is PlayingOp.Text && it.y == hd.y + 14) || (it is PlayingOp.Control && it.y == hd.y + 14) }) }
    }

    @Test fun aCardTooFullForTheMocksGapsClosesUpToKeepItsRecords() {
        // After gold: four WINS lines and three GARDEN lines. At the mock's gaps STATISTICS would not fit; closed up, its first record does.
        val ops = PlayingLayout.ops(card(afterGold))
        assertEquals(listOf(36, 76, 136, 184), headings(ops).filter { it.x == PlayingLayout.X }.map { it.y })
        val t = texts(ops)
        assertEquals(198, t.single { it.text == "ROOMS SEEN" }.y)
        assertFalse("the second record has no room", t.any { it.text == "ITEMS FOUND" })
        assertTrue(t.all { it.y + 8 <= PlayingLayout.BOTTOM })
    }

    @Test fun aLongRecordTakesTwoLinesWithItsValueRightAligned() {
        val g = game + ("detail_1" to "ROOMS SEEN IN ONE RUN")
        val save = beforeGold + ("game0_detailValue140" to "1234")
        val ops = PlayingLayout.ops(PlayingCard.build(text, PlayingCard.wins(WinsSource(40, save, g, hub, null)), 0))
        val t = texts(ops)
        val label = t.single { it.text == "ROOMS SEEN IN ONE RUN" }; val value = t.single { it.text == "1234" }
        assertEquals(label.y + 10, value.y); assertEquals(306 - 32, value.x)
    }

    @Test fun aControlLineWiderThanTheColumnBreaksAtASpace() {
        assertEquals(listOf("[2: JUMP"), PlayingLayout.wrapControl("[2: JUMP"))
        assertEquals(listOf("DOUBLE TAP [1: SECONDARY", "WEAPON"), PlayingLayout.wrapControl("DOUBLE TAP [1: SECONDARY WEAPON"))
        assertEquals(listOf("UNITS CAN MOVE UP,", "DOWN, AND BACK."), PlayingLayout.wrapControl("UNITS CAN MOVE UP, DOWN, AND BACK."))
        for (row in PlayingLayout.wrapControl("[U: VIEW OPPONENT'S STATUS (2P ONLY)")) assertTrue(row, ControlText.width(row) <= PlayingLayout.RIGHT - PlayingLayout.X)
    }

    @Test fun controlsShowWholeLinesInFourRowsAtMost() {
        val two = listOf("UNITS CAN MOVE UP, DOWN, AND BACK.", "UNITS CAN SWAP WITH FRIENDLY UNITS.", "[1: SELECT")
        assertEquals(listOf("UNITS CAN MOVE UP,", "DOWN, AND BACK.", "UNITS CAN SWAP WITH", "FRIENDLY UNITS."), PlayingLayout.controlRows(two))
        // A wrapped line that would be cut in half is left out whole.
        assertEquals(listOf("[1: A", "[2: B", "[S: C"), PlayingLayout.controlRows(listOf("[1: A", "[2: B", "[S: C", "UNITS CAN MOVE UP, DOWN, AND BACK.")))
        val ops = PlayingLayout.ops(PlayingCard.build(GameText("X", 1984, null, null, two), null, 0))
        assertEquals(listOf(50, 62, 74, 86), ops.filterIsInstance<PlayingOp.Control>().map { it.y })
    }

    @Test fun aWordWiderThanTheColumnIsCutAtThePanelsEdge() {
        val pieces = PlayingLayout.controlPieces("[U/[D/[L/[R:ABCDEFGHIJKLMNOPQRSTUVWXYZ", PlayingLayout.X)
        assertTrue(pieces.isNotEmpty())
        for (p in pieces) assertTrue("$p", p.x + (if (p.icon != null) 16 else 8 * p.text.length) <= PlayingLayout.RIGHT)
        assertEquals(ControlText.layout("[2: JUMP", 118), PlayingLayout.controlPieces("[2: JUMP", 118))
    }

    // ---- never blank ----

    @Test fun withoutTheSaveOrTheWordsTheCardStillHasItsCartridgeClockAndControls() {
        val c = PlayingCard.build(text, null, 5_000)
        assertNull(c.total); assertNull(c.plays); assertEquals("CONTROLS", c.controlsHead)
        val ops = PlayingLayout.ops(c)
        assertEquals(1, ops.count { it is PlayingOp.Cart })
        assertEquals(listOf("SESSION", "CONTROLS"), headings(ops).map { it.label })
        assertEquals("0:00:05", texts(ops).single().text)
        assertEquals(2, ops.count { it is PlayingOp.Control })
        // Not even the game's text yet: the cartridge and the clock.
        assertEquals(listOf("SESSION"), headings(PlayingLayout.ops(PlayingCard.build(null, null, 0))).map { it.label })
    }

    @Test fun aGameNeverPlayedBeforeShowsNoTotals() {
        val c = card(mapOf("game0_valueGoldGoal40" to "0"))
        assertNull(c.total); assertNull(c.plays)
        assertFalse(texts(PlayingLayout.ops(c)).any { it.text == "TOTAL:" || it.text == "PLAYS:" })
    }

    @Test fun theLastGoodValueIsKeptWhileNothingNewIsRead() {
        val k = LastGood<String>()
        assertNull(k.offer(4, null))
        assertEquals("a", k.offer(4, "a"))
        assertEquals("nothing read this time: the last one stays", "a", k.offer(4, null))
        assertEquals("b", k.offer(4, "b"))
        assertNull("another game: never the old game's values", k.offer(5, null))
    }

    @Test fun aSaveCaughtMidWriteKeepsTheLastValues() {
        val dir = java.nio.file.Files.createTempDirectory("ufo-save").toFile()
        try {
            val f = java.io.File(dir, "save1.ufo"); val s = SaveFile()
            fun write(text: String, time: Long) { f.writeText(text); f.setLastModified(time) }
            write(java.util.Base64.getEncoder().encodeToString("""{"game0_gameRunCount40":3}""".toByteArray()), 1_000_000)
            s.refresh(f); assertEquals("3", s.values["game0_gameRunCount40"]); val v = s.version
            write("", 2_000_000); s.refresh(f)
            assertEquals("an unreadable file keeps the last good values", "3", s.values["game0_gameRunCount40"]); assertEquals(v, s.version)
            write(java.util.Base64.getEncoder().encodeToString("""{"game0_gameRunCount40":4}""".toByteArray()), 3_000_000)
            s.refresh(f); assertEquals("4", s.values["game0_gameRunCount40"]); assertEquals(v + 1, s.version)
            // Another profile's file is another save: nothing of the old one stays.
            s.refresh(java.io.File(dir, "save2.ufo")); assertTrue(s.values.isEmpty())
        } finally { dir.deleteRecursively() }
    }

    @Test fun infoAndWinsKeepTheirGameInTheGame() {
        val w = wins(beforeGold)
        val m = CompanionModel(Tab.WINS, hubUp = false, selectedGame = 4, text = text, cardKnown = true, wins = w)
        assertSame(w, UfoScreens.winsShown(m))
        assertEquals(text, UfoScreens.infoText(CompanionModel(Tab.INFO, hubUp = false, selectedGame = 4, text = text, cardKnown = true)))
        assertNull("before any game", UfoScreens.winsShown(CompanionModel(Tab.WINS, hubUp = false, wins = w)))
    }
}
