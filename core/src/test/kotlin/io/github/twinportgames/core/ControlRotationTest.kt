package io.github.twinportgames.core

import org.junit.Assert.assertEquals
import org.junit.Test

class ControlRotationTest {
    private fun ControlRotation.r(x: Float, y: Float) = rotate(x, y).let { Math.round(it.first) to Math.round(it.second) }

    @Test fun offLeavesEverythingAlone() {
        assertEquals(0 to -1, ControlRotation.OFF.r(0f, -1f))
        for (i in 0..3) { assertEquals(i, ControlRotation.OFF.faceSlot(i)); assertEquals(i, ControlRotation.OFF.dpadSlot(i)) }
        assertEquals(0.3f to -0.2f, ControlRotation.OFF.movement(0.3f, -0.2f, 1f, 1f))
    }

    // Device turned clockwise: the picture's up is the device's left, the picture's right is the device's up.
    @Test fun rightTurnsTheDeviceClockwise() {
        assertEquals(0 to -1, ControlRotation.RIGHT.r(-1f, 0f)) // device left -> game up
        assertEquals(1 to 0, ControlRotation.RIGHT.r(0f, -1f)) // device up -> game right
        assertEquals(0 to 1, ControlRotation.RIGHT.r(1f, 0f)) // device right -> game down
        assertEquals(-1 to 0, ControlRotation.RIGHT.r(0f, 1f)) // device down -> game left
    }

    @Test fun leftTurnsTheDeviceCounterClockwise() {
        assertEquals(0 to -1, ControlRotation.LEFT.r(1f, 0f)) // device right -> game up
        assertEquals(-1 to 0, ControlRotation.LEFT.r(0f, -1f)) // device up -> game left
        assertEquals(0 to 1, ControlRotation.LEFT.r(-1f, 0f)) // device left -> game down
        assertEquals(1 to 0, ControlRotation.LEFT.r(0f, 1f)) // device down -> game right
    }

    @Test fun leftUndoesRight() {
        for ((x, y) in listOf(0.7f to -0.2f, -1f to 0.4f, 0.1f to 0.9f)) {
            val (a, b) = ControlRotation.RIGHT.rotate(x, y)
            val (c, d) = ControlRotation.LEFT.rotate(a, b)
            assertEquals(x, c, 1e-6f); assertEquals(y, d, 1e-6f)
        }
    }

    @Test fun faceButtonsFollowTheirPhysicalPositionWhenTurnedRight() {
        // slots: 0 south (A), 1 east (B), 2 west (X), 3 north (Y)
        assertEquals(0, ControlRotation.RIGHT.faceSlot(1)) // east button is now at the bottom: acts as A
        assertEquals(1, ControlRotation.RIGHT.faceSlot(3)) // north button is now on the right: acts as B
        assertEquals(2, ControlRotation.RIGHT.faceSlot(0)) // south button is now on the left: acts as X
        assertEquals(3, ControlRotation.RIGHT.faceSlot(2)) // west button is now at the top: acts as Y
    }

    @Test fun faceButtonsFollowTheirPhysicalPositionWhenTurnedLeft() {
        assertEquals(0, ControlRotation.LEFT.faceSlot(2)) // west button is now at the bottom
        assertEquals(1, ControlRotation.LEFT.faceSlot(0)) // south button is now on the right
        assertEquals(2, ControlRotation.LEFT.faceSlot(3)) // north button is now on the left
        assertEquals(3, ControlRotation.LEFT.faceSlot(1)) // east button is now at the top
    }

    @Test fun dpadFollowsTheSameTurnAsTheSticks() {
        // slots: 0 up, 1 down, 2 left, 3 right. Turned right, the device's left is the picture's up.
        assertEquals(0, ControlRotation.RIGHT.dpadSlot(2))
        assertEquals(3, ControlRotation.RIGHT.dpadSlot(0))
        assertEquals(1, ControlRotation.RIGHT.dpadSlot(3))
        assertEquals(2, ControlRotation.RIGHT.dpadSlot(1))
        assertEquals(0, ControlRotation.LEFT.dpadSlot(3))
    }

    @Test fun everyMappingIsAPermutation() {
        for (m in ControlRotation.entries) {
            assertEquals(setOf(0, 1, 2, 3), (0..3).map { m.faceSlot(it) }.toSet())
            assertEquals(setOf(0, 1, 2, 3), (0..3).map { m.dpadSlot(it) }.toSet())
        }
    }

    @Test fun slotsOutsideTheTablesAreUntouched() {
        assertEquals(7, ControlRotation.RIGHT.faceSlot(7))
    }

    @Test fun movementTakesTheRightStickWhenItIsPushedFurther() {
        // Turned right the left thumb works the physical right stick: pushing it device-left must move the ship up.
        val (x, y) = ControlRotation.RIGHT.movement(0f, 0f, -1f, 0f)
        assertEquals(0f, x, 1e-6f); assertEquals(-1f, y, 1e-6f)
    }

    @Test fun movementKeepsTheLeftStickWhenItIsPushedFurther() {
        val (x, y) = ControlRotation.RIGHT.movement(0f, -0.9f, 0.1f, 0f)
        assertEquals(0.9f, x, 1e-6f); assertEquals(0f, y, 1e-6f)
    }

    @Test fun gameAngleMapsToTheMatchingTurn() {
        assertEquals(ControlRotation.OFF, ControlRotation.forGameAngle(0.0))
        assertEquals(ControlRotation.RIGHT, ControlRotation.forGameAngle(90.0))
        assertEquals(ControlRotation.FLIP, ControlRotation.forGameAngle(180.0))
        assertEquals(ControlRotation.FLIP, ControlRotation.forGameAngle(-180.0))
        assertEquals(ControlRotation.LEFT, ControlRotation.forGameAngle(270.0))
        assertEquals(ControlRotation.LEFT, ControlRotation.forGameAngle(-90.0))
        assertEquals(ControlRotation.OFF, ControlRotation.forGameAngle(Double.NaN))
        assertEquals(ControlRotation.OFF, ControlRotation.forGameAngle(45.0))
    }

    @Test fun nextCyclesAndParseDefaultsToOff() {
        assertEquals(ControlRotation.LEFT, ControlRotation.OFF.next())
        assertEquals(ControlRotation.RIGHT, ControlRotation.LEFT.next())
        assertEquals(ControlRotation.OFF, ControlRotation.RIGHT.next())
        assertEquals(ControlRotation.OFF, ControlRotation.FLIP.next())
        assertEquals(listOf(ControlRotation.OFF, ControlRotation.LEFT, ControlRotation.RIGHT), ControlRotation.MANUAL)
        assertEquals(ControlRotation.OFF, ControlRotation.parse(null))
        assertEquals(ControlRotation.LEFT, ControlRotation.parse("LEFT"))
    }

    @Test fun flipInvertsBothAxesAndSwapsOppositePositions() {
        assertEquals(0 to 1, ControlRotation.FLIP.r(0f, -1f))
        assertEquals(-1 to 0, ControlRotation.FLIP.r(1f, 0f))
        // south <-> north, east <-> west; D-pad up <-> down, left <-> right
        assertEquals(3, ControlRotation.FLIP.faceSlot(0)); assertEquals(0, ControlRotation.FLIP.faceSlot(3))
        assertEquals(2, ControlRotation.FLIP.faceSlot(1)); assertEquals(1, ControlRotation.FLIP.faceSlot(2))
        assertEquals(1, ControlRotation.FLIP.dpadSlot(0)); assertEquals(3, ControlRotation.FLIP.dpadSlot(2))
    }
}
