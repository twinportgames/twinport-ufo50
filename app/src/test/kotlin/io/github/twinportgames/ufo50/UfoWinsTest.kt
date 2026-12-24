package io.github.twinportgames.ufo50

import org.junit.Assert.*
import org.junit.Test

/**
 * The WINS tab against a save built from the format (never a player's save): base64 of one flat JSON object with `game0_<name><gameID>`
 * keys. The expected lines are what the game's own info panel printed for this very save in the desktop headless runner (pinned
 * build): 7 plays, 2:10:44, 3RD MOST PLAYED; ROOMS SEEN: 12, ITEMS FOUND: 3; best time 00:42:15.370; the cherry goal; the garden goal
 * with 25 filled in; GAVE TRAPDOOR.
 */
class UfoWinsTest {
    private val GAME = 40 // Barbuta's mGameID

    /** The game's own words, as its text files give them (0_Text.json for the hub, 40_Text.json for the game). */
    private val hub = mapOf(
        "info_head_awards" to "WINS", "info_head_garden" to "GARDEN", "info_head_time_spent" to "TIME SPENT", "info_head_statistics" to "STATISTICS",
        "info_awd_gold_goal" to "FOR *...", "info_awd_gold_time" to "* BEST TIME...", "info_awd_cherry_goal" to "FOR *...", "info_awd_cherry_time" to "* BEST TIME...",
        "info_awd_empty" to "-NO RECORD-", "info_garden_goal" to "TO GIVE A @ GIFT...", "info_garden_gift" to "@ GAVE *************", "info_garden_empty" to "-NO RECORD-",
        "info_time_plays" to "NUMBER OF PLAYS:", "info_time_total_playtime" to "TOTAL PLAYTIME:", "info_time_ranking" to "RANKING:", "info_time_empty" to "-NO RECORD-",
        "info_time_rank_1st" to "MOST PLAYED!", "info_time_rank_st" to "**ST MOST PLAYED", "info_time_rank_nd" to "**ND MOST PLAYED",
        "info_time_rank_rd" to "**RD MOST PLAYED", "info_time_rank_th" to "**TH MOST PLAYED", "info_stat_empty" to "-NO RECORD-",
    )
    private val game = mapOf("gold_goal" to "LIBERATE THE CASTLE", "cherry_goal" to "WIN WITH MAX EGGS", "garden_goal" to "VISIT AT LEAST ** ROOMS",
        "detail_1" to "ROOMS SEEN", "detail_2" to "ITEMS FOUND")

    /** A save file's text for [values]: numbers stay JSON numbers and strings stay strings, as the game's json_stringify writes them. */
    private fun saveFile(values: Map<String, Any>): String {
        val json = values.entries.joinToString(",", "{", "}") { (k, v) -> "\"$k\":" + if (v is String) "\"$v\"" else "$v" }
        return java.util.Base64.getEncoder().encodeToString(json.toByteArray())
    }

    private val afterGold = mapOf<String, Any>(
        "game0_gameRunCount40" to 7.0, "game0_gameTimeSum40" to 7844000.0, "game0_goldTime40" to 2535370.0, "game0_gameWin40" to 1.0,
        "game0_valueGoldGoal40" to "0", "game0_valueCherryGoal40" to "0", "game0_valueGardenGoal40" to "25",
        "game0_gardenTime40" to 123456.0, "game0_gardenWin40" to 1.0, "game0_detailValue140" to "12", "game0_detailValue240" to "3",
        "game0_gameTimeSum1" to 9000000.0, "game0_gameTimeSum2" to 8000000.0, "game0_gameRunCount1" to 3.0,
        "profileName" to "TEST",
    )
    private val beforeGold = mapOf<String, Any>(
        "game0_gameRunCount40" to 2.0, "game0_gameTimeSum40" to 1082000.0,
        "game0_valueGoldGoal40" to "0", "game0_valueCherryGoal40" to "0", "game0_valueGardenGoal40" to "25",
        "game0_gameTimeSum1" to 9000000.0, "game0_gameTimeSum2" to 8000000.0,
    )

