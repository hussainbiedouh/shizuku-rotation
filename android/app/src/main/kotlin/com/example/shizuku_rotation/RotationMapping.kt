package com.example.shizuku_rotation

import android.view.Surface

// Pure mapping; caller skips ORIENTATION_UNKNOWN (-1).
object RotationMapping {
    fun sectorOf(angle: Int): Int {
        val a = normalize(angle)
        return when {
            a >= 315 || a < 45 -> Surface.ROTATION_0
            a < 135 -> Surface.ROTATION_270
            a < 225 -> Surface.ROTATION_180
            else -> Surface.ROTATION_90
        }
    }

    fun rotationFor(angle: Int, currentRotation: Int): Int =
        if (inExpandedSector(angle, currentRotation)) currentRotation else sectorOf(angle)

    private fun inExpandedSector(angle: Int, currentRotation: Int): Boolean {
        val a = normalize(angle)
        return when (currentRotation) {
            Surface.ROTATION_0 -> a >= 300 || a < 60
            Surface.ROTATION_270 -> a in 30 until 150
            Surface.ROTATION_180 -> a in 120 until 240
            Surface.ROTATION_90 -> a in 210 until 330
            else -> false
        }
    }

    private fun normalize(angle: Int): Int = ((angle % 360) + 360) % 360
}
