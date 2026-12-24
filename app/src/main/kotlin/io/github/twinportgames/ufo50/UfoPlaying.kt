package io.github.twinportgames.ufo50

import io.github.twinportgames.ufo50.engine.GameText

/**
 * The PLAYING card: the companion's first page while a game runs (user-approved mock, 2026-12-24; spikes/um1/ufo50_ingame.py, option A
 * in the Twinport core repo). One page, nothing to tap: the cartridge, our session clock, the game's controls, its goals and its
 * records. Goals and records are the hub info panel's own, with the game's gating ([WinsPage]); SESSION, TOTAL: and PLAYS: are our
 * words in the game's font (the game's "TOTAL PLAYTIME:" and "NUMBER OF PLAYS:" are wider than the column under the cartridge).
 * Everything here is pure, so it is tested without a device and can be rendered anywhere.
 */
class PlayingContent(
    val win: Int,                               // gameWin: 0 none, 1 gold, 2 cherry (the cartridge body the hub draws)
    val session: String,                        // our clock, h:mm:ss
    val total: String?,                         // the save's total play time; null until the game has been played before
    val plays: String?,                         // the save's number of plays, the same way
    val controlsHead: String,
    val controls: List<String>,                 // the game's first CONTROLS lines, gaps left out
    val wins: WinsContent?,                     // goals in the card's width; null until the save's words are read
    val stats: List<Pair<String, String>>,      // the game's record labels (as it words them) and values
)

object PlayingCard {
    const val SESSION = "SESSION"; const val TOTAL = "TOTAL:"; const val PLAYS = "PLAYS:"
    /** The heading until the game's own word is read (it is the same word). */
    const val CONTROLS = "CONTROLS"
    /** Over four lines: the first four here, all of them on the hub's CONTROLS tab. */
    const val CONTROL_LINES = 4

    /** The hub info panel's lines for the card: the same as the WINS tab's, wrapped to the card's right column. */
    fun wins(src: WinsSource): WinsContent = WinsPage.build(src, PlayingLayout.CHARS, PlayingLayout.CHARS)

    fun build(text: GameText?, wins: WinsContent?, sessionMs: Long) = PlayingContent(
        win = wins?.win ?: 0,
        session = SessionClock.format(sessionMs),
        total = wins?.time?.getOrNull(1)?.second,
        plays = wins?.time?.getOrNull(0)?.second,
        controlsHead = wins?.controlsHead?.takeIf { it.isNotEmpty() } ?: CONTROLS,
        controls = text?.controls.orEmpty().filter { it.isNotBlank() }.take(CONTROL_LINES),
        wins = wins,
        stats = wins?.stats.orEmpty().map { (label, value) -> label.removeSuffix(":") to value },
    )
}

/** One thing the card draws, in canvas pixels. */
sealed class PlayingOp {
    /** The cartridge at a whole-number [scale] of its 30x34 pixels, with the hub's body for [win]. */
    data class Cart(val x: Int, val y: Int, val scale: Int, val win: Int) : PlayingOp()
    /** A heading: info icon [icon] (sInfoIcons frame) and its label in yellow. */
    data class Heading(val x: Int, val y: Int, val icon: Int, val label: String) : PlayingOp()
    /** Text in the game's 8 px font; [color] null is the font's own white. '*' and '@' become sWinIcons frames [star] and [at] when not 0. */
    data class Text(val x: Int, val y: Int, val text: String, val color: Int?, val star: Int = 0, val at: Int = 0) : PlayingOp()
    /** One row of the game's CONTROLS text, drawn with the pad's icons as the CONTROLS tab draws it ([PlayingLayout.controlPieces]). */
    data class Control(val x: Int, val y: Int, val line: String) : PlayingOp()
}

/**
 * Where everything goes on the 320x240 canvas. The mock's save (two control lines, a two-line goal each) lands on the mock's pixels; a
 * fuller card flows down in the same steps, and closes its sections up ([TIGHT_GAP]) when that is what makes everything fit. What still
 * does not fit above the panel's border is left out from the bottom up, whole goal sections and whole records only: STATISTICS
 * first, since every record is on the WINS tab.
 */
object PlayingLayout {
    const val LEFT = 14; const val X = 118; const val RIGHT = 306
    const val CHARS = (RIGHT - X) / 8                  // 23
    const val TOP = 36
    /** No text below this row: the panel's bottom border is drawn under it. */
    const val BOTTOM = 212
    const val CART_SCALE = 3
    const val SESSION_Y = 146; const val TOTAL_Y = 176; const val PLAYS_Y = 200; const val PLAYS_X = 70
    const val HEAD_H = 14; const val LINE_H = 10; const val CONTROL_H = 12; const val SECTION_GAP = 18; const val TIGHT_GAP = 14; const val GROUP_GAP = 2
    const val ICON_CONTROLS = 1; const val ICON_SESSION = 2; const val ICON_STATS = 3; const val ICON_WINS = 4; const val ICON_GARDEN = 5

    private fun color(kind: WinsLine.Kind): Int? = when (kind) {
        WinsLine.Kind.GOLD -> UfoColors.YELLOW; WinsLine.Kind.CHERRY -> WinsLayout.CHERRY; WinsLine.Kind.EMPTY -> UfoColors.DIM; WinsLine.Kind.PLAIN -> null
    }
    private fun fits(y: Int) = y + 8 <= BOTTOM

    /** The pieces of a CONTROLS line from [x0], cut where the panel ends: an icon that would cross [RIGHT] and everything after it go. */
    fun controlPieces(line: String, x0: Int): List<ControlText.Piece> {
        val out = ArrayList<ControlText.Piece>()
        for (p in ControlText.layout(line, x0)) {
            if (p.icon != null) { if (p.x + 16 > RIGHT) break; out += p; continue }
            val room = (RIGHT - p.x) / ControlText.CHAR_ADVANCE
            if (room >= p.text.length) { out += p; continue }
            if (room > 0) out += p.copy(text = p.text.take(room))
            break
        }
        return out
    }