    private fun source(values: Map<String, Any>, gift: String? = "TRAPDOOR") = WinsSource(GAME, UfoSave.parse(saveFile(values))!!, game, hub, gift)
    private fun texts(lines: List<WinsLine>) = lines.map { it.text }

    @Test fun theSaveFileIsBase64OfAFlatJsonObject() {
        val s = UfoSave.parse(saveFile(afterGold))!!
        assertEquals("7", s["game0_gameRunCount40"]); assertEquals("2535370", s["game0_goldTime40"]); assertEquals("25", s["game0_valueGardenGoal40"])
        assertEquals("TEST", s["profileName"])
        assertEquals("save1.ufo", UfoSave.fileName(1))
        assertNull(UfoSave.parse("not a save")); assertNull(UfoSave.parse(""))
        assertEquals("1.50", UfoSave.parse(saveFile(mapOf("a" to 1.5)))!!["a"])
        // The game writes the file with line breaks in the base64 on some systems; they do not matter.
        assertEquals(s, UfoSave.parse(saveFile(afterGold).chunked(60).joinToString("\r\n")))
    }

    @Test fun afterGoldTheBestTimeReplacesTheGoalAndTheCherryGoalAppears() {
        val c = WinsPage.build(source(afterGold))
        assertEquals(1, c.win)
        assertEquals(listOf("* BEST TIME...", "00:42:15.370", "FOR *...", "WIN WITH MAX EGGS"), texts(c.awards))
        assertEquals(listOf(WinsLine.Kind.GOLD, WinsLine.Kind.GOLD, WinsLine.Kind.CHERRY, WinsLine.Kind.CHERRY), c.awards.map { it.kind })
        assertEquals(listOf(1, 1, 2, 2), c.awards.map { it.star }) // the trophy, then the cherry, in place of '*'
    }

    @Test fun beforeGoldOnlyTheGoldGoalShows() {
        val c = WinsPage.build(source(beforeGold))
        assertEquals(0, c.win)
        assertEquals(listOf("FOR *...", "LIBERATE THE CASTLE"), texts(c.awards))
        assertTrue(c.awards.all { it.kind == WinsLine.Kind.GOLD })
        // The gift's name stays hidden until it is given, exactly as the game hides it.
        assertEquals(listOf("TO GIVE A @ GIFT...", "VISIT AT LEAST 25 ROOMS"), texts(c.garden))
        assertFalse(texts(c.garden).any { it.contains("TRAPDOOR") })
    }

    @Test fun theGiftIsNamedOnlyOnceGiven() {
        val c = WinsPage.build(source(afterGold))
        assertEquals(listOf("TO GIVE A @ GIFT...", "VISIT AT LEAST 25 ROOMS", "@ GAVE TRAPDOOR"), texts(c.garden))
        assertEquals(listOf(3, 0, 4), c.garden.map { it.at }) // the gift icon, then the check mark
        assertEquals("@ GAVE GIFT", WinsPage.build(source(afterGold, gift = null)).garden.last().text) // the game's own stand-in
    }

    @Test fun timeSpentFollowsTheGamesFormatsAndRank() {
        assertEquals(listOf("NUMBER OF PLAYS:" to "7", "TOTAL PLAYTIME:" to "2:10:44", "RANKING:" to "3RD MOST PLAYED"), WinsPage.build(source(afterGold)).time)
        assertEquals("0:18:02", WinsPage.build(source(beforeGold)).time!![1].second)
        assertEquals("MOST PLAYED!", WinsPage.build(source(afterGold - "game0_gameTimeSum1" - "game0_gameTimeSum2")).time!![2].second)
        assertEquals("0:00:00", WinsPage.playTime(999.0)); assertEquals("9999:00:00", WinsPage.playTime(10000.0 * 3600000))
        assertEquals("00:00:01.05", WinsPage.bestTime(1005.0)) // the game pads the milliseconds to two digits only
        assertEquals("01:02:03.004".replace("004", "04"), WinsPage.bestTime(3723004.0))
        val names = hub
        assertEquals(listOf("2ND MOST PLAYED", "11TH MOST PLAYED", "12TH MOST PLAYED", "13TH MOST PLAYED", "21ST MOST PLAYED", "22ND MOST PLAYED", "43RD MOST PLAYED", "50TH MOST PLAYED"),
            listOf(2, 11, 12, 13, 21, 22, 43, 50).map { WinsPage.rankText(it, names) })
    }

