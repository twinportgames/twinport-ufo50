package io.github.twinportgames.ufo50

/** A step on the launcher's single-column lists. */
enum class Nav { UP, DOWN }

/**
 * Controller navigation on the launcher: every page (MAIN, IMPORT, SETTINGS, the first-run and damaged lists) is one column, so up and down wrap
 * and the left stick and the hat do exactly what the D-pad keys do. Pure, so it can be tested without a device.
 */
object LauncherNav {
    /** Push past this on an axis to count as a step; the stick must come back under [RELEASE] before the next one (no auto-repeat). */
    const val PUSH = 0.6f
    const val RELEASE = 0.3f

    /** The row a step from [selected] lands on, wrapping; [selected] itself for an empty list. */
    fun neighbour(count: Int, selected: Int, dir: Nav): Int {
        if (count <= 0) return selected
        if (selected !in 0 until count) return first(count)
        return if (dir == Nav.DOWN) (selected + 1) % count else (selected + count - 1) % count
    }

    /** The row focused when a page opens: the first one, or -1 when the list is empty. */
    fun first(count: Int): Int = if (count > 0) 0 else -1

    /**
     * Turns the hat (D-pad as an axis) or the left stick into one [Nav] step per push. The hat wins when it is held; otherwise the stick's Y axis.
     * Sideways is ignored (one column). Feed it every joystick MOVE event; it returns the step or null.
     */
    class Stepper {
        private var held: Nav? = null

        fun feed(hatY: Float, stickY: Float): Nav? {
            val y = if (hatY != 0f) hatY else stickY
            val now = when {
                y > PUSH -> Nav.DOWN
                y < -PUSH -> Nav.UP
                else -> if (held != null && Math.abs(y) > RELEASE) held else null
            }
            if (now == held) return null
            held = now
            return now
        }
    }
}

/** Which title the launcher shows: the game's own logo once it is imported and read from data.win, else the app's text title. */
object LauncherTitle {
    fun <T : Any> logoFor(imported: Boolean, logo: T?): T? = if (imported) logo else null
}
