package io.github.twinportgames.ufo50

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import io.github.twinportgames.ufo50.engine.SpriteReader

/** One decoded sprite frame: ARGB pixels, row by row. Game pixels live only in memory, read from the user's own data.win at run time (ADR 0004, docs/reference/redistribution.md). */
class Frame(val w: Int, val h: Int, val px: IntArray) {
    fun bitmap(): Bitmap = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)

    /** A copy where every bright pixel (the letter, not its shadow) takes [color]: how the mockups recolour the game's font. */
    fun recolored(color: Int): Frame = Frame(w, h, IntArray(px.size) { i ->
        val p = px[i]
        if (p ushr 24 != 0 && ((p shr 16) and 0xFF) + ((p shr 8) and 0xFF) + (p and 0xFF) > 600) color else p
    })
}

/** Converts the host query's bytes (8 header bytes: width, height as little-endian int32; then RGBA) to ARGB ints, or null if malformed. */
object FrameDecoder {
    fun decode(bytes: ByteArray): Frame? {
        if (bytes.size < 8) return null
        fun i32(o: Int) = (bytes[o].toInt() and 0xFF) or ((bytes[o + 1].toInt() and 0xFF) shl 8) or ((bytes[o + 2].toInt() and 0xFF) shl 16) or ((bytes[o + 3].toInt() and 0xFF) shl 24)
        val w = i32(0); val h = i32(4)
        if (w <= 0 || h <= 0 || w > 1024 || h > 1024 || bytes.size != 8 + w * h * 4) return null
        val px = IntArray(w * h) { i ->
            val o = 8 + i * 4
            ((bytes[o + 3].toInt() and 0xFF) shl 24) or ((bytes[o].toInt() and 0xFF) shl 16) or ((bytes[o + 1].toInt() and 0xFF) shl 8) or (bytes[o + 2].toInt() and 0xFF)
        }
        return Frame(w, h, px)
    }
}

/** The game's bitmap font: one fixed-size cell per character from space (index 0), advance 8 like the mockups. Glyph bitmaps are made on first use, per colour. */
class UfoFont(private val cells: List<Frame?>, val cellH: Int) {
    private val cache = HashMap<Long, Bitmap>()
    val advance = 8
    companion object {
        /** One key per (glyph index, colour or none). The "no colour" flag is bit 32, so the index starts at bit 33 (a shared bit made glyphs 2k and 2k+1 collide: M drew as L, S as R). */
        fun cacheKey(index: Int, color: Int?): Long = index.toLong() shl 33 or (color?.toLong()?.and(0xFFFFFFFFL) ?: 0x1_0000_0000L)
    }
    fun width(text: String) = text.length * advance
    fun glyph(c: Char, color: Int?): Bitmap? {
        val i = c.code - 32
        if (i <= 0 || i >= 95) return null
        val f = cells.getOrNull(i) ?: return null
        return cache.getOrPut(cacheKey(i, color)) { (if (color != null) f.recolored(color) else f).bitmap() }
    }
}

/**
 * Everything the native-style screens draw from the game's own sprites. Sprite numbers belong to the pinned build (ADR 0005; they are the
 * SPRT order of its data.win); every decoded frame is checked against the size it should have, so a different build gives null and the
 * screens fall back to Twinport's own pixels.
 */
