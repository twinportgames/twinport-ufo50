package io.github.twinportgames.buttons

/**
 * Per-input-device layout cache, keyed by `InputDevice` id (pass ints, not the device, so the core stays Android-free).
 * Wire `onDeviceAdded/Changed/Removed` to `InputManager.InputDeviceListener`: the Duo's Controller-style tile re-creates the
 * input device with a new id. Always query with the key event's device id (`event.deviceId`), so an external Xbox pad and the
 * Duo pad each get their own convention.
 */
class DeviceLayouts(private val setting: () -> LayoutSetting) {
    private data class Entry(val setting: LayoutSetting, val vendorId: Int, val productId: Int, val name: String?, val layout: ButtonLayout)

    private val cache = HashMap<Int, Entry>()

    /** Cached layout for [deviceId]; recomputed when the setting or the device's identity changed. */
    @Synchronized
    fun layoutFor(deviceId: Int, vendorId: Int, productId: Int, name: String?): ButtonLayout {
        val s = setting()
        cache[deviceId]?.let { if (it.setting == s && it.vendorId == vendorId && it.productId == productId && it.name == name) return it.layout }
        val layout = LayoutDetector.buttonLayout(s, PadInfo(vendorId, productId, name))
        cache[deviceId] = Entry(s, vendorId, productId, name, layout)
        return layout
    }

    @Synchronized fun onDeviceAdded(deviceId: Int) { cache.remove(deviceId) }
    @Synchronized fun onDeviceChanged(deviceId: Int) { cache.remove(deviceId) }
    @Synchronized fun onDeviceRemoved(deviceId: Int) { cache.remove(deviceId) }
    @Synchronized fun clear() { cache.clear() }
}
