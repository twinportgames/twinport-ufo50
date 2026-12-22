package io.github.twinportgames.ufo50.engine

import android.view.InputDevice
import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PadSlotsTest {
    private val duo = "descriptor-of-the-built-in-pad"

    @Test fun firstPadGetsSlotZero() {
        val s = PadSlots(4)
        assertEquals(PadSlots.Assigned(0, PadSlots.Kind.NEW), s.assign(7, duo))
        assertEquals(PadSlots.Assigned(0, PadSlots.Kind.KNOWN), s.assign(7, duo))
        assertEquals(0, s.primary)
    }

    /** The Duo's Controller-style tile re-creates the pad under a new device id. Whatever the order of the callbacks, it keeps its slot. */
    @Test fun recreatedDeviceKeepsItsSlotWhenTheNewIdArrivesBeforeTheOldOneLeaves() {
        val s = PadSlots(4)
        s.assign(7, duo)
        assertEquals(PadSlots.Assigned(0, PadSlots.Kind.ADOPTED), s.assign(12, duo))
        assertEquals("the old id's removal must not free the slot the new id now holds", -1, s.remove(7))
        assertEquals(0, s.slotOf(12))
        assertEquals(0, s.primary)
    }

    @Test fun recreatedDeviceKeepsItsSlotWhenTheOldIdLeavesFirst() {
        val s = PadSlots(4)
        s.assign(7, duo)
        assertEquals(0, s.remove(7))
        assertEquals(PadSlots.Assigned(0, PadSlots.Kind.NEW), s.assign(12, duo))
    }

    @Test fun anEventFromAnUnseenIdOfTheSamePadIsAdoptedNotGivenASecondSlot() {
        val s = PadSlots(4)
        s.assign(7, duo)
        s.assign(9, "an-external-pad")
        val a = s.assign(15, duo) // no added/removed callback was seen at all
        assertEquals(0, a.slot)
        assertEquals(-1, s.slotOf(7))
        assertEquals(1, s.slotOf(9))
    }

    @Test fun twoDifferentPadsGetTwoSlotsAndAFreedSlotIsReused() {
        val s = PadSlots(4)
        assertEquals(0, s.assign(1, "a").slot)
        assertEquals(1, s.assign(2, "b").slot)
        assertEquals(0, s.remove(1))
        assertEquals(1, s.primary)
        assertEquals(0, s.assign(3, "c").slot)
    }

    @Test fun devicesWithoutADescriptorAreNeverMerged() {
        val s = PadSlots(4)
        assertEquals(0, s.assign(1, null).slot)
        assertEquals(1, s.assign(2, null).slot)
        assertEquals(2, s.assign(3, "").slot)
        assertEquals(3, s.assign(4, "").slot)
        assertEquals(-1, s.assign(5, "x").slot) // full
    }

    @Test fun clearReturnsEverySlotInUse() {
        val s = PadSlots(4)
        s.assign(1, "a"); s.assign(2, "b")
        assertEquals(listOf(0, 1), s.clear().sorted())
        assertEquals(-1, s.primary)
        assertEquals(0, s.assign(2, "b").slot)
    }

    // ---- which events count as a controller's ----

    private val padSources = InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_JOYSTICK or InputDevice.SOURCE_KEYBOARD

    @Test fun aGamepadDeviceIsAPad() {
        assertTrue(PadSlots.isPadKey(deviceId = 7, deviceSources = padSources, eventSource = InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_KEYBOARD, keyCode = KeyEvent.KEYCODE_BUTTON_A))
    }

    /** A re-created device the app has no record of yet (device lookup gives null), or one the system files as a plain keyboard: its gamepad buttons still play. */
    @Test fun gamepadButtonsPlayEvenWhenTheDeviceIsUnknownOrNotFiledAsAGamepad() {
        assertTrue(PadSlots.isPadKey(7, null, InputDevice.SOURCE_KEYBOARD, KeyEvent.KEYCODE_BUTTON_A))
        assertTrue(PadSlots.isPadKey(7, InputDevice.SOURCE_KEYBOARD, InputDevice.SOURCE_KEYBOARD, KeyEvent.KEYCODE_BUTTON_START))
        assertTrue(PadSlots.isPadKey(7, null, InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_KEYBOARD, KeyEvent.KEYCODE_DPAD_UP))
    }

    @Test fun keyboardArrowsAndInjectedKeysAreNotAPad() {
        assertFalse(PadSlots.isPadKey(3, InputDevice.SOURCE_KEYBOARD, InputDevice.SOURCE_KEYBOARD, KeyEvent.KEYCODE_DPAD_UP))
        assertFalse(PadSlots.isPadKey(3, InputDevice.SOURCE_KEYBOARD, InputDevice.SOURCE_KEYBOARD, KeyEvent.KEYCODE_ENTER))
        assertFalse("virtual keyboard (id -1)", PadSlots.isPadKey(-1, null, InputDevice.SOURCE_KEYBOARD, KeyEvent.KEYCODE_BUTTON_A))
    }

    @Test fun backIsNeverAPadKey() {
        assertEquals(-1, GamepadRouter.keyCodeToButton(KeyEvent.KEYCODE_BACK))
        assertEquals(Pad.FACE1, GamepadRouter.keyCodeToButton(KeyEvent.KEYCODE_BUTTON_A))
    }
}
