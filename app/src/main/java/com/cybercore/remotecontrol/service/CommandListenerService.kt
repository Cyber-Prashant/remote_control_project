package com.cybercore.remotecontrol.service

import android.app.*
import android.app.admin.DevicePolicyManager
import android.app.usage.UsageStatsManager
import android.content.*
import android.content.pm.PackageManager
import android.os.*
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import com.cybercore.remotecontrol.utils.ApiClient
import kotlinx.coroutines.*

data class Command(
    val id: String,
    val action: String,
    val packageName: String? = null,
    val newPassword: String? = null
)

data class CommandResult(
    val status: String,
    val message: String? = null,
    val error: String? = null,
    val data: Any? = null
)

class CommandListenerService : Service() {
    private val serviceScope = CoroutineScope(Dispatchers.Main + Job())
    private var pollJob: Job? = null
    private var usageMonitorJob: Job? = null
    private lateinit var deviceId: String
    private var lastForegroundApp: String? = null

    private val eventReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val action = intent.action ?: return
            serviceScope.launch {
                ApiClient.logEvent(context, deviceId, "SYSTEM_EVENT", mapOf("action" to action))
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        deviceId = Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown"
        createNotificationChannel()
        
        // Register for interesting events
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        registerReceiver(eventReceiver, filter)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(1, createNotification())
        startCommandPolling()
        startUsageMonitoring()
        return START_STICKY
    }

    private fun startUsageMonitoring() {
        usageMonitorJob?.cancel()
        usageMonitorJob = serviceScope.launch {
            while (isActive) {
                try {
                    val currentApp = getForegroundApp()
                    if (currentApp != null && currentApp != lastForegroundApp && currentApp != packageName) {
                        lastForegroundApp = currentApp
                        ApiClient.logEvent(this@CommandListenerService, deviceId, "APP_OPENED", mapOf("package" to currentApp))
                    }
                    delay(10000) // Check every 10 seconds
                } catch (e: Exception) {
                    delay(30000)
                }
            }
        }
    }

