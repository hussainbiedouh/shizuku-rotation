package com.example.shizuku_rotation

import android.view.Surface
import org.junit.Assert.assertEquals
import org.junit.Test

class RotationMappingTest {
    @Test fun sectorCenters() {
        assertEquals(Surface.ROTATION_0, RotationMapping.sectorOf(0))
        assertEquals(Surface.ROTATION_270, RotationMapping.sectorOf(90))
        assertEquals(Surface.ROTATION_180, RotationMapping.sectorOf(180))
        assertEquals(Surface.ROTATION_90, RotationMapping.sectorOf(270))
    }

    @Test fun sectorBoundaries() {
        assertEquals(Surface.ROTATION_0, RotationMapping.sectorOf(44))
        assertEquals(Surface.ROTATION_270, RotationMapping.sectorOf(45))
        assertEquals(Surface.ROTATION_180, RotationMapping.sectorOf(135))
        assertEquals(Surface.ROTATION_90, RotationMapping.sectorOf(225))
        assertEquals(Surface.ROTATION_0, RotationMapping.sectorOf(315))
        assertEquals(Surface.ROTATION_0, RotationMapping.sectorOf(359))
    }

    @Test fun hysteresisKeeps180At130() {
        assertEquals(Surface.ROTATION_180, RotationMapping.rotationFor(130, Surface.ROTATION_180))
    }

    @Test fun hysteresisSwitchesAt110() {
        assertEquals(Surface.ROTATION_270, RotationMapping.rotationFor(110, Surface.ROTATION_180))
    }

    @Test fun wrapKeeps0At305() {
        assertEquals(Surface.ROTATION_0, RotationMapping.rotationFor(305, Surface.ROTATION_0))
    }
}