package io.github.twinportgames.ufo50

import android.view.MotionEvent

/**
 * The cartridge toy's touch handling, shared by the launcher's companion and the game's idle companion (ADR 0017: one toy per app):
 * a drag that starts inside [x] by [y] turns the cartridge, a flick spins it, a tap swaps the label. Touch only; no game state.
 */
class SpinToy(private val x: IntRange, private val y: IntRange) {
    val spin = CartridgeSpin()
    private var dragging = false

    /** True when the touch belongs to the toy (so the view redraws and animates). */
    fun touch(action: Int, px: Int, py: Int, tMs: Long): Boolean {
        when (action) {
            MotionEvent.ACTION_DOWN -> { if (px !in x || py !in y) return false; dragging = true; spin.down(px, tMs) }
            MotionEvent.ACTION_MOVE -> if (dragging) spin.move(px, tMs) else return false
            MotionEvent.ACTION_UP -> if (dragging) { dragging = false; spin.up(tMs) /* a tap rolls a new label */ } else return false
            MotionEvent.ACTION_CANCEL -> if (dragging) { dragging = false; spin.up(tMs + CartridgeSpin.TAP_MS + 1) /* never a tap */ } else return false
            else -> return false
        }
        return true
    }
}
