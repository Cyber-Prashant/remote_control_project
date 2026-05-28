package com.cybercore.remotecontrol.receiver

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import com.cybercore.remotecontrol.utils.ApiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class DeviceAdminReceiver : DeviceAdminReceiver() {
    private val scope = CoroutineScope(Dispatchers.IO)

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        val deviceId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        scope.launch {
            ApiClient.logEvent(context, deviceId, "ADMIN_ENABLED", mapOf("message" to "Uninstall protection activated"))
        }
        Toast.makeText(context, "🛡️ Uninstall Protection Active", Toast.LENGTH_SHORT).show()
    }

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        val deviceId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        scope.launch {
            ApiClient.logEvent(context, deviceId, "ADMIN_DISABLED", mapOf("warning" to "Uninstall protection deactivated"))
        }
        Toast.makeText(context, "⚠️ Uninstall Protection Disabled", Toast.LENGTH_SHORT).show()
    }

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        // This message is shown to the user when they try to deactivate Device Admin
        return "Warning: Deactivating this will remove remote lock and uninstall protection features."
    }
}
