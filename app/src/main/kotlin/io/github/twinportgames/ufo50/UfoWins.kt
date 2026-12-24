package io.github.twinportgames.ufo50

import kotlin.math.floor
import kotlin.math.roundToLong

/**
 * The WINS tab: the hub info panel's WINS, GARDEN, TIME SPENT and STATISTICS pages on one companion page (ADR 0012: only what the
 * game's own panel shows, with the game's own gating). Everything here follows the pinned build's code (`oLibrary` user event 14 builds
 * the pages, `oLibrary` Draw prints them) and is pure, so it is tested against a save built from the format.
 *
 * Where the game keeps it: the profile save `save<N>.ufo` (N is `global.currFile`) is base64 of one flat JSON object. A per-game value
 * has the key `game0_<name><gameID>`, where gameID is the game's `mGameID` (Barbuta is 40), not its place in the hub. The panel reads
 * the file again every time it opens (`scrOpenCurrFile`), so the file is as current as the game's own panel.
 */
object UfoSave {
    /** The save file's name for profile [profile] (`global.SAVE_FILE` is "save*.ufo"). */
    fun fileName(profile: Int) = "save$profile.ufo"

    /** The save's keys and values as text (a number that is whole prints without a fraction, as GML's string() does), or null when it is not a save. */
    fun parse(fileText: String): Map<String, String>? = try {
        val json = org.json.JSONObject(String(java.util.Base64.getMimeDecoder().decode(fileText.trim()), Charsets.UTF_8))
        val out = HashMap<String, String>()
        for (k in json.keys()) {
            when (val v = json.get(k)) {
                is String -> out[k] = v
                is Number -> out[k] = v.toDouble().let { d -> if (d == floor(d) && !d.isInfinite()) d.toLong().toString() else "%.2f".format(java.util.Locale.ROOT, d) }
                is Boolean -> out[k] = if (v) "1" else "0"
                else -> {} // nested values are not part of what the info panel reads
            }
        }
        out
    } catch (e: Exception) { null }
}

/** Everything the page is built from: the save's values, the game's own words for this game and for the panel, and the gift's name. */
class WinsSource(
    val gameId: Int,                    // the game's mGameID (the save and text key), not the hub's id
    val save: Map<String, String>,      // UfoSave.parse of the profile's file; empty when there is none yet
    val gameText: Map<String, String>,  // global.TEXT_GAME[gameId]: gold_goal, cherry_goal, garden_goal, detail_1..10
    val hubText: Map<String, String>,   // global.TEXT_LIBRARY: the info_* keys in [WinsPage.HUB_KEYS]
    val giftName: String? = null,       // oPet_Buddy.itemName[gameId]; the game prints "GIFT" when it has none
)

/** One printed line. [star] and [at] are the sWinIcons frames drawn in place of '*' and '@' (the game's draw_text_with_sprites). */
data class WinsLine(val text: String, val kind: Kind, val star: Int = 0, val at: Int = 0) {
    enum class Kind { GOLD, CHERRY, PLAIN, EMPTY }
}

class WinsContent(
    val win: Int,                               // gameWin: 0 none, 1 gold, 2 cherry (the cartridge body the hub draws)
    val awards: List<WinsLine>,
    val garden: List<WinsLine>,
    val time: List<Pair<String, String>>?,      // label to value rows; null when never played (the game prints its empty line)
    val stats: List<Pair<String, String>>,      // label (with its colon) to value; empty when there are none
    val headings: List<String>,                 // WINS, GARDEN, TIME SPENT, STATISTICS in the game's words
    val emptyLines: List<String>,               // the game's "-NO RECORD-" line for each of the four sections
    val controlsHead: String = "",              // CONTROLS in the game's words (the PLAYING card's heading); "" when not read
)

