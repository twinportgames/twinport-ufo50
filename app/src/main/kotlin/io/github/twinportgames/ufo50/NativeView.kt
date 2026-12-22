package io.github.twinportgames.ufo50

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import io.github.twinportgames.core.PixelFont

/** UFO 50's look as the mockups use it (ADR 0012 native style): our own pixels use these before the game's art exists. */
object UfoColors {
    const val K = 0xFF000000.toInt(); const val WHITE = 0xFFFFFFFF.toInt(); const val YELLOW = 0xFFFFEC50.toInt()
    const val PURPLE = 0xFF5828A0.toInt(); const val NAVY = 0xFF281860.toInt(); const val PINK = 0xFFFF60B0.toInt(); const val LAVENDER = 0xFFB0A0FF.toInt()
    const val DIM = 0xFF9696AA.toInt(); const val ORANGE = 0xFFFF7000.toInt(); const val DORANGE = 0xFFC84800.toInt()
}

/** The geometry of one native canvas shown at a whole-number scale: no smoothing, black bars around it. Pure, so it can be tested. */
object NativeFit {
    const val MAIN_W = 384; const val MAIN_H = 216   // the main screen picture (5x on the Duo's 1920x1080)
    const val COMP_W = 320; const val COMP_H = 240   // the companion picture (4x on the Duo's 1280x960)
    const val LAUNCH_W = 160; const val LAUNCH_H = 120 // the launcher companion: 8x on the Duo's 1280x960, so the cartridge is drawn large

    fun scale(w: Int, h: Int, cw: Int, ch: Int): Int = minOf(w / cw, h / ch).coerceAtLeast(1)

    /** Where the canvas sits in the view: left and top offsets (can be negative when the view is smaller than the canvas). */
    fun origin(w: Int, h: Int, cw: Int, ch: Int, s: Int): Pair<Int, Int> = (w - cw * s) / 2 to (h - ch * s) / 2

    /** A touch in view pixels to canvas pixels (floor, so the pixel under the finger). */
    fun toCanvas(x: Float, y: Float, w: Int, h: Int, cw: Int, ch: Int): Pair<Int, Int> {
        val s = scale(w, h, cw, ch); val (ox, oy) = origin(w, h, cw, ch, s)
        return Math.floorDiv((x - ox).toInt(), s) to Math.floorDiv((y - oy).toInt(), s)
    }
}

/** A touch target on the native canvas, inclusive edges, with the id the screen gave it. */
class Hit(val x0: Int, val y0: Int, val x1: Int, val y1: Int, val id: Int) {
    fun contains(x: Int, y: Int) = x in x0..x1 && y in y0..y1
}

/** Draws into the native bitmap: flat rectangles, bitmaps, the game's sprite fonts and Twinport's own 5x7 font. Edges are inclusive like the mockup tool. */
class Pen(private val canvas: Canvas, private val hits: MutableList<Hit>) {
    private val fill = Paint().apply { isAntiAlias = false; style = Paint.Style.FILL }
    private val bmp = Paint().apply { isAntiAlias = false; isFilterBitmap = false }

    fun rect(x0: Int, y0: Int, x1: Int, y1: Int, color: Int) { fill.color = color; canvas.drawRect(x0.toFloat(), y0.toFloat(), (x1 + 1).toFloat(), (y1 + 1).toFloat(), fill) }
    fun clear(color: Int = UfoColors.K) = canvas.drawColor(color)
    fun bitmap(b: Bitmap, x: Int, y: Int) { canvas.drawBitmap(b, x.toFloat(), y.toFloat(), bmp) }
    fun clip(x0: Int, y0: Int, x1: Int, y1: Int, block: () -> Unit) { canvas.save(); canvas.clipRect(x0, y0, x1 + 1, y1 + 1); block(); canvas.restore() }

