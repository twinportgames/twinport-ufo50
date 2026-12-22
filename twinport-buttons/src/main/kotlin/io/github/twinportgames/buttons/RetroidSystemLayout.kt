package io.github.twinportgames.buttons

import android.content.Context
import android.provider.Settings

/**
 * Raw values of the Retroid system controller-style toggle (ADR 0022, read-only check 2026-12-22).
 * The Duo check (2026-12-22) showed the Controller-style tile flips all three (flip_button_layout 0/1, temp_abxy_layout_mode 1/0,
 * persist.sys.gamepad.type 0/1) but changes no keycodes, so nothing here is interpreted and AUTO ignores it.
 */
data class RetroidSystemLayout(
    val flipButtonLayout: Int?,
    val tempAbxyLayoutMode: Int?,
    val gamepadType: String?,
) {
    /** Always all-null, on purpose: the toggle changes no keycodes, so it must not affect layout resolution. */
    fun toSystemState(): SystemLayoutState = SystemLayoutState(flipped = null, swapKeycodes = null)

    companion object {
        /** Null if nothing was readable (missing keys, SecurityException, no such property). */
        fun read(context: Context): RetroidSystemLayout? {
            val flip = readInt(context, "flip_button_layout")
            val abxy = readInt(context, "temp_abxy_layout_mode")
            val type = readProp("persist.sys.gamepad.type")
            if (flip == null && abxy == null && type == null) return null
            return RetroidSystemLayout(flip, abxy, type)
        }

        private fun readInt(context: Context, key: String): Int? = try {
            Settings.System.getString(context.contentResolver, key)?.trim()?.toIntOrNull()
        } catch (e: Exception) { null }

        private fun readProp(key: String): String? = try {
            val c = Class.forName("android.os.SystemProperties")
            (c.getMethod("get", String::class.java).invoke(null, key) as? String)?.takeIf { it.isNotEmpty() }
        } catch (e: Exception) { null }
    }
}