    @Test fun rankCountsOnlyTheFiftyHubGames() {
        val s = UfoSave.parse(saveFile(mapOf("game0_gameTimeSum40" to 10.0, "game0_gameTimeSum51" to 99.0, "game0_gameTimeSum50" to 20.0, "game0_gameTimeSum40x" to 99.0)))!!
        assertEquals(2, WinsPage.rank(s, 40))
    }

    @Test fun statisticsPairTheGamesLabelsWithTheSavesValues() {
        assertEquals(listOf("ROOMS SEEN:" to "12", "ITEMS FOUND:" to "3"), WinsPage.build(source(afterGold)).stats)
        assertEquals(listOf("ITEMS FOUND:" to "3"), WinsPage.build(source(afterGold - "game0_detailValue140")).stats) // a label shows only with a value
        assertTrue(WinsPage.build(source(beforeGold)).stats.isEmpty())
        // With no detail values the game falls back to the save's own tracked pairs.
        val tracked = WinsPage.build(source(beforeGold + mapOf("game0_trackVarName140" to "DEATHS", "game0_trackVarValue140" to "9")))
        assertEquals(listOf("DEATHS:" to "9"), tracked.stats)
    }

    @Test fun aGameNeverPlayedShowsTheGamesEmptyLines() {
        val c = WinsPage.build(WinsSource(GAME, emptyMap(), game, hub, "TRAPDOOR"))
        assertTrue(c.awards.isEmpty()); assertTrue(c.garden.isEmpty()); assertNull(c.time); assertTrue(c.stats.isEmpty())
        val ops = WinsLayout.ops(c)
        // No goal, no gift name, no number: the goals appear only once the game itself has written them to the save.
        assertEquals(listOf("-NO RECORD-", "-NO RECORD-", "-NO RECORD-", "-NO RECORD-"), ops.filterIsInstance<WinsOp.Text>().map { it.text })
        assertTrue(ops.filterIsInstance<WinsOp.Text>().all { it.color == UfoColors.DIM })
    }

    // ---- layout: the approved mock's positions (spikes/rich-mocks/ufo50_rich.py, wins()) ----

    private fun text(ops: List<WinsOp>, s: String) = ops.filterIsInstance<WinsOp.Text>().first { it.text == s }
    private fun heading(ops: List<WinsOp>, s: String) = ops.filterIsInstance<WinsOp.Heading>().first { it.label == s }