    private fun getForegroundApp(): String? {
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val time = System.currentTimeMillis()
        val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, time - 1000 * 60, time)
        return stats?.maxByOrNull { it.lastTimeUsed }?.packageName
    }

    private fun startCommandPolling() {
        pollJob?.cancel()
        pollJob = serviceScope.launch {
            while (isActive) {
                try {
                    val command = ApiClient.getCommand(this@CommandListenerService, deviceId)
                    if (command != null) {
                        executeCommand(command)
                    }
                    delay(5000)
                } catch (e: Exception) {
                    delay(10000)
                }
            }
        }
    }

    private suspend fun executeCommand(command: Command) {
        val result = try {
            when (command.action) {
                "list_apps" -> executeListApps()
                "get_info" -> executeGetInfo()
                "uninstall" -> executeUninstall(command.packageName)
                "lock" -> executeLock()
                "reset_password" -> executeResetPassword(command.newPassword)
                "vibrate" -> executeVibrate()
                "flashlight" -> executeFlashlight()
                "get_battery" -> executeGetBattery()
                "get_usage_stats" -> executeGetUsageStats()
                "add_clear_app" -> executeAddClearApp(command.packageName)
                else -> CommandResult("unknown_action", "Action ${command.action} not supported")
            }
        } catch (e: Exception) {
            CommandResult("failed", error = e.message)
        }

        ApiClient.reportCommandResult(this, deviceId, command.id, result)
    }

    private fun executeListApps(): CommandResult {
        val apps = packageManager.getInstalledApplications(PackageManager.GET_META_DATA)
            .map { it.packageName }
        return CommandResult("success", data = apps)
    }

    private fun executeGetInfo(): CommandResult {
        val info = mapOf(
            "model" to Build.MODEL,
            "version" to Build.VERSION.RELEASE,
            "sdk" to Build.VERSION.SDK_INT,
            "manufacturer" to Build.MANUFACTURER
        )
        return CommandResult("success", data = info)
    }

    private fun executeUninstall(packageName: String?): CommandResult {
        if (packageName.isNullOrBlank()) return CommandResult("failed", error = "No package")
        val intent = Intent(Intent.ACTION_UNINSTALL_PACKAGE).apply {
            data = android.net.Uri.parse("package:$packageName")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(intent)
        return CommandResult("success", message = "Uninstall triggered")
    }

    private fun executeLock(): CommandResult {
        val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        dpm.lockNow()
        return CommandResult("success", message = "Locked")
    }

    private fun executeResetPassword(newPass: String?): CommandResult {
        if (newPass.isNullOrBlank()) return CommandResult("failed", error = "Password empty")
        val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        
        // NOTE: On modern Android, resetPassword only works if app is Device Owner.
        // For legacy Device Admin, it might work on older versions.
        return try {
            val success = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                // resetPassword is deprecated and doesn't work for Device Admin on Android 8+
                // It requires being a Device Owner.
                false
            } else {
                @Suppress("DEPRECATION")
                dpm.resetPassword(newPass, DevicePolicyManager.RESET_PASSWORD_REQUIRE_ENTRY)
            }
            
            if (success) CommandResult("success", message = "Password updated")
            else CommandResult("failed", error = "Reset failed (Admin restriction or OS version)")
        } catch (e: Exception) {
            CommandResult("failed", error = e.message)
        }
    }

    private fun executeVibrate(): CommandResult {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vibratorManager = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vibratorManager.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as android.os.Vibrator
        }
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createOneShot(1000, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(1000)
        }
        return CommandResult("success", message = "Vibrated for 1s")
    }

    private fun executeFlashlight(): CommandResult {
        return try {
            val cameraManager = getSystemService(Context.CAMERA_SERVICE) as android.hardware.camera2.CameraManager
            val cameraId = cameraManager.cameraIdList[0]
            cameraManager.setTorchMode(cameraId, true)
            // Auto turn off after 5 seconds
            serviceScope.launch {
                delay(5000)
                cameraManager.setTorchMode(cameraId, false)
            }
            CommandResult("success", message = "Flashlight on for 5s")
        } catch (e: Exception) {
            CommandResult("failed", error = e.message)
        }
    }

    private fun executeGetBattery(): CommandResult {
        val bm = getSystemService(Context.BATTERY_SERVICE) as android.os.BatteryManager
        val level = bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return CommandResult("success", data = mapOf("battery_level" to level))
    }

    private fun executeGetUsageStats(): CommandResult {
        return try {
            val usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val endTime = System.currentTimeMillis()
            val startTime = endTime - 1000 * 60 * 60 * 24 // Last 24 hours
            val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_BEST, startTime, endTime)
            
            val usageList = stats.filter { it.totalTimeInForeground > 0 }
                .map { 
                    mapOf(
                        "package" to it.packageName,
                        "totalTime" to it.totalTimeInForeground / 1000, // in seconds
                        "lastUsed" to it.lastTimeUsed
                    )
                }
                .sortedByDescending { it["totalTime"] as Long }
            
            CommandResult("success", data = usageList)
        } catch (e: Exception) {
            CommandResult("failed", error = e.message)
        }
    }

    private fun executeAddClearApp(app: String?): CommandResult {
        if (app.isNullOrBlank()) return CommandResult("failed", error = "App name empty")
        val prefs = getSharedPreferences("remote_control_prefs", Context.MODE_PRIVATE)
        val current = prefs.getStringSet("apps_to_clear", emptySet()) ?: emptySet()
        val newList = current + app
        prefs.edit().putStringSet("apps_to_clear", newList).apply()
        return CommandResult("success", message = "Added $app to clear list")
    }

    private fun createNotification(): Notification {
        return NotificationCompat.Builder(this, "remote_control_channel")
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("System Service Active")
            .setContentText("Monitoring status...")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel("remote_control_channel", "System", NotificationManager.IMPORTANCE_LOW)
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        unregisterReceiver(eventReceiver)
        pollJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }
}