object WinsPage {
    const val GOLD_WIN = 1; const val CHERRY_WIN = 2; const val GARDEN_WIN = 3; const val GENERIC_WIN = 4
    const val NUM_LIBRARY_GAMES = 50; const val NUM_GAME_DETAILS = 10
    /** The gift's stand-in when the pet object is not there (the game's own literal). */
    const val GIFT_FALLBACK = "GIFT"

    val HUB_KEYS = listOf(
        "info_head_awards", "info_head_garden", "info_head_time_spent", "info_head_statistics", "info_head_controls",
        "info_awd_gold_goal", "info_awd_gold_time", "info_awd_cherry_goal", "info_awd_cherry_time", "info_awd_empty",
        "info_garden_goal", "info_garden_gift", "info_garden_empty",
        "info_time_plays", "info_time_total_playtime", "info_time_ranking", "info_time_empty",
        "info_time_rank_1st", "info_time_rank_st", "info_time_rank_nd", "info_time_rank_rd", "info_time_rank_th",
        "info_stat_empty",
    )
    val GAME_KEYS = listOf("gold_goal", "cherry_goal", "garden_goal") + (1..NUM_GAME_DETAILS).map { "detail_$it" }

    private fun key(name: String) = "game0_$name"
    /** scrReadRealManual: the save's number, or [default] when the key is missing. */
    fun real(save: Map<String, String>, name: String, default: Double): Double = save[key(name)]?.toDoubleOrNull() ?: default
    /** scrReadStringManual: the save's value as text, or "". */
    fun string(save: Map<String, String>, name: String): String = save[key(name)] ?: ""

    /** scrStringVal / scrStringManualVal with one value: every run of '*' becomes [value]. */
    fun fill(template: String, value: String): String = template.replace(Regex("\\*+"), Regex.escapeReplacement(value))

    /** scrTimeBreakdown: milliseconds to hours, minutes, seconds, milliseconds. */
    fun breakdown(ms: Double): LongArray {
        val mils = ms.roundToLong(); val secs = Math.floorDiv(mils, 1000L); val mins = Math.floorDiv(secs, 60L); val hours = Math.floorDiv(mins, 60L)
        return longArrayOf(hours, mins - hours * 60, secs - mins * 60, mils - secs * 1000)
    }
    private fun two(n: Long) = if (n < 10) "0$n" else n.toString()

    /** scrTimeFormat(ms, 4), the best-time line: HH:MM:SS.mmm, where the game pads the milliseconds to two digits only. */
    fun bestTime(ms: Double): String = breakdown(ms).let { "${two(it[0])}:${two(it[1])}:${two(it[2])}.${two(it[3])}" }

    /** The TOTAL PLAYTIME value: scrTimeString (H:MM:SS.mmm, hours unpadded and capped at 9999) without its last four characters. */
    fun playTime(ms: Double): String {
        val t = breakdown(ms)
        val mils = when { t[3] < 10 -> "00${t[3]}"; t[3] < 100 -> "0${t[3]}"; else -> t[3].toString() }
        val s = "${if (t[0] > 9999) "9999" else t[0].toString()}:${two(t[1])}:${two(t[2])}.$mils"
        return s.substring(0, (s.length - 4).coerceAtLeast(0))
    }

    /** The play-time rank: one more than the number of hub games (ids 1..50) with a larger gameTimeSum. */
    fun rank(save: Map<String, String>, gameId: Int): Int {
        val own = real(save, "gameTimeSum$gameId", 0.0)
        return 1 + (1..NUM_LIBRARY_GAMES).count { real(save, "gameTimeSum$it", 0.0) > own }
    }

    /** The RANKING value in the game's words; the suffix follows the game's own list (21ST, 2ND, 23RD, and 11TH to 13TH). */
    fun rankText(rank: Int, hub: Map<String, String>): String {
        val k = when (rank) {
            1 -> return hub["info_time_rank_1st"].orEmpty()
            21, 31, 41 -> "info_time_rank_st"
            2, 22, 32, 42 -> "info_time_rank_nd"
            3, 23, 33, 43 -> "info_time_rank_rd"
            else -> "info_time_rank_th"
        }
        return fill(hub[k].orEmpty(), rank.toString())
    }

