package io.github.twinportgames.ufo50.engine

import android.view.InputDevice
import android.view.KeyEvent

/**
 * Which runner gamepad slot each Android input device holds. Plain logic, no Android calls, so it is unit tested.
 *
 * Android device ids are not stable: the Duo's Controller-style Quick Settings tile re-creates the built-in pad under a new id
 * (ADR 0022). A device is therefore recognised by its descriptor, which survives re-creation: the new id takes over the slot the
 * old id held, whichever of "added" and "removed" arrives first, and even when neither arrives and the first sign of the new id is
 * a key press. Without that the pad could end up in slot 1 with slot 0 empty, where a game that reads pad 0 never sees it.
 */
class PadSlots(private val max: Int) {
    enum class Kind { KNOWN, NEW, ADOPTED }
    data class Assigned(val slot: Int, val kind: Kind)

    private val slotOfDevice = HashMap<Int, Int>()
    private val descriptorOfSlot = arrayOfNulls<String>(max)
    private val used = BooleanArray(max)

    /** The lowest slot in use, or -1. */
    val primary: Int get() = slotOfDevice.values.minOrNull() ?: -1

    fun slotOf(deviceId: Int): Int = slotOfDevice[deviceId] ?: -1

    /** The slot for [deviceId], giving it one when it has none. Slot -1 when every slot is taken. */
    fun assign(deviceId: Int, descriptor: String?): Assigned {
        slotOfDevice[deviceId]?.let { return Assigned(it, Kind.KNOWN) }
        if (!descriptor.isNullOrEmpty()) {
            val held = descriptorOfSlot.indexOfFirst { it == descriptor }
            if (held >= 0 && used[held]) {
                slotOfDevice.entries.removeAll { it.value == held } // the old id is gone, or about to be
                slotOfDevice[deviceId] = held
                return Assigned(held, Kind.ADOPTED)
            }
        }
        val slot = used.indexOfFirst { !it }
        if (slot < 0) return Assigned(-1, Kind.NEW)
        used[slot] = true
        descriptorOfSlot[slot] = descriptor
        slotOfDevice[deviceId] = slot
        return Assigned(slot, Kind.NEW)
    }

    /** Frees the slot of [deviceId] and returns it, or -1 when the id holds none (never seen, or its slot was adopted by a newer id). */
    fun remove(deviceId: Int): Int {
        val slot = slotOfDevice.remove(deviceId) ?: return -1
        used[slot] = false
        descriptorOfSlot[slot] = null
        return slot
    }

    /** Frees everything and returns the slots that were in use. */
    fun clear(): List<Int> {
        val slots = slotOfDevice.values.toList()
        slotOfDevice.clear(); used.fill(false); descriptorOfSlot.fill(null)
        return slots
    }

    companion object {
        private fun hasPadSource(sources: Int) =
            (sources and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD) || (sources and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK)

        fun isPadSources(sources: Int) = hasPadSource(sources)

        /**
         * True when a key event is a controller's. The device's own sources decide when they say gamepad or joystick; so does the
         * event's source. A gamepad button (BUTTON_A, START, ...) from any real device also counts, because a device that was just
         * re-created may not be known to this process yet ([deviceSources] null) or may be filed as a plain keyboard. D-pad keys
         * need a gamepad source, so a keyboard's arrows stay a keyboard's. Injected and virtual keys (id below 0) never count.
         */
        fun isPadKey(deviceId: Int, deviceSources: Int?, eventSource: Int, keyCode: Int): Boolean {
            if (deviceId < 0) return false
            if (deviceSources != null && hasPadSource(deviceSources)) return true
            if (hasPadSource(eventSource)) return true
            return isGamepadButton(keyCode)
        }

        /** KeyEvent.isGamepadButton, restated so it runs without Android (BUTTON_A..BUTTON_MODE and BUTTON_1..BUTTON_16). */
        fun isGamepadButton(keyCode: Int) = keyCode in KeyEvent.KEYCODE_BUTTON_A..KeyEvent.KEYCODE_BUTTON_MODE || keyCode in KeyEvent.KEYCODE_BUTTON_1..KeyEvent.KEYCODE_BUTTON_16
    }
}
