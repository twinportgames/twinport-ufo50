package io.github.twinportgames.buttons

/** Physical face-button position (ADR 0022). Gameplay binds by position. */
enum class Position { SOUTH, EAST, WEST, NORTH }

/** Resolved layout: which label is printed on which position. */
enum class Layout { XBOX, NINTENDO }

/** The user-facing setting. AUTO is the default. */
enum class LayoutSetting { AUTO, XBOX, NINTENDO }

/** Android keycode values, duplicated so the core stays JVM-testable without android.jar. */
object Keys {
    const val BACK = 4
    const val DPAD_CENTER = 23
    const val ENTER = 66
    const val ESCAPE = 111
    const val BUTTON_A = 96
    const val BUTTON_B = 97
    const val BUTTON_X = 99
    const val BUTTON_Y = 100
}

/**
 * Keycodes to positions, menu accept/back and prompt labels.
 * [systemSwapActive]: firmware swaps the A/B and X/Y keycodes, so each keycode names the opposite position.
 */
class ButtonLayout(val layout: Layout, val systemSwapActive: Boolean = false) {

    /** Physical position of a face-button keycode, or null if it is not A/B/X/Y. */
    fun positionOf(keyCode: Int): Position? {
        val k = if (systemSwapActive) swap(keyCode) else keyCode
        return when (k) {
            Keys.BUTTON_A -> Position.SOUTH
            Keys.BUTTON_B -> Position.EAST
            Keys.BUTTON_X -> Position.WEST
            Keys.BUTTON_Y -> Position.NORTH
            else -> null
        }
    }

    /** Inverse of [positionOf]: the keycode a positional gameplay binding should treat as [position]. */
    fun gameplayKeyFor(position: Position): Int {
        val k = when (position) {
            Position.SOUTH -> Keys.BUTTON_A
            Position.EAST -> Keys.BUTTON_B
            Position.WEST -> Keys.BUTTON_X
            Position.NORTH -> Keys.BUTTON_Y
        }
        return if (systemSwapActive) swap(k) else k
    }

    /** Menu accept is the button labelled A: south on Xbox, east on Nintendo. Also DPAD_CENTER and ENTER. */
    fun isMenuAccept(keyCode: Int): Boolean =
        keyCode == Keys.DPAD_CENTER || keyCode == Keys.ENTER || positionOf(keyCode) == acceptPosition

    /** Menu back is the button labelled B: east on Xbox, south on Nintendo. Also BACK and ESCAPE. */
    fun isMenuBack(keyCode: Int): Boolean =
        keyCode == Keys.BACK || keyCode == Keys.ESCAPE || positionOf(keyCode) == backPosition

    val acceptPosition: Position get() = if (layout == Layout.XBOX) Position.SOUTH else Position.EAST
    val backPosition: Position get() = if (layout == Layout.XBOX) Position.EAST else Position.SOUTH

    /** Label printed on the pad at [position], for prompts. */
    fun labelOf(position: Position): String = when (layout) {
        Layout.XBOX -> when (position) {
            Position.SOUTH -> "A"; Position.EAST -> "B"; Position.WEST -> "X"; Position.NORTH -> "Y"
        }
        Layout.NINTENDO -> when (position) {
            Position.SOUTH -> "B"; Position.EAST -> "A"; Position.WEST -> "Y"; Position.NORTH -> "X"
        }
    }

    private fun swap(k: Int): Int = when (k) {
        Keys.BUTTON_A -> Keys.BUTTON_B
        Keys.BUTTON_B -> Keys.BUTTON_A
        Keys.BUTTON_X -> Keys.BUTTON_Y
        Keys.BUTTON_Y -> Keys.BUTTON_X
        else -> k
    }
}