    /** scrGetGoal: the game's goal text with the save's value filled in; "" until the game itself has written the goal's value. */
    fun goal(src: WinsSource, saveName: String, textKey: String): String {
        val value = string(src.save, "value$saveName${src.gameId}")
        return if (value != "") fill(src.gameText[textKey].orEmpty(), value) else string(src.save, "desc$saveName${src.gameId}")
    }

    /** scrGetDetails: (label, value) pairs; a label shows only with a value. Falls back to the save's own trackVar pairs when there are none. */
    fun details(src: WinsSource): List<Pair<String, String>> {
        val own = (1..NUM_GAME_DETAILS).mapNotNull { i ->
            val value = string(src.save, "detailValue$i${src.gameId}")
            val label = src.gameText["detail_$i"].orEmpty()
            if (value == "" || label == "") null else label to value
        }
        if (own.isNotEmpty()) return own
        return (1..NUM_GAME_DETAILS).mapNotNull { i ->
            val label = string(src.save, "trackVarName$i${src.gameId}")
            if (label == "") null else label to string(src.save, "trackVarValue$i${src.gameId}")
        }
    }

    fun build(src: WinsSource, wrapWins: Int = WinsLayout.WINS_CHARS, wrapWide: Int = WinsLayout.WIDE_CHARS): WinsContent {
        val id = src.gameId; val hub = src.hubText; val save = src.save
        fun h(k: String) = hub[k].orEmpty().uppercase()
        val win = real(save, "gameWin$id", 0.0).toInt()

        // WINS (oLibrary PAGE_AWARDS): the best time once there is one, else the goal; the cherry lines only after gold.
        val awards = ArrayList<WinsLine>()
        fun award(kind: WinsLine.Kind, frame: Int, time: Double, goal: String, timeKey: String, goalKey: String) {
            if (time != -1.0) { awards += WinsLine(h(timeKey), kind, star = frame); awards += WinsLine(bestTime(time), kind, star = frame) }
            else if (goal != "") { awards += WinsLine(h(goalKey), kind, star = frame); TextFit.wrap(goal.uppercase(), wrapWins).forEach { awards += WinsLine(it, kind, star = frame) } }
        }
        award(WinsLine.Kind.GOLD, GOLD_WIN, real(save, "goldTime$id", -1.0), goal(src, "GoldGoal", "gold_goal"), "info_awd_gold_time", "info_awd_gold_goal")
        if (win >= GOLD_WIN) award(WinsLine.Kind.CHERRY, CHERRY_WIN, real(save, "cherryTime$id", -1.0), goal(src, "CherryGoal", "cherry_goal"), "info_awd_cherry_time", "info_awd_cherry_goal")

        // GARDEN: the goal, and the gift's name only once it has been given (gardenTime is set).
        val garden = ArrayList<WinsLine>()
        val gardenGoal = goal(src, "GardenGoal", "garden_goal")
        if (gardenGoal != "") { garden += WinsLine(h("info_garden_goal"), WinsLine.Kind.PLAIN, at = GARDEN_WIN); TextFit.wrap(gardenGoal.uppercase(), wrapWide).forEach { garden += WinsLine(it, WinsLine.Kind.PLAIN) } }
        if (real(save, "gardenTime$id", -1.0) != -1.0) garden += WinsLine(fill(h("info_garden_gift"), (src.giftName ?: GIFT_FALLBACK).uppercase()), WinsLine.Kind.PLAIN, at = GENERIC_WIN)

        // TIME SPENT: only after the first play.
        val plays = real(save, "gameRunCount$id", 0.0)
        val time = if (plays > 0) listOf(
            h("info_time_plays") to plays.toLong().toString(),
            h("info_time_total_playtime") to playTime(real(save, "gameTimeSum$id", 0.0)),
            h("info_time_ranking") to rankText(rank(save, id), hub).uppercase(),
        ) else null

        val stats = details(src).map { (label, value) -> "${label.uppercase()}:" to value.uppercase() }
        return WinsContent(win, awards, garden, time, stats,
            listOf(h("info_head_awards"), h("info_head_garden"), h("info_head_time_spent"), h("info_head_statistics")),
            listOf(h("info_awd_empty"), h("info_garden_empty"), h("info_time_empty"), h("info_stat_empty")), h("info_head_controls"))
    }
}

