package com.example.shizuku_rotation

import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.provider.Settings
import android.service.quicksettings.TileService
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import rikka.shizuku.Shizuku

class MainActivity : FlutterActivity() {
    private var pendingPermissionResult: MethodChannel.Result? = null
    private var grantConnection: ServiceConnection? = null
    private var grantArgs: Shizuku.UserServiceArgs? = null
    private var grantResult: MethodChannel.Result? = null
    private var grantReplied = true
    // Set before destroy() kills the helper process; its death firing onServiceDisconnected
    // is the expected success path, not an error (posted success reply may run after it).
    @Volatile private var grantDestroyRequested: Boolean = false

    private val permissionListener = object : Shizuku.OnRequestPermissionResultListener {
        override fun onRequestPermissionResult(requestCode: Int, grantResult: Int) {
            if (requestCode != REQUEST_SHIZUKU) return
            val pending = pendingPermissionResult ?: return
            pendingPermissionResult = null
            pending.success(grantResult == PackageManager.PERMISSION_GRANTED)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try { Shizuku.addRequestPermissionResultListener(permissionListener) } catch (e: Exception) { /* binder may be absent */ }
        // Auto-resume full mode after reboot / process death, if we still may write settings.
        try {
            if (RotationModeController.currentMode(this) == RotationModeController.MODE_FULL &&
                RotationModeController.hasWriteAccess(this)
            ) {
                RotationModeController.applyMode(this, RotationModeController.MODE_FULL)
            }
        } catch (e: Exception) { /* best effort */ }
    }

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        val channel = MethodChannel(flutterEngine.dartExecutor.binaryMessenger, CHANNEL)
        channel.setMethodCallHandler { call, result ->
            when (call.method) {
                "getStatus" -> result.success(buildStatus())
                "requestShizukuPermission" -> requestShizukuPermission(result)
                "grantViaShizuku" -> grantViaShizuku(result)
                "openWriteSettings" -> { openWriteSettings(); result.success(true) }
                "startRotationService" -> {
                    val ok = RotationModeController.applyMode(this, RotationModeController.MODE_FULL)
                    requestTileListeningState()
                    result.success(ok)
                }
                "stopRotationService" -> {
                    val ok = RotationModeController.applyMode(this, RotationModeController.MODE_ROTATE)
                    requestTileListeningState()
                    result.success(ok)
                }
                else -> result.notImplemented()
            }
        }
    }

    override fun onDestroy() {
        try { Shizuku.removeRequestPermissionResultListener(permissionListener) } catch (e: Exception) { /* ignore */ }
        pendingPermissionResult?.error("ACTIVITY_DESTROYED", "Activity destroyed while waiting for Shizuku permission", null)
        pendingPermissionResult = null
        grantConnection?.let { unbindGrant(it) }
        grantConnection = null
        if (!grantReplied) {
            grantReplied = true
            grantResult?.error("ACTIVITY_DESTROYED", "Activity destroyed during grant", null)
        }
        grantResult = null
        super.onDestroy()
    }

    private fun requestTileListeningState() {
        try {
            TileService.requestListeningState(this, ComponentName(this, RotationTileService::class.java))
        } catch (e: Exception) { /* tile may not be added yet */ }
    }

    private fun isShizukuRunning(): Boolean = try { Shizuku.pingBinder() } catch (e: Throwable) { false }

    private fun shizukuPermissionState(running: Boolean): String {
        if (!running) return "unknown"
        return try {
            when (Shizuku.checkSelfPermission()) {
                PackageManager.PERMISSION_GRANTED -> "granted"
                PackageManager.PERMISSION_DENIED -> "denied"
                else -> "unknown"
            }
        } catch (e: Throwable) { "unknown" }
    }

    private fun isWriteSettingsGranted(): Boolean = Settings.System.canWrite(this)

