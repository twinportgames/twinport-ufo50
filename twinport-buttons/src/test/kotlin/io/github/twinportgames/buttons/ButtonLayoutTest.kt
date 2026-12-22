package io.github.twinportgames.buttons

import org.junit.Assert.*
import org.junit.Test

class ButtonLayoutTest {
    private val keys = listOf(Keys.BUTTON_A, Keys.BUTTON_B, Keys.BUTTON_X, Keys.BUTTON_Y)
    private val xbox = ButtonLayout(Layout.XBOX)
    private val nin = ButtonLayout(Layout.NINTENDO)
    private val xboxSwap = ButtonLayout(Layout.XBOX, true)

    @Test fun positions() {
        assertEquals(listOf(Position.SOUTH, Position.EAST, Position.WEST, Position.NORTH), keys.map { xbox.positionOf(it) })
        assertEquals(keys.map { xbox.positionOf(it) }, keys.map { nin.positionOf(it) })
        assertNull(xbox.positionOf(Keys.ENTER))
    }

    @Test fun swapFlag() {
        assertEquals(listOf(Position.EAST, Position.SOUTH, Position.NORTH, Position.WEST), keys.map { xboxSwap.positionOf(it) })
    }

    @Test fun adrTableLabels() {
        val order = listOf(Position.SOUTH, Position.EAST, Position.WEST, Position.NORTH)
        assertEquals(listOf("A", "B", "X", "Y"), order.map { xbox.labelOf(it) })
        assertEquals(listOf("B", "A", "Y", "X"), order.map { nin.labelOf(it) })
    }

    @Test fun menuXbox() {
        assertTrue(xbox.isMenuAccept(Keys.BUTTON_A)); assertFalse(xbox.isMenuAccept(Keys.BUTTON_B))
        assertTrue(xbox.isMenuBack(Keys.BUTTON_B)); assertFalse(xbox.isMenuBack(Keys.BUTTON_A))
    }

    @Test fun menuNintendo() {
        assertTrue(nin.isMenuAccept(Keys.BUTTON_B)); assertFalse(nin.isMenuAccept(Keys.BUTTON_A))
        assertTrue(nin.isMenuBack(Keys.BUTTON_A)); assertFalse(nin.isMenuBack(Keys.BUTTON_B))
    }

    @Test fun menuSwapFollowsPosition() {
        assertTrue(xboxSwap.isMenuAccept(Keys.BUTTON_B))
        assertTrue(xboxSwap.isMenuBack(Keys.BUTTON_A))
    }

    @Test fun menuExtraKeys() {
        for (l in listOf(xbox, nin, xboxSwap)) {
            assertTrue(l.isMenuAccept(Keys.DPAD_CENTER)); assertTrue(l.isMenuAccept(Keys.ENTER))
            assertTrue(l.isMenuBack(Keys.BACK)); assertTrue(l.isMenuBack(Keys.ESCAPE))
            assertFalse(l.isMenuAccept(Keys.BACK)); assertFalse(l.isMenuBack(Keys.ENTER))
            assertFalse(l.isMenuAccept(Keys.BUTTON_X)); assertFalse(l.isMenuBack(Keys.BUTTON_Y))
        }
    }

    @Test fun roundTrip() {
        for (l in listOf(xbox, nin, xboxSwap, ButtonLayout(Layout.NINTENDO, true))) {
            for (p in Position.values()) assertEquals(p, l.positionOf(l.gameplayKeyFor(p)))
            for (k in keys) assertEquals(k, l.gameplayKeyFor(l.positionOf(k)!!))
        }
        assertEquals(Keys.BUTTON_B, xboxSwap.gameplayKeyFor(Position.SOUTH))
    }
}