class UfoArt(
    val logo: Bitmap, val libraryBg: Bitmap, val pauseBg: Bitmap, val hand: Bitmap, val arrow: Bitmap,
    val tall: UfoFont, val normal: UfoFont, val plain: UfoFont,
    private val infoBar: Frame, private val corner: Frame, private val edge: Frame,
    val bodies: List<Bitmap>, private val graphics: List<Frame>, val webs: List<Bitmap>,
    val infoIcons: List<Bitmap>, private val joySets: Map<PadGlyphs.IconSet, List<Bitmap>>,
    /** sWinIcons, 8x8, drawn inside a text cell: 1 trophy (gold), 2 cherry, 3 garden gift, 4 the check mark of a given gift. */
    val winIcons: List<Bitmap>,
) {
    /** Frame [frame] of the pad icon set [set]; a set the data.win does not hold falls back to the Generic one, which always loads. */
    fun joyIcon(set: PadGlyphs.IconSet, frame: Int): Bitmap? = (joySets[set] ?: joySets[PadGlyphs.IconSet.GENERIC])?.getOrNull(frame)
    fun hasJoySet(set: PadGlyphs.IconSet) = joySets.containsKey(set)

    private val panels = HashMap<Long, Bitmap>()
    private val barSegs = HashMap<Long, Bitmap>()
    private val labelBitmaps = HashMap<Int, Bitmap>()
    private val carts = HashMap<Int, Bitmap>()

    /** The game's menu border around a black box of [w] x [h] canvas pixels: frame 0 is the corner, frame 1 the straight edge (3 px thick). */
    fun panel(w: Int, h: Int): Bitmap = panels.getOrPut(w.toLong() shl 20 or h.toLong()) {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(out); c.drawColor(UfoColors.K)
        val p = Paint().apply { isFilterBitmap = false; isAntiAlias = false }
        val e = edge.bitmap(); val k = corner.bitmap()
        fun put(b: Bitmap, m: Matrix) { c.drawBitmap(b, m, p) }
        fun m(sx: Float, sy: Float, tx: Float, ty: Float) = Matrix().apply { setScale(sx, sy); postTranslate(tx, ty) }
        for (x in 16 until w - 16) { put(e, m(1f, 1f, x.toFloat(), 0f)); put(e, m(1f, -1f, x.toFloat(), h.toFloat())) }
        // The edge turned a quarter: transpose = rotate 90 and mirror; done as a matrix on the 16x16 tile.
        val tr = Matrix().apply { setValues(floatArrayOf(0f, 1f, 0f, 1f, 0f, 0f, 0f, 0f, 1f)) }
        for (y in 16 until h - 16) {
            put(e, Matrix(tr).apply { postTranslate(0f, y.toFloat()) })
            put(e, Matrix(tr).apply { postScale(-1f, 1f); postTranslate(w.toFloat(), y.toFloat()) })
        }
        put(k, m(1f, 1f, 0f, 0f)); put(k, m(-1f, 1f, w.toFloat(), 0f)); put(k, m(1f, -1f, 0f, h.toFloat())); put(k, m(-1f, -1f, w.toFloat(), h.toFloat()))
        out
    }

    /** One segment of the library's info bar, stretched sideways to [w]: the game's own bar ends and middle. */
    fun infoSegment(w: Int): Bitmap = barSegs.getOrPut(w.toLong()) {
        val out = Bitmap.createBitmap(w, 17, Bitmap.Config.ARGB_8888)
        for (y in 0 until 17) for (x in 0 until w) {
            val sx = when { x < 8 -> x; x >= w - 8 -> 184 + (x - (w - 8)); else -> 96 }
            out.setPixel(x, y, infoBar.px[y * infoBar.w + sx])
        }
        out
    }

    /** The label bitmap of game [n] (0-based): frame 2n is the lit label, 2n+1 the dark one the hub shows before the game is played. */
    fun label(n: Int, lit: Boolean): Bitmap = labelBitmaps.getOrPut(n * 2 + if (lit) 0 else 1) { graphics[n * 2 + if (lit) 0 else 1].bitmap() }

    /**
     * A cartridge: the purple body with label [n] (30x34), with cobweb frame [web] (sIconCobwebFull, 0..5, see [Cobweb]) or none when [web] < 0.
     * [win] picks the body as the hub does (oIcon draws sIconEmpty by winStatus): 0 plain, 1 gold, 2 cherry.
     */
    fun cartridge(n: Int, lit: Boolean, web: Int, win: Int = 0): Bitmap = carts.getOrPut(win.coerceIn(0, 2) * 4096 + n * 16 + (if (lit) 8 else 0) + (web + 1)) {
        val out = bodies[1 + win.coerceIn(0, 2)].copy(Bitmap.Config.ARGB_8888, true); val c = Canvas(out)
        c.drawBitmap(label(n, lit), 3f, 3f, null)
        if (web >= 0) c.drawBitmap(webs[web % webs.size], 0f, 0f, null)
        out
    }

    companion object {
        // Sprite numbers (SPRT order) in the pinned build, from work/nm1/names_ufo50.txt.
        const val UFO50 = 6303; const val LIBRARY_BG = 6105; const val PAUSE_BG = 6127; const val MENU_HAND = 6112; const val MENU_ARROW = 6107
        const val FONT_TALL = 6061; const val FONT_DEFAULT = 6048; const val FONT_PLAIN = 6050; const val INFO_BAR = 6086
        const val BORDER = 6110; const val ICON_EMPTY = 6082; const val ICON_GRAPHICS = 6083; const val COBWEB_FULL = 6080
        const val INFO_ICONS = 6088; const val WIN_ICONS = 6319
        const val GAMES = 50

        private fun frame(read: SpriteReader, sprite: Int, index: Int, w: Int, h: Int): Frame? {
            val f = FrameDecoder.decode(read.frame(sprite, index) ?: return null) ?: return null
            return if (f.w == w && f.h == h) f else null
        }

        private fun font(read: SpriteReader, sprite: Int, cellH: Int): UfoFont? {
            // Only the 95 printable cells matter; every one that exists must be the right size.
            val cells = ArrayList<Frame?>(95)
            for (i in 0 until 95) {
                val bytes = read.frame(sprite, i)
                val f = bytes?.let { FrameDecoder.decode(it) }
                if (f != null && (f.w != 8 || f.h != cellH)) return null
                cells += f
            }
            return if (cells[33] == null) null else UfoFont(cells, cellH) // 'A' must exist
        }

        /** The pad icon sets (16x8 frames). Generic is required; a set with a missing frame is left out and Generic stands in for it. */
        private fun joySets(bmp: (Int, Int, Int, Int) -> Bitmap?): Map<PadGlyphs.IconSet, List<Bitmap>>? {
            val out = HashMap<PadGlyphs.IconSet, List<Bitmap>>()
            for (set in PadGlyphs.IconSet.values()) {
                val frames = (0 until set.frames).map { bmp(set.sprite, it, 16, 8) }
                if (frames.all { it != null }) out[set] = frames.filterNotNull()
            }
            return if (out.containsKey(PadGlyphs.IconSet.GENERIC)) out else null
        }

        /** Decodes everything, or null when the data.win does not hold the expected sprites. Blocking; run it off the UI thread. */
        fun load(read: SpriteReader): UfoArt? {
            fun bmp(sprite: Int, index: Int, w: Int, h: Int) = frame(read, sprite, index, w, h)?.bitmap()
            return UfoArt(
                logo = bmp(UFO50, 0, 128, 128) ?: return null,
                libraryBg = bmp(LIBRARY_BG, 0, 64, 64) ?: return null,
                pauseBg = bmp(PAUSE_BG, 0, 64, 216) ?: return null,
                hand = bmp(MENU_HAND, 0, 32, 24) ?: return null,
                arrow = bmp(MENU_ARROW, 0, 16, 16) ?: return null,
                tall = font(read, FONT_TALL, 16) ?: return null,
                normal = font(read, FONT_DEFAULT, 8) ?: return null,
                plain = font(read, FONT_PLAIN, 8) ?: return null,
                infoBar = frame(read, INFO_BAR, 0, 384, 17) ?: return null,
                corner = frame(read, BORDER, 0, 16, 16) ?: return null,
                edge = frame(read, BORDER, 1, 16, 16) ?: return null,
                bodies = (0 until 5).map { bmp(ICON_EMPTY, it, 30, 34) ?: return null },
                graphics = (0 until GAMES * 2).map { frame(read, ICON_GRAPHICS, it, 24, 24) ?: return null },
                webs = (bmp(COBWEB_FULL, 0, 32, 36) ?: return null).let { first -> listOf(first) + (1 until Cobweb.FRAMES).map { bmp(COBWEB_FULL, it, 32, 36) ?: first } },
                infoIcons = (0 until 14).map { bmp(INFO_ICONS, it, 18, 9) ?: return null },
                joySets = joySets(::bmp) ?: return null,
                winIcons = (0 until 5).map { bmp(WIN_ICONS, it, 8, 8) ?: return null },
            )
        }
    }
}