    private fun buildStatus(): Map<String, Any?> {
        val prefs = RotationModeController.prefs(this)
        val canWrite = isWriteSettingsGranted()
        val running = if (canWrite) false else isShizukuRunning()
        val metrics = resources.displayMetrics
        return mapOf(
            "shizukuRunning" to running,
            "shizukuPermission" to shizukuPermissionState(running),
            "canWriteSettings" to canWrite,
            "accelerometerRotation" to try {
                Settings.System.getInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1)
            } catch (e: Exception) { 1 },
            "userRotation" to try {
                Settings.System.getInt(contentResolver, Settings.System.USER_ROTATION, 0)
            } catch (e: Exception) { 0 },
            "enabled" to prefs.getBoolean("enabled", false),
            "serviceRunning" to RotationService.isRunning,
            "model" to Build.MODEL,
            "brand" to Build.BRAND,
            "androidVersion" to (Build.VERSION.RELEASE ?: ""),
            "sdkInt" to Build.VERSION.SDK_INT,
            "likelyPortraitNatural" to (metrics.widthPixels < metrics.heightPixels),
            "tileMode" to RotationModeController.currentMode(this),
            "displayRotation" to (try { display?.rotation ?: 0 } catch (e: Exception) { 0 })
        )
    }

    private fun requestShizukuPermission(result: MethodChannel.Result) {
        if (!isShizukuRunning()) {
            result.error("SHIZUKU_NOT_RUNNING", "Shizuku is not running", null)
            return
        }
        try {
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                result.success(true)
                return
            }
        } catch (e: Throwable) {
            result.error("SHIZUKU_NOT_RUNNING", "Shizuku binder unavailable", null)
            return
        }
        if (pendingPermissionResult != null) {
            result.error("ALREADY_PENDING", "A Shizuku permission request is already in flight", null)
            return
        }
        pendingPermissionResult = result
        try {
            Shizuku.requestPermission(REQUEST_SHIZUKU)
        } catch (e: Exception) {
            pendingPermissionResult = null
            result.error("SHIZUKU_NOT_RUNNING", e.message, null)
        }
    }

    private fun grantViaShizuku(result: MethodChannel.Result) {
        if (!isShizukuRunning()) {
            result.error("SHIZUKU_NOT_RUNNING", "Shizuku is not running", null)
            return
        }
        val granted = try { Shizuku.checkSelfPermission() } catch (e: Throwable) { PackageManager.PERMISSION_DENIED }
        if (granted != PackageManager.PERMISSION_GRANTED) {
            result.error("SHIZUKU_PERMISSION_DENIED", "Shizuku permission not granted", null)
            return
        }
        grantResult = result
        grantReplied = false
        grantDestroyRequested = false
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                // Binder IPC waits on a background thread; only the reply goes to the UI thread.
                Thread {
                    var raw = ""
                    var failure: Exception? = null
                    var service: IPrivilegedGrantService? = null
                    try {
                        service = IPrivilegedGrantService.Stub.asInterface(binder)
                        raw = service.grantWriteSettings(packageName)
                    } catch (e: Exception) {
                        failure = e
                    } finally {
                        // Always destroy: the helper must never leak, and its exit is expected.
                        grantDestroyRequested = true
                        try { service?.destroy() } catch (e: Exception) { /* user service process exits here */ }
                    }
                    unbindGrant(this)
                    val e = failure
                    if (e != null) {
                        replyGrantError("GRANT_FAILED", e.message ?: "grant failed")
                        return@Thread
                    }
                    if (!isWriteSettingsGranted()) {
                        replyGrantError("GRANT_FAILED", "WRITE_SETTINGS not granted after appops: $raw")
                        return@Thread
                    }
                    runOnUiThread {
                        if (!grantReplied) {
                            grantReplied = true
                            grantResult?.success(mapOf("raw" to raw, "grantedNow" to true))
                            grantResult = null
                        }
                    }
                }.start()
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                unbindGrant(this)
                // destroy() intentionally exits the helper; that disconnect is success
                // in flight (posted reply still pending), not a failure to report.
                if (!grantDestroyRequested) {
                    replyGrantError("SERVICE_DISCONNECTED", "Privileged service disconnected")
                }
            }
        }
        grantConnection = connection
        try {
            // processNameSuffix is required (bindUserService rejects null); debuggable mirrors BuildConfig.DEBUG.
            val args = Shizuku.UserServiceArgs(
                ComponentName(packageName, PrivilegedService::class.java.name)
            )
                .processNameSuffix("privileged")
                .debuggable((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0)
            grantArgs = args
            Shizuku.bindUserService(args, connection)
        } catch (e: Exception) {
            grantConnection = null
            replyGrantError("GRANT_FAILED", e.message ?: "bind failed")
        }
    }

    private fun replyGrantError(code: String, message: String) {
        runOnUiThread {
            if (!grantReplied) {
                grantReplied = true
                grantResult?.error(code, message, null)
                grantResult = null
            }
        }
    }

    private fun unbindGrant(connection: ServiceConnection) {
        val args = grantArgs
        if (args != null) {
            try {
                Shizuku.unbindUserService(args, connection, false)
            } catch (e: Exception) {
                try { unbindService(connection) } catch (e2: Exception) { /* already unbound */ }
            }
        } else {
            try { unbindService(connection) } catch (e: Exception) { /* already unbound */ }
        }
        if (grantConnection === connection) grantConnection = null
        grantArgs = null
    }

    private fun openWriteSettings() {
        try {
            startActivity(
                Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + packageName))
            )
        } catch (e: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS))
            } catch (e2: Exception) { /* nothing else to do; Dart refreshes status */ }
        }
    }

    companion object {
        private const val CHANNEL = "rotation180/shizuku"
        private const val REQUEST_SHIZUKU = 1001
    }
}