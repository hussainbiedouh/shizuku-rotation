package com.example.shizuku_rotation

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.provider.Settings
import android.util.Log
import android.view.Surface
import androidx.core.content.ContextCompat

object RotationModeController {
    const val PREFS_NAME = "rotation180"
    const val MODE_PORTRAIT = "portrait"
    const val MODE_ROTATE = "rotate"
    const val MODE_FULL = "full"
    private const val TAG = "RotationMode"

    fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun currentMode(context: Context): String =
        prefs(context).getString("tileMode", MODE_ROTATE) ?: MODE_ROTATE

    fun hasWriteAccess(context: Context): Boolean = try {
        Settings.System.canWrite(context)
    } catch (e: Exception) { false }

    fun syncFromSystem(context: Context) {
        if (RotationService.isRunning) return
        if (currentMode(context) != MODE_FULL) return
        val accel = try {
            Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1)
        } catch (e: Exception) { 1 }
        if (accel == 1) {
            prefs(context).edit()
                .putString("tileMode", MODE_ROTATE)
                .putBoolean("enabled", false)
                .apply()
        }
    }

    fun applyMode(context: Context, mode: String): Boolean {
        if (mode != MODE_PORTRAIT && mode != MODE_ROTATE && mode != MODE_FULL) return false
        val prefs = prefs(context)
        val cr = context.contentResolver
        val priorMode = currentMode(context)
        val priorEnabled = prefs.getBoolean("enabled", false)
        val priorAccel = try {
            Settings.System.getInt(cr, Settings.System.ACCELEROMETER_ROTATION, 1)
        } catch (e: Exception) { 1 }
        val priorUser = try {
            Settings.System.getInt(cr, Settings.System.USER_ROTATION, 0)
        } catch (e: Exception) { 0 }

        fun restorePriorState() {
            // Best-effort settings rollback; prefs restored even if a write is refused.
            try { Settings.System.putInt(cr, Settings.System.ACCELEROMETER_ROTATION, priorAccel) } catch (e: Exception) { Log.w(TAG, "rollback accel refused", e) }
            try { Settings.System.putInt(cr, Settings.System.USER_ROTATION, priorUser) } catch (e: Exception) { Log.w(TAG, "rollback user_rotation refused", e) }
            prefs.edit()
                .putString("tileMode", priorMode)
                .putBoolean("enabled", priorEnabled)
                .commit()
        }

        return when (mode) {
            MODE_FULL -> {
                // Write accel=0 before committing prefs so readers never see full+accel=1 without a running service.
                val accelOk = try {
                    Settings.System.putInt(cr, Settings.System.ACCELEROMETER_ROTATION, 0)
                } catch (e: Exception) {
                    Log.e(TAG, "applyMode(full) accel write failed, rolling back to $priorMode", e)
                    false
                }
                if (!accelOk) {
                    restorePriorState()
                    return false
                }
                prefs.edit()
                    .putString("tileMode", MODE_FULL)
                    .putBoolean("enabled", true)
                    .commit()
                try {
                    ContextCompat.startForegroundService(
                        context, Intent(context, RotationService::class.java)
                    )
                    true
                } catch (e: Exception) {
                    Log.e(TAG, "startForegroundService(full) failed, rolling back to $priorMode", e)
                    restorePriorState()
                    false
                }
            }
            else -> {
                // Stop first per spec, but drop `enabled` before stopping so the service
                // observer cannot revert our writes during the stop window. tileMode is
                // only committed after the settings writes succeed; on failure we roll
                // settings+prefs back and restart the service if we were in full mode.
                prefs.edit().putBoolean("enabled", false).apply()
                context.stopService(Intent(context, RotationService::class.java))
                try {
                    val targetAccel = if (mode == MODE_PORTRAIT) 0 else 1
                    val accelOk = Settings.System.putInt(
                        cr, Settings.System.ACCELEROMETER_ROTATION, targetAccel
                    )
                    val userOk = mode != MODE_PORTRAIT || Settings.System.putInt(
                        cr, Settings.System.USER_ROTATION, Surface.ROTATION_0
                    )
                    if (!accelOk || !userOk) {
                        throw SecurityException("putInt returned false (accel=$accelOk user=$userOk)")
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "applyMode($mode) write failed, rolling back to $priorMode", e)
                    restorePriorState()
                    if (priorMode == MODE_FULL) {
                        try {
                            ContextCompat.startForegroundService(
                                context, Intent(context, RotationService::class.java)
                            )
                        } catch (e2: Exception) {
                            Log.e(TAG, "rollback restart of full-mode service failed", e2)
                        }
                    }
                    return false
                }
                prefs.edit()
                    .putString("tileMode", mode)
                    .putBoolean("enabled", false)
                    .commit()
                true
            }
        }
    }
}