package io.github.twinportgames.ufo50

/**
 * The launcher's left column (version and file status, under the logo) and the menu's hand pointer share the main screen: the hand sits at
 * [HAND_X] on the selected row, so the left column's text has to end before it, whichever row is selected. Pure, so a test can check
 * every row against the text without a device.
 */
object LauncherLayout {
    const val TEXT_X = 16
    const val ADVANCE = 8          // the game font's advance (UfoFont.advance)
    const val TEXT_H = 8
    const val HAND_X = 142         // the hand bitmap: 32 x 24, at the selected row
    const val HAND_W = 32
    const val HAND_H = 24
    const val ROW_Y0 = 10          // menu rows: bar of 24 px every 28 px (UfoScreens.launcher)
    const val ROW_PITCH = 28
    const val TEXT_Y0 = 158        // first line of the left column, under the logo
    const val TEXT_PITCH = 11
    const val SCREEN_H = 216
    /** Characters per left-column line: the text ends at least 2 px before the hand. */
    const val MAX_CHARS = (HAND_X - 2 - TEXT_X) / ADVANCE

    /** A line of the left column: its text and where it is drawn. */
    class Line(val text: String, val x: Int, val y: Int) {
        val right get() = x + text.length * ADVANCE
        val bottom get() = y + TEXT_H
    }

    /** The version, then the file status, each wrapped to [MAX_CHARS], stacked from [TEXT_Y0]. */
    fun leftColumn(version: String, fileLines: List<String>): List<Line> =
        (TextFit.wrap(version, MAX_CHARS) + fileLines.flatMap { TextFit.wrap(it, MAX_CHARS) })
            .mapIndexed { i, t -> Line(t, TEXT_X, TEXT_Y0 + TEXT_PITCH * i) }

    /** Row [i]'s top y, and the hand's rectangle (x0, y0, x1, y1) when that row is selected. */
    fun rowY(i: Int) = ROW_Y0 + i * ROW_PITCH
    fun handRect(i: Int) = intArrayOf(HAND_X, rowY(i), HAND_X + HAND_W, rowY(i) + HAND_H)

    fun overlaps(l: Line, r: IntArray) = l.x < r[2] && l.right > r[0] && l.y < r[3] && l.bottom > r[1]
}
