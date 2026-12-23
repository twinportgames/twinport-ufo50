package io.github.twinportgames.ufo50

import io.github.twinportgames.core.PixelFont

/**
 * The third-party licence text (assets/licenses.txt) made ready for the LICENSES page: characters the own font cannot draw are swapped
 * for a close one or a space, and the text is wrapped to a width in canvas pixels. Pure, so it can be tested without a device.
 */
object LicenseText {
    /** Rows of text the page shows at once, and the lines one D-pad press moves. */
    const val ROWS = 16
    const val STEP = 3

    fun printable(s: String, has: (Char) -> Boolean = ::drawable): String = buildString {
        for (c in s) append(
            when {
                c == '"' || c == '`' -> '\''
                c == ';' -> ','
                c == '\t' -> ' '
                c.code < 127 && has(c) -> c
                else -> ' '
            }
        )
    }

    /** Wraps [text] to [maxWidth] pixels of the own font; a word wider than the line stands alone, and a blank line stays blank. */
    fun wrap(text: String, maxWidth: Int, has: (Char) -> Boolean = ::drawable): List<String> {
        val out = ArrayList<String>()
        for (para in text.split('\n')) {
            var line = ""
            for (word in printable(para, has).split(' ').filter { it.isNotEmpty() }) {
                val t = if (line.isEmpty()) word else "$line $word"
                if (line.isNotEmpty() && PixelFont.measure(t, 1) > maxWidth) { out += line; line = word } else line = t
            }
            out += line
        }
        return out
    }

    fun maxScroll(lines: Int, rows: Int = ROWS) = maxOf(0, lines - rows)
    fun scrolled(scroll: Int, delta: Int, lines: Int, rows: Int = ROWS) = (scroll + delta).coerceIn(0, maxScroll(lines, rows))

    private fun drawable(c: Char) = PixelFont.glyph(c) !== PixelFont.glyph('\u0001')
}
