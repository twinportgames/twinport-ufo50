package io.github.twinportgames.buttons

import org.junit.Assert.*
import org.junit.Test

class DeviceLayoutsTest {
    private val A = Keys.BUTTON_A; private val B = Keys.BUTTON_B; private val X = Keys.BUTTON_X; private val Y = Keys.BUTTON_Y
    private var setting = LayoutSetting.AUTO
    private val dl = DeviceLayouts { setting }
    private fun duo(id: Int) = dl.layoutFor(id, 0x2022, 0x3001, "Retroid Pocket Controller")
    private fun xboxPad(id: Int) = dl.layoutFor(id, 0x045E, 0x02FD, "Xbox Wireless Controller")

    @Test fun duoTable() {
        val d = duo(1)
        assertEquals(Layout.NINTENDO, d.layout)
        // printed east A = BUTTON_A, south B = BUTTON_B, north X = BUTTON_X, west Y = BUTTON_Y
        assertEquals(Position.EAST, d.positionOf(A))
        assertEquals(Position.SOUTH, d.positionOf(B))
        assertEquals(Position.NORTH, d.positionOf(X))
        assertEquals(Position.WEST, d.positionOf(Y))
        assertEquals(B, d.gameplayKeyFor(Position.SOUTH))
        assertEquals("A", d.labelOf(d.positionOf(A)!!)); assertEquals("B", d.labelOf(d.positionOf(B)!!))
        assertEquals("X", d.labelOf(d.positionOf(X)!!)); assertEquals("Y", d.labelOf(d.positionOf(Y)!!))
    }

    @Test fun duoMenus() {
        val d = duo(1)
        assertTrue(d.isMenuAccept(A)); assertFalse(d.isMenuAccept(B))
        assertTrue(d.isMenuBack(B)); assertFalse(d.isMenuBack(A))
    }

    @Test fun xboxPadAndDuoCoexist() {
        val d = duo(1); val x = xboxPad(2)
        assertEquals(Layout.XBOX, x.layout)
        assertEquals(Position.SOUTH, x.positionOf(A)); assertEquals(Position.EAST, d.positionOf(A))
        assertTrue(x.isMenuAccept(A)); assertTrue(d.isMenuAccept(A))
        assertSame(d, duo(1)); assertSame(x, xboxPad(2)) // cached per device id
    }

    @Test fun refreshOnDeviceChange() {
        val first = duo(1)
        dl.onDeviceChanged(1)
        assertNotSame(first, duo(1))
        // the tile re-creates the device under a new id: old id removed, new id resolved fresh with the same convention
        dl.onDeviceRemoved(1)
        val second = duo(7)
        assertEquals(Position.EAST, second.positionOf(A))
        dl.onDeviceAdded(7)
        assertNotSame(second, duo(7))
    }

    @Test fun settingChangeRecomputes() {
        val d = duo(1)
        setting = LayoutSetting.XBOX
        val d2 = duo(1)
        assertEquals(Layout.XBOX, d2.layout)
        assertTrue(d2.systemSwapActive) // codes are still label-based; only the labels change
        assertNotSame(d, d2)
    }

    @Test fun sameIdNewIdentityRecomputes() {
        assertEquals(Layout.XBOX, dl.layoutFor(5, 0x045E, 1, "Xbox").layout)
        assertEquals(Layout.NINTENDO, dl.layoutFor(5, 0x057E, 1, "Pro Controller").layout)
    }
}