    @Test fun beforeGoldMatchesTheMock() {
        val ops = WinsLayout.ops(WinsPage.build(source(beforeGold)))
        assertEquals(WinsOp.Heading(56, 36, 4, "WINS"), heading(ops, "WINS"))
        assertEquals(WinsOp.Text(56, 50, "FOR *...", UfoColors.YELLOW, star = 1), text(ops, "FOR *..."))
        assertEquals(WinsOp.Text(56, 60, "LIBERATE THE CASTLE", UfoColors.YELLOW, star = 1), text(ops, "LIBERATE THE CASTLE"))
        assertEquals(WinsOp.Heading(14, 96, 5, "GARDEN"), heading(ops, "GARDEN"))
        assertEquals(WinsOp.Text(14, 110, "TO GIVE A @ GIFT...", null, at = 3), text(ops, "TO GIVE A @ GIFT..."))
        assertEquals(WinsOp.Text(14, 120, "VISIT AT LEAST 25 ROOMS", null), text(ops, "VISIT AT LEAST 25 ROOMS"))
        assertEquals(WinsOp.Heading(14, 136, 2, "TIME SPENT"), heading(ops, "TIME SPENT"))
        assertEquals(WinsOp.Text(14, 150, "NUMBER OF PLAYS:", null), text(ops, "NUMBER OF PLAYS:"))
        assertEquals(WinsOp.Text(306 - 8, 150, "2", null), text(ops, "2"))
        assertEquals(WinsOp.Text(306 - 8 * 7, 160, "0:18:02", null), text(ops, "0:18:02"))
        assertEquals(WinsOp.Text(306 - 8 * 15, 170, "3RD MOST PLAYED", null), text(ops, "3RD MOST PLAYED"))
        assertEquals(WinsOp.Heading(14, 184, 3, "STATISTICS"), heading(ops, "STATISTICS"))
        assertEquals(WinsOp.Text(14, 198, "-NO RECORD-", UfoColors.DIM), text(ops, "-NO RECORD-"))
    }

    @Test fun afterGoldTheCrowdedCaseMatchesTheMock() {
        // The mock's crowded case: gold won, the gift not given yet.
        val ops = WinsLayout.ops(WinsPage.build(source(afterGold - "game0_gardenTime40" - "game0_detailValue140" - "game0_detailValue240")))
        assertEquals(WinsOp.Text(56, 50, "* BEST TIME...", UfoColors.YELLOW, star = 1), text(ops, "* BEST TIME..."))
        assertEquals(60, text(ops, "00:42:15.370").y)
        assertEquals(WinsOp.Text(56, 72, "FOR *...", WinsLayout.CHERRY, star = 2), text(ops, "FOR *..."))
        assertEquals(WinsOp.Text(56, 82, "WIN WITH MAX EGGS", WinsLayout.CHERRY, star = 2), text(ops, "WIN WITH MAX EGGS"))
        assertEquals(96, heading(ops, "GARDEN").y); assertEquals(136, heading(ops, "TIME SPENT").y); assertEquals(184, heading(ops, "STATISTICS").y)
        assertEquals(198, text(ops, "-NO RECORD-").y)
    }

    @Test fun aFullPageClosesUpToShowEveryRecord() {
        // Gold won, the gift given, two records: the mock's rows hold one record, so GARDEN gives up its lead-in (the GAVE line says it).
        val ops = WinsLayout.ops(WinsPage.build(source(afterGold)))
        assertTrue(ops.filterIsInstance<WinsOp.Text>().none { it.text == "TO GIVE A @ GIFT..." })
        assertEquals(110, text(ops, "VISIT AT LEAST 25 ROOMS").y); assertEquals(120, text(ops, "@ GAVE TRAPDOOR").y)
        assertEquals(136, heading(ops, "TIME SPENT").y); assertEquals(184, heading(ops, "STATISTICS").y)
        assertEquals(WinsOp.Text(14, 198, "ROOMS SEEN:", null), text(ops, "ROOMS SEEN:"))
        assertEquals(WinsOp.Text(306 - 16, 198, "12", null), text(ops, "12"))
        assertInside(ops)
    }

    @Test fun beforeGoldTheSpareRowsGoToTheRecords() {
        // Two WINS lines leave rows free: with more records than the mock's page holds, the sections close up and all of them show.
        val ops = WinsLayout.ops(WinsPage.build(source(beforeGold + mapOf("game0_detailValue140" to "12", "game0_detailValue240" to "3"))))
        assertEquals(74, heading(ops, "GARDEN").y) // right under the cartridge and the gold goal
        assertEquals(WinsOp.Text(14, 176, "ROOMS SEEN:", null), text(ops, "ROOMS SEEN:"))
        assertEquals(WinsOp.Text(14, 186, "ITEMS FOUND:", null), text(ops, "ITEMS FOUND:"))
        assertInside(ops)
        // One record fits the mock's page as it is: nothing moves.
        val one = WinsLayout.ops(WinsPage.build(source(beforeGold + mapOf("game0_detailValue140" to "12"))))
        assertEquals(96, heading(one, "GARDEN").y); assertEquals(198, text(one, "ROOMS SEEN:").y)
    }