/** One thing the page draws, in canvas pixels. The screen code only executes these, so the layout is testable and can be rendered anywhere. */
sealed class WinsOp {
    /** A page heading: info icon [icon] (sInfoIcons frame) and its label in yellow. */
    data class Heading(val x: Int, val y: Int, val icon: Int, val label: String) : WinsOp()
    /** Text in the game's 8 px font; [color] null is the font's own white. '*' and '@' become sWinIcons frames [star] and [at] when those are not 0. */
    data class Text(val x: Int, val y: Int, val text: String, val color: Int?, val star: Int = 0, val at: Int = 0) : WinsOp()
}

/**
 * Where everything goes on the 320x240 companion canvas, from the approved mock (work/rich/ufo50, spikes/rich-mocks/ufo50_rich.py): WINS
 * beside the cartridge, then GARDEN, TIME SPENT and STATISTICS down the panel at the mock's places. A section that needs more lines than
 * the mock drew pushes the ones below it down. The mock's page holds one STATISTICS record; see [ops] for what happens with more.
 */
object WinsLayout {
    const val WINS_X = 56; const val LEFT = 14; const val RIGHT = 306
    const val WINS_CHARS = (RIGHT - WINS_X) / 8 - 1      // 30, as the DESCRIPTION lines beside the cartridge
    const val WIDE_CHARS = (RIGHT - LEFT) / 8            // 36
    const val WINS_Y = 36; const val GARDEN_Y = 96; const val TIME_Y = 136; const val STATS_Y = 184
    const val HEAD_H = 14; const val LINE_H = 10; const val GROUP_GAP = 2
    /** Text ends above this row (a line's 8 px must fit): the panel's bottom border and its air start here, as on INFO and CONTROLS. */
    const val BOTTOM = 212
    /** The cartridge beside WINS ends on this row. */
    const val CART_FOOT = 68
    // sInfoIcons frames of the hub's pages
    const val ICON_TIME = 2; const val ICON_STATS = 3; const val ICON_WINS = 4; const val ICON_GARDEN = 5
    const val CHERRY = 0xFFFF6080.toInt()

    private fun color(kind: WinsLine.Kind): Int? = when (kind) {
        WinsLine.Kind.GOLD -> UfoColors.YELLOW; WinsLine.Kind.CHERRY -> CHERRY; WinsLine.Kind.EMPTY -> UfoColors.DIM; WinsLine.Kind.PLAIN -> null
    }

    /** STATISTICS rows: label and value on one line when they fit, else the value right-aligned on the next line as the game prints it. */
    fun statLines(stats: List<Pair<String, String>>): List<Pair<String, String?>> = stats.flatMap { (label, value) ->
        if (label.length + 1 + value.length <= WIDE_CHARS) listOf(label to value) else listOf(label to null, "" to value)
    }

    /**
     * The page's draw list. Three tries, the first that shows every STATISTICS record wins, else the last: the mock's places; the same
     * with the empty rows between sections closed up; and that with GARDEN's "TO GIVE A GIFT..." lead-in left out once the gift is given
     * (the "GAVE" line says it). Records that still do not fit are left off (the game pages them).
     */
    fun ops(c: WinsContent): List<WinsOp> {
        val given = c.garden.size > 2 && c.garden.last().at == WinsPage.GENERIC_WIN
        val tries = listOf(Triple(true, c.garden, 0), Triple(false, c.garden, 1)) + if (given) listOf(Triple(false, c.garden.drop(1), 2)) else emptyList()
        var best: Pair<List<WinsOp>, Int>? = null
        for ((anchored, garden, _) in tries) {
            val r = place(c, anchored, garden)
            best = r
            if (r.second == 0) break
        }
        return best!!.first
    }