    /**
     * A CONTROLS line as rows of the card's column: a line wider than the column breaks at its last space that fits (several games'
     * lines run to 36 characters; the column holds 23).
     */
    fun wrapControl(line: String): List<String> {
        val rows = ArrayList<String>(); var rest = line.trim()
        while (ControlText.width(rest) > RIGHT - X) {
            var cut = -1
            for (i in rest.indices) if (rest[i] == ' ' && ControlText.width(rest.substring(0, i).trimEnd()) <= RIGHT - X) cut = i
            if (cut <= 0) break // one long word: it is cut at the panel's edge when drawn
            rows += rest.substring(0, cut).trimEnd(); rest = rest.substring(cut + 1).trimStart()
        }
        rows += rest
        return rows
    }

    /** The rows CONTROLS shows: whole lines only, [PlayingCard.CONTROL_LINES] rows at most (the first line always shows). */
    fun controlRows(lines: List<String>): List<String> {
        val out = ArrayList<String>()
        for (l in lines) {
            val rows = wrapControl(l)
            if (out.isNotEmpty() && out.size + rows.size > PlayingCard.CONTROL_LINES) break
            out += rows.take(PlayingCard.CONTROL_LINES)
        }
        return out
    }

    /** STATISTICS rows: label and value on one line when they fit, else the value right-aligned on the next line as the game prints it. */
    private fun statRows(stats: List<Pair<String, String>>): List<List<Pair<String, String?>>> = stats.map { (label, value) ->
        if (label.length + 1 + value.length <= CHARS) listOf(label.take(CHARS) to value) else listOf(label.take(CHARS) to null, "" to value.take(CHARS))
    }

    fun ops(c: PlayingContent): List<PlayingOp> {
        val roomy = flow(c, SECTION_GAP)
        return if (roomy.second) roomy.first else flow(c, TIGHT_GAP).first
    }

    /** The card with [sectionGap] rows from a section's last line to the next heading; the flag says that nothing was left out. */
    private fun flow(c: PlayingContent, sectionGap: Int): Pair<List<PlayingOp>, Boolean> {
        val out = ArrayList<PlayingOp>()
        out += PlayingOp.Cart(LEFT, TOP, CART_SCALE, c.win)
        out += PlayingOp.Heading(LEFT, SESSION_Y, ICON_SESSION, PlayingCard.SESSION)
        out += PlayingOp.Text(LEFT, SESSION_Y + HEAD_H, c.session, null)
        if (c.total != null) { out += PlayingOp.Text(LEFT, TOTAL_Y, PlayingCard.TOTAL, UfoColors.LAVENDER); out += PlayingOp.Text(LEFT, TOTAL_Y + LINE_H, c.total, null) }
        if (c.plays != null) { out += PlayingOp.Text(LEFT, PLAYS_Y, PlayingCard.PLAYS, UfoColors.LAVENDER); out += PlayingOp.Text(PLAYS_X, PLAYS_Y, c.plays.take((X - PLAYS_X) / 8), null) }

        var y = TOP // the next heading's row
        val controls = controlRows(c.controls)
        if (controls.isNotEmpty()) {
            out += PlayingOp.Heading(X, y, ICON_CONTROLS, c.controlsHead)
            controls.forEachIndexed { i, l -> out += PlayingOp.Control(X, y + HEAD_H + i * CONTROL_H, l) }
            y += HEAD_H + (controls.size - 1) * CONTROL_H + sectionGap
        }
        val w = c.wins ?: return out to true

        /** A goal section, whole or not at all (a lead-in is never left without its goal); false when it does not fit. */
        fun section(icon: Int, heading: String, lines: List<WinsLine>, empty: String): Boolean {
            val shown = lines.ifEmpty { listOf(WinsLine(empty, WinsLine.Kind.EMPTY)) }
            var gap = 0
            val rows = shown.mapIndexed { i, l ->
                if (i > 0 && l.kind == WinsLine.Kind.CHERRY && shown[i - 1].kind == WinsLine.Kind.GOLD) gap += GROUP_GAP
                PlayingOp.Text(X, y + HEAD_H + i * LINE_H + gap, l.text.take(CHARS), color(l.kind), l.star, l.at)
            }
            if (!fits(rows.last().y)) return false
            out += PlayingOp.Heading(X, y, icon, heading); out += rows
            y = rows.last().y + sectionGap
            return true
        }
        if (!section(ICON_WINS, w.headings[0], w.awards, w.emptyLines[0])) return out to false
        if (!section(ICON_GARDEN, w.headings[1], w.garden, w.emptyLines[1])) return out to false

        // STATISTICS: whole records only; without room for one, no heading either. No records: the game's own empty line.
        val rows = statRows(c.stats)
        val first = rows.firstOrNull()?.size ?: 1
        if (!fits(y + HEAD_H + (first - 1) * LINE_H)) return out to false
        out += PlayingOp.Heading(X, y, ICON_STATS, w.headings[3])
        var ry = y + HEAD_H
        if (rows.isEmpty()) { out += PlayingOp.Text(X, ry, w.emptyLines[3].take(CHARS), UfoColors.DIM); return out to true }
        for (record in rows) {
            if (!fits(ry + (record.size - 1) * LINE_H)) return out to false
            for ((label, value) in record) {
                if (label.isNotEmpty()) out += PlayingOp.Text(X, ry, label, null)
                if (value != null) out += PlayingOp.Text(RIGHT - 8 * value.length, ry, value, null)
                ry += LINE_H
            }
        }
        return out to true
    }
}