    @Test fun nothingEverLeavesThePanel() {
        // Long goals (two lines each at 30 characters), the gift given, ten records.
        val long = game + mapOf("gold_goal" to "DEFEAT THE ABYSS LORD AND ESCAPE GNOTHROK KEEP", "cherry_goal" to "DEFEAT THE ABYSS LORD WITH THE RED STAR SWORD",
            "garden_goal" to "BE THE RICHEST PLAYER IN A SINGLE PLAYER GAME THAT LASTS ** ROUNDS") + (1..10).associate { "detail_$it" to "A RATHER LONG RECORD LABEL NUMBER $it" }
        val values = afterGold - "game0_goldTime40" + (1..10).associate { "game0_detailValue${it}40" to "1234567" }
        for (v in listOf(values, values - "game0_gardenTime40", afterGold, beforeGold)) {
            val ops = WinsLayout.ops(WinsPage.build(WinsSource(GAME, UfoSave.parse(saveFile(v))!!, long, hub, "A VERY LONG GIFT NAME")))
            assertInside(ops)
            // Sections never overlap: every row is used by one section's text only.
            val ys = ops.map { when (it) { is WinsOp.Heading -> it.y; is WinsOp.Text -> it.y } }
            assertEquals(ys.sorted(), ys.sortedBy { it })
            for ((a, b) in ops.filterIsInstance<WinsOp.Heading>().zipWithNext()) assertTrue(b.y - a.y >= WinsLayout.HEAD_H + WinsLayout.LINE_H)
        }
    }

    private fun assertInside(ops: List<WinsOp>) {
        for (op in ops) when (op) {
            is WinsOp.Heading -> assertTrue("$op", op.y >= 34 && op.y + 9 <= WinsLayout.BOTTOM && op.x + 22 + 8 * op.label.length <= WinsLayout.RIGHT + 4)
            is WinsOp.Text -> assertTrue("$op", op.x >= WinsLayout.LEFT && op.x + 8 * op.text.length <= WinsLayout.RIGHT + 4 && op.y + 8 <= WinsLayout.BOTTOM)
        }
    }

    @Test fun aLabelIsNeverLeftWithoutItsValue() {
        val lines = WinsLayout.statLines(listOf("A RATHER LONG RECORD LABEL NUMBER ONE:" to "1234567", "SHORT:" to "1"))
        assertEquals(listOf("A RATHER LONG RECORD LABEL NUMBER ONE:" to null, "" to "1234567", "SHORT:" to "1"), lines)
    }

    /** Writes the draw lists of the two mocked states where a desktop rasteriser can pick them up (build/wins-ops.txt); no game data in it beyond the words above. */
    @Test fun dumpTheMockStatesForAHeadlessRender() {
        val out = StringBuilder()
        for ((name, v) in listOf("before_gold" to beforeGold, "after_gold" to afterGold - "game0_gardenTime40" - "game0_detailValue140" - "game0_detailValue240", "full" to afterGold)) {
            val c = WinsPage.build(source(v))
            out.append("state\t$name\t${c.win}\n")
            for (op in WinsLayout.ops(c)) when (op) {
                is WinsOp.Heading -> out.append("heading\t${op.x}\t${op.y}\t${op.icon}\t${op.label}\n")
                is WinsOp.Text -> out.append("text\t${op.x}\t${op.y}\t${op.color?.let { "%08X".format(it) } ?: "-"}\t${op.star}\t${op.at}\t${op.text}\n")
            }
        }
        java.io.File("build").mkdirs(); java.io.File("build/wins-ops.txt").writeText(out.toString())
    }
}