    /** One try: the draw list, and how many STATISTICS lines did not fit. [anchored] keeps each section at the mock's row or lower. */
    private fun place(c: WinsContent, anchored: Boolean, garden: List<WinsLine>): Pair<List<WinsOp>, Int> {
        val out = ArrayList<WinsOp>()
        fun at(mockY: Int, flowY: Int) = if (anchored) maxOf(mockY, flowY) else flowY
        fun section(x: Int, y: Int, icon: Int, heading: String, lines: List<WinsLine>, empty: String): Int {
            out += WinsOp.Heading(x, y, icon, heading)
            val shown = lines.ifEmpty { listOf(WinsLine(empty, WinsLine.Kind.EMPTY)) }
            var gap = 0 // the mock sets the cherry lines 2 px below the gold ones
            shown.forEachIndexed { i, l ->
                if (i > 0 && l.kind == WinsLine.Kind.CHERRY && shown[i - 1].kind == WinsLine.Kind.GOLD) gap += GROUP_GAP
                out += WinsOp.Text(x, y + HEAD_H + i * LINE_H + gap, l.text, color(l.kind), l.star, l.at)
            }
            return y + HEAD_H + shown.size * LINE_H + gap
        }
        fun rows(y: Int, rows: List<Pair<String, String?>>) = rows.forEachIndexed { i, (label, value) ->
            val yy = y + i * LINE_H
            if (label.isNotEmpty()) out += WinsOp.Text(LEFT, yy, label, null)
            if (value != null) out += WinsOp.Text(RIGHT - 8 * value.length, yy, value, null)
        }

        // WINS sits beside the cartridge (34 px tall from row 34), so GARDEN never starts above the cartridge's foot.
        val winsEnd = section(WINS_X, WINS_Y, ICON_WINS, c.headings[0], c.awards, c.emptyLines[0])
        val gardenY = at(GARDEN_Y, maxOf(winsEnd + 4, CART_FOOT + 4))
        val gardenEnd = section(LEFT, gardenY, ICON_GARDEN, c.headings[1], garden, c.emptyLines[1])
        val timeY = at(TIME_Y, gardenEnd + 6)
        out += WinsOp.Heading(LEFT, timeY, ICON_TIME, c.headings[2])
        val timeEnd = if (c.time != null) { rows(timeY + HEAD_H, c.time); timeY + HEAD_H + c.time.size * LINE_H }
            else { out += WinsOp.Text(LEFT, timeY + HEAD_H, c.emptyLines[2], UfoColors.DIM); timeY + HEAD_H + LINE_H }
        val statsY = at(STATS_Y, timeEnd + 4)
        val wanted = if (c.stats.isEmpty()) listOf(c.emptyLines[3] to null) else statLines(c.stats)
        if (statsY + HEAD_H + 8 > BOTTOM) return out to wanted.size // no room for the heading and a line: the page ends with TIME SPENT
        out += WinsOp.Heading(LEFT, statsY, ICON_STATS, c.headings[3])
        val room = (BOTTOM - 8 - (statsY + HEAD_H)) / LINE_H + 1
        if (c.stats.isEmpty()) { out += WinsOp.Text(LEFT, statsY + HEAD_H, c.emptyLines[3], UfoColors.DIM); return out to 0 }
        // Whole records only: a label is never left without its value.
        var lines = wanted.take(room)
        if (lines.isNotEmpty() && lines.last().second == null) lines = lines.dropLast(1)
        rows(statsY + HEAD_H, lines)
        return out to wanted.size - lines.size
    }
}