    /** Twinport's own font, one canvas pixel per font pixel. [bold] doubles the columns. Returns the x after the text. */
    fun own(x: Int, y: Int, s: String, color: Int, bold: Boolean = false): Int {
        fill.color = color; var cx = x
        for (ch in s) {
            val rows = PixelFont.glyph(ch)
            for (r in 0 until PixelFont.H) for (c in 0 until PixelFont.W) if (rows[r][c] == '#') {
                canvas.drawRect((cx + c).toFloat(), (y + r).toFloat(), (cx + c + 1).toFloat(), (y + r + 1).toFloat(), fill)
                if (bold) canvas.drawRect((cx + c + 1).toFloat(), (y + r).toFloat(), (cx + c + 2).toFloat(), (y + r + 1).toFloat(), fill)
            }
            cx += ownAdvance(bold)
        }
        return cx
    }
    /** Our own font with a one-pixel drop shadow, as the pre-import mockup draws it. */
    fun ownShadow(x: Int, y: Int, s: String, color: Int, bold: Boolean = false) { own(x + 1, y + 1, s, UfoColors.K, bold); own(x, y, s, color, bold) }
    fun ownCenter(cx: Int, y: Int, s: String, color: Int, bold: Boolean = false) = own(cx - ownWidth(s, bold) / 2, y, s, color, bold)

    fun hit(x0: Int, y0: Int, x1: Int, y1: Int, id: Int) { hits += Hit(x0, y0, x1, y1, id) }

    companion object {
        fun ownAdvance(bold: Boolean) = PixelFont.ADVANCE + if (bold) 1 else 0
        fun ownWidth(s: String, bold: Boolean = false) = if (s.isEmpty()) 0 else s.length * ownAdvance(bold) - 1
    }
}

/**
 * A view that draws one native-resolution canvas ([canvasW] x [canvasH]) at the largest whole-number scale that fits, with
 * nearest-neighbour pixels. Subclasses paint in canvas pixels and register touch targets with [Pen.hit]. [onCanvasTouch] sees
 * every touch in canvas pixels first (gestures such as the shelf's); returning true consumes it. Touches arrive already turned by
 * the parent if any, so hit testing is in the view's own upright space.
 */
abstract class NativeView(context: Context, protected var canvasW: Int, protected var canvasH: Int) : View(context) {
    private var bitmap: Bitmap? = null
    private val hits = ArrayList<Hit>()
    private val dst = Rect()
    private val blit = Paint().apply { isAntiAlias = false; isFilterBitmap = false }
    private var pressed: Hit? = null

    init {
        // Never take key focus: a focused clickable view eats the pad's A as a confirm key once a key press leaves touch mode, so A
        // stopped reaching the activity's menu after the first press (found on the Duo, 2026-12-22). Keys belong to the activity.
        isFocusable = false; isFocusableInTouchMode = false
    }

    protected abstract fun paint(p: Pen, w: Int, h: Int)
    protected open fun onHit(id: Int) {}
    protected open fun onCanvasTouch(action: Int, x: Int, y: Int, tMs: Long): Boolean = false

    /** Called before every draw: a subclass may switch the canvas size (one whole-number scale per screen, but each screen picks its own). */
    protected open fun onPrepare() {}

    override fun onDraw(c: Canvas) {
        onPrepare()
        var b = bitmap
        if (b == null || b.width != canvasW || b.height != canvasH) { b = Bitmap.createBitmap(canvasW, canvasH, Bitmap.Config.ARGB_8888); bitmap = b }
        hits.clear()
        val pen = Pen(Canvas(b), hits)
        pen.clear()
        paint(pen, canvasW, canvasH)
        val s = NativeFit.scale(width, height, canvasW, canvasH); val (ox, oy) = NativeFit.origin(width, height, canvasW, canvasH, s)
        c.drawColor(Color.BLACK)
        dst.set(ox, oy, ox + canvasW * s, oy + canvasH * s)
        c.drawBitmap(b, null, dst, blit)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        onPrepare()
        val (x, y) = NativeFit.toCanvas(e.x, e.y, width, height, canvasW, canvasH)
        if (onCanvasTouch(e.actionMasked, x, y, e.eventTime)) return true
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { pressed = hits.lastOrNull { it.contains(x, y) }; return pressed != null }
            MotionEvent.ACTION_UP -> {
                val p = pressed; pressed = null
                if (p != null && p.contains(x, y)) { onHit(p.id); performClick() }
                return p != null
            }
            MotionEvent.ACTION_CANCEL -> pressed = null
        }
        return pressed != null
    }

    override fun performClick(): Boolean { super.performClick(); return true }
}
