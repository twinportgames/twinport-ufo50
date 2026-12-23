package io.github.twinportgames.ufo50

import io.github.twinportgames.core.PixelFont
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** The LICENSES page text: only drawable characters, lines within the width, scrolling clamped, and the shipped asset is in place. */
class LicenseTextTest {
    private val asset = File("src/main/assets/licenses.txt")

    @Test fun unsupportedCharactersBecomeCloseMatchesOrSpaces() {
        assertEquals("'A' B, C D", LicenseText.printable("\"A\" B; C\tD"))
        assertEquals("A  B", LicenseText.printable("A\u00e9\u00e9B"))
    }

    @Test fun wrappedLinesFitTheWidth() {
        val lines = LicenseText.wrap(asset.readText(), 346)
        assertTrue(lines.size > 100)
        for (l in lines) assertTrue("too wide: $l", PixelFont.measure(l, 1) <= 346)
    }

    @Test fun wrappedTextHasNoUndrawableCharacter() {
        for (l in LicenseText.wrap(asset.readText(), 346)) for (c in l) assertTrue("box for '$c'", c == ' ' || PixelFont.glyph(c).any { it.contains('#') } && PixelFont.glyph(c) !== PixelFont.glyph('\u0001'))
    }

    @Test fun hardWrappedSourceLinesAreJoinedAndRulesShortened() {
        val t = "=====\nHEAD\n=====\n" + "word ".repeat(13).trim() + "\ncontinues here\n\nshort line\nnext short line\n"
        val lines = LicenseText.wrap(t, 346)
        assertTrue(lines.none { it.startsWith("=====") && it.length > 60 })
        assertTrue("a continuation must not stand alone: $lines", lines.none { it == "continues here" })
        assertTrue(lines.contains("short line") && lines.contains("next short line"))
    }

    @Test fun aWordWiderThanTheLineIsCut() {
        for (l in LicenseText.wrap("x".repeat(200), 346)) assertTrue(PixelFont.measure(l, 1) <= 346)
    }

    @Test fun scrollStaysInsideTheText() {
        assertEquals(0, LicenseText.scrolled(0, -3, 100))
        assertEquals(3, LicenseText.scrolled(0, 3, 100))
        assertEquals(84, LicenseText.scrolled(83, 3, 100)) // 100 lines, 16 rows: the last page starts at 84
        assertEquals(0, LicenseText.scrolled(0, 3, 10)) // shorter than one page
    }

    @Test fun theShippedTextNamesEveryComponent() {
        val t = asset.readText()
        for (k in listOf("Butterscotch", "miniz", "Box2D", "miniaudio", "stb_image", "Wuffs", "bzip2", "MD5", "SHA-1", "base64", "Kotlin", "AndroidX", "annotations 13.0", "Apache License")) assertTrue("missing $k", t.contains(k))
    }
}