/** Where art loads from and who wants to know when it is ready. One copy per process, shared by the launcher, its companion and the game. */
object UfoArtStore {
    @Volatile var art: UfoArt? = null
        private set
    /** True once a load for the current data.win has finished, whether or not it worked. */
    @Volatile var settled = false
        private set
    private var path: String? = null
    private var running = false
    private val waiting = ArrayList<() -> Unit>()

    /** Starts (once per data.win) the background load; [onDone] runs on that thread when it is finished. */
    @Synchronized fun ensure(dataWinPath: String, onDone: () -> Unit) {
        if (path == dataWinPath && settled) { onDone(); return }
        waiting += onDone
        if (running) return
        if (path != dataWinPath) { art = null; settled = false; path = dataWinPath }
        running = true
        Thread({
            val loaded = try { SpriteReader.open(dataWinPath)?.use { UfoArt.load(it) } } catch (e: Throwable) { android.util.Log.w("UFO50", "art load failed", e); null }
            val todo: List<() -> Unit>
            synchronized(this) { art = loaded; settled = true; running = false; todo = ArrayList(waiting); waiting.clear() }
            todo.forEach { it() }
        }, "UfoArt").start()
    }

    /** Forget the art (the game data was removed or replaced). */
    @Synchronized fun reset() { art = null; settled = false; path = null }
}
