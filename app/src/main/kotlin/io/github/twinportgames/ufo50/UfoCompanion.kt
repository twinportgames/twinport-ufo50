package io.github.twinportgames.ufo50

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import io.github.twinportgames.core.DitherBar
import io.github.twinportgames.core.PixelButton
import io.github.twinportgames.core.PixelLabel
import io.github.twinportgames.core.PixelStyle
import io.github.twinportgames.ufo50.engine.RunnerSnapshot

/** What the companion screen may ask of the game activity. */
interface CompanionHost {
    /** True on the roomy companion screen, false in the narrow single-screen drawer. */
    val wide: Boolean
    fun pressPause()
    fun fpsEnabled(): Boolean
    fun setFpsEnabled(enabled: Boolean)
}

/** The look of the companion: a dark field with a warm accent. A placeholder until the companion design is decided (ADR 0012). Colours are our own. */
object UfoStyle {
    fun create(density: Float) = PixelStyle(0xFF0A0A12.toInt(), 0xFFF2F2F2.toInt(), Math.round(density * 1.5f).coerceAtLeast(2), 0xFFE0A030.toInt())
}

/**
 * The companion screen (touch-only, ADR 0015). Placeholder: a touch PAUSE button and an FPS toggle. The design (cartridge
 * manuals, the hub) is the user's decision and not built yet.
 */
class UfoCompanion(context: Context, private val host: CompanionHost) {
    private val density = context.resources.displayMetrics.density
    private val style = UfoStyle.create(density)
    private val root = FrameLayout(context)
    private val heading = PixelLabel(context, { "UFO 50" }, 3)
    private val pauseButton = PixelButton(context, { "PAUSE" }) { host.pressPause() }.also { it.textScale = 3 }
    private val fpsButton = PixelButton(context, { if (host.fpsEnabled()) "FPS: ON" else "FPS: OFF" }) { host.setFpsEnabled(!host.fpsEnabled()); refreshText() }.also { it.textScale = 2 }
    private val fpsLabel = PixelLabel(context, { if (host.fpsEnabled()) "$fps FPS" else "" }, 1)
    private var fps = 0

    val view: View get() = root

    init {
        val pad = (14 * density).toInt()
        fun cell(weight: Float = 1f) = LinearLayout.LayoutParams(0, (56 * density).toInt(), weight).apply { setMargins(pad / 2, 0, pad / 2, 0) }
        val bar = DitherBar(context); val bar2 = DitherBar(context)
        val row2 = LinearLayout(context).apply { addView(pauseButton, cell(1.4f)); addView(fpsButton, cell()) }
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            addView(heading, LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = pad / 2 })
            addView(bar, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = pad })
            addView(View(context), LinearLayout.LayoutParams(-1, 0, 1f))
            addView(fpsLabel, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.END })
            addView(bar2, LinearLayout.LayoutParams(-1, -2).apply { topMargin = pad / 2; bottomMargin = pad / 2 })
            addView(row2, LinearLayout.LayoutParams(-1, -2))
        }
        root.addView(col, FrameLayout.LayoutParams(-1, -1))
        root.setBackgroundColor(style.bg)
        listOf<(PixelStyle) -> Unit>(heading::applyStyle, fpsLabel::applyStyle, pauseButton::applyStyle, fpsButton::applyStyle, bar::applyStyle, bar2::applyStyle).forEach { it(style) }
        refreshText()
    }

    /** Called about every 400 ms with the latest values the render thread published. */
    fun onSnapshot(s: RunnerSnapshot) { fps = s.fps; refreshText() }

    fun refreshText() { fpsLabel.update(); fpsButton.update() }

    fun setTouchButtonsVisible(visible: Boolean) { pauseButton.visibility = if (visible) View.VISIBLE else View.INVISIBLE }
}
