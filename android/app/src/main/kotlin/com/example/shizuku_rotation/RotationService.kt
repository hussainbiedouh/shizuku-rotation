package com.example.shizuku_rotation

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.database.ContentObserver
import android.hardware.SensorManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import android.view.OrientationEventListener

class RotationService : Service() {
    companion object {
        @Volatile var isRunning: Boolean = false
            private set
        private const val CHANNEL_ID = "rotation180_service"
        private const val NOTIFICATION_ID = 42
        private const val TAG = "RotationService"
    }

    private var currentRotation: Int = 0
    private var observerRegistered = false
    private var receiverRegistered = false

    // Lazy: OrientationEventListener's ctor calls getSystemService, but Service context
    // is null until attach() — first access is in onStartCommand/screen-receiver, post-attach.
    private val listener by lazy {
        object : OrientationEventListener(this@RotationService, SensorManager.SENSOR_DELAY_NORMAL) {
        override fun onOrientationChanged(angle: Int) {
            if (angle == ORIENTATION_UNKNOWN) return
            val target = RotationMapping.rotationFor(angle, currentRotation)
            if (target != currentRotation) {
                val ok = try {
                    Settings.System.putInt(contentResolver, Settings.System.USER_ROTATION, target)
                } catch (e: SecurityException) { false }
                if (!ok) {
                    failToRotate()
                    return
                }
                currentRotation = target
            }
        }
        }
    }

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            val enabled = RotationModeController.prefs(this@RotationService)
                .getBoolean("enabled", false)
            if (!enabled) return
            val accel = try {
                Settings.System.getInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1)
            } catch (e: Exception) { 0 }
            if (accel == 1) {
                try {
                    Settings.System.putInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0)
                } catch (e: SecurityException) { /* next sensor write surfaces the failure */ }
            }
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_ON -> listener.enable()
                Intent.ACTION_SCREEN_OFF -> listener.disable()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        // Set before onStartCommand so syncFromSystem cannot flip a just-started full mode.
        isRunning = true
        createChannel()
        startForeground(
            NOTIFICATION_ID, buildNotification(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        isRunning = true
        val prefs = RotationModeController.prefs(this)
        prefs.edit().putBoolean("enabled", true).apply()
        val initialOk = try {
            Settings.System.putInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0)
        } catch (e: SecurityException) { false }
        if (!initialOk) {
            failToRotate()
            return START_NOT_STICKY
        }
        currentRotation = try {
            Settings.System.getInt(contentResolver, Settings.System.USER_ROTATION, 0)
        } catch (e: Exception) { 0 }
        startListeningIfInteractive()
        if (!observerRegistered) {
            contentResolver.registerContentObserver(
                Settings.System.getUriFor(Settings.System.ACCELEROMETER_ROTATION),
                true, observer
            )
            observerRegistered = true
        }
        if (!receiverRegistered) {
            registerReceiver(screenReceiver, IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
            })
            receiverRegistered = true
        }
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        listener.disable()
        if (observerRegistered) {
            try { contentResolver.unregisterContentObserver(observer) } catch (e: Exception) { /* already gone */ }
            observerRegistered = false
        }
        if (receiverRegistered) {
            try { unregisterReceiver(screenReceiver) } catch (e: Exception) { /* already gone */ }
            receiverRegistered = false
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    // Single failure path: never claim native rotate unless accel=1 was written back.
    private fun failToRotate() {
        val restored = try {
            Settings.System.putInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1)
        } catch (e: Exception) { false }
        if (!restored) Log.e(TAG, "failToRotate: restoring accelerometer_rotation=1 was refused")
        RotationModeController.prefs(this).edit()
            .putBoolean("enabled", false)
            .putString("tileMode", RotationModeController.MODE_ROTATE)
            .commit()
        stopSelf()
    }

    private fun startListeningIfInteractive() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (pm.isInteractive) listener.enable()
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Rotation service", NotificationManager.IMPORTANCE_LOW)
        )
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            ),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_rotation_tile)
            .setContentTitle("180° rotation active")
            .setContentText("Auto-rotate incl. upside-down portrait is ON. QS tile shows OFF by design — open app to disable. Change anytime from QS tile Rotation.")
            .setContentIntent(openIntent)
            .setOngoing(true)
            .build()
    }
}