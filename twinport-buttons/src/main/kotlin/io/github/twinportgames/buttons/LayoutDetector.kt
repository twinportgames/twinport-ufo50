package io.github.twinportgames.buttons

data class PadInfo(val vendorId: Int, val productId: Int, val name: String?)

/** Unknown values are null. Currently always all-null: AUTO ignores the system toggle (see [LayoutDetector.resolve]). */
data class SystemLayoutState(val flipped: Boolean?, val swapKeycodes: Boolean?)

object LayoutDetector {
    const val VID_RETROID = 0x2022
    const val VID_NINTENDO = 0x057E

    fun isRetroid(pad: PadInfo): Boolean =
        pad.vendorId == VID_RETROID || pad.name?.startsWith("Retroid", ignoreCase = true) == true

    fun isNintendo(pad: PadInfo): Boolean {
        val n = pad.name ?: ""
        return pad.vendorId == VID_NINTENDO || listOf("Nintendo", "Joy-Con", "Pro Controller").any { n.contains(it, ignoreCase = true) }
    }

    /**
     * True when the pad sends keycodes by printed label instead of Android's positional convention (ADR 0022, Duo check
     * 2026-12-22): the Retroid pad's printed A (east) sends BUTTON_A, B (south) sends BUTTON_B. Such a pad needs
     * `ButtonLayout.systemSwapActive = true`.
     * TODO(Duo check): Nintendo VID 0x057E pads may also be label-based under Android's hid-nintendo driver; unknown, so positional for now.
     */
    fun sendsLabelCodes(pad: PadInfo): Boolean = isRetroid(pad)

    /**
     * A manual setting wins. AUTO: the Retroid pad is printed Nintendo-style, so NINTENDO; Nintendo pads NINTENDO; the rest XBOX.
     * [systemState] is accepted for compatibility but ignored: the Controller-style tile flips `flip_button_layout` but changes no
     * keycodes (Duo check), so AUTO does not follow it.
     */
    fun resolve(setting: LayoutSetting, pad: PadInfo, systemState: SystemLayoutState? = null): Layout = when (setting) {
        LayoutSetting.XBOX -> Layout.XBOX
        LayoutSetting.NINTENDO -> Layout.NINTENDO
        LayoutSetting.AUTO -> when {
            isRetroid(pad) -> Layout.NINTENDO
            isNintendo(pad) -> Layout.NINTENDO
            else -> Layout.XBOX
        }
    }

    /** Several connected pads: an external (non-Retroid) pad wins over the built-in one. No pads: treated as an unknown pad (XBOX). */
    fun resolve(setting: LayoutSetting, pads: List<PadInfo>, systemState: SystemLayoutState?): Layout {
        val pad = pads.firstOrNull { !isRetroid(it) } ?: pads.firstOrNull() ?: PadInfo(0, 0, null)
        return resolve(setting, pad, systemState)
    }

    /** Layout and keycode convention for one pad. The swap comes from the pad ([sendsLabelCodes]), not from system settings. */
    fun buttonLayout(setting: LayoutSetting, pad: PadInfo, systemState: SystemLayoutState? = null): ButtonLayout =
        ButtonLayout(resolve(setting, pad, systemState), sendsLabelCodes(pad))
}
