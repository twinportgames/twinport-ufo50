package io.github.twinportgames.buttons

import org.junit.Assert.assertEquals
import org.junit.Test

class LayoutDetectorTest {
    private val retroid = PadInfo(0x2022, 0x3001, "Retroid Pocket Controller")
    private val nintendo = PadInfo(0x057E, 0x2009, "Pro Controller")
    private val ms = PadInfo(0x045E, 0x02FD, "Xbox Wireless Controller")
    private val unknown = PadInfo(0, 0, null)
    private fun r(s: LayoutSetting, p: PadInfo, st: SystemLayoutState? = null) = LayoutDetector.resolve(s, p, st)

    @Test fun manualWins() {
        for (p in listOf(retroid, nintendo, ms, unknown)) {
            assertEquals(Layout.XBOX, r(LayoutSetting.XBOX, p, SystemLayoutState(false, true)))
            assertEquals(Layout.NINTENDO, r(LayoutSetting.NINTENDO, p, SystemLayoutState(true, null)))
        }
    }

    @Test fun retroidDefaultsToNintendo() {
        assertEquals(Layout.NINTENDO, r(LayoutSetting.AUTO, retroid))
        assertEquals(Layout.NINTENDO, r(LayoutSetting.AUTO, retroid, SystemLayoutState(null, null)))
        assertEquals(Layout.NINTENDO, r(LayoutSetting.AUTO, retroid, SystemLayoutState(false, null)))
        assertEquals(Layout.NINTENDO, r(LayoutSetting.AUTO, PadInfo(1, 1, "Retroid Pocket")))
        assertEquals(Layout.NINTENDO, r(LayoutSetting.AUTO, retroid, SystemLayoutState(true, null))) // AUTO ignores the tile
    }

    @Test fun nintendoDetection() {
        assertEquals(Layout.NINTENDO, r(LayoutSetting.AUTO, nintendo))
        assertEquals(Layout.NINTENDO, r(LayoutSetting.AUTO, PadInfo(0x057E, 0, null)))
        assertEquals(Layout.NINTENDO, r(LayoutSetting.AUTO, PadInfo(1, 1, "Joy-Con (L)")))
        assertEquals(Layout.NINTENDO, r(LayoutSetting.AUTO, PadInfo(1, 1, "Nintendo Switch Pro")))
        assertEquals(Layout.NINTENDO, r(LayoutSetting.AUTO, PadInfo(1, 1, "Pro Controller")))
    }

    @Test fun othersXbox() {
        assertEquals(Layout.XBOX, r(LayoutSetting.AUTO, ms))
        assertEquals(Layout.XBOX, r(LayoutSetting.AUTO, unknown))
    }

    @Test fun swapComesFromThePad() {
                assertEquals(true, LayoutDetector.buttonLayout(LayoutSetting.AUTO, retroid, null).systemSwapActive)
        assertEquals(false, LayoutDetector.buttonLayout(LayoutSetting.AUTO, ms, SystemLayoutState(null, true)).systemSwapActive)
        assertEquals(false, LayoutDetector.buttonLayout(LayoutSetting.AUTO, nintendo, null).systemSwapActive)
    }

    @Test fun retroidNameMustStartWithRetroid() {
        assertEquals(Layout.XBOX, r(LayoutSetting.AUTO, PadInfo(1, 1, "Not a Retroid")))
    }

    @Test fun externalPadWinsOverBuiltIn() {
        fun m(vararg p: PadInfo) = LayoutDetector.resolve(LayoutSetting.AUTO, p.toList(), null)
        assertEquals(Layout.XBOX, m(retroid, ms))
        assertEquals(Layout.XBOX, m(ms, retroid))
        assertEquals(Layout.NINTENDO, m(retroid, nintendo))
        assertEquals(Layout.NINTENDO, m(retroid))
        assertEquals(Layout.XBOX, m())
        assertEquals(Layout.NINTENDO, LayoutDetector.resolve(LayoutSetting.NINTENDO, listOf(ms), null))
    }
}
