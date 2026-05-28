package com.cybercore.remotecontrol.utils

import android.content.Context
import android.content.SharedPreferences

class ProtectedAppsRepository(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("remote_control_prefs", Context.MODE_PRIVATE)
    private val KEY_PROTECTED_APPS = "apps_to_clear"

    fun getProtectedApps(): Set<String> {
        return prefs.getStringSet(KEY_PROTECTED_APPS, emptySet()) ?: emptySet()
    }

    fun saveProtectedApps(apps: Set<String>) {
        prefs.edit().putStringSet(KEY_PROTECTED_APPS, apps).apply()
    }

    fun addApp(packageName: String) {
        val current = getProtectedApps().toMutableSet()
        current.add(packageName)
        saveProtectedApps(current)
    }

    fun removeApp(packageName: String) {
        val current = getProtectedApps().toMutableSet()
        current.remove(packageName)
        saveProtectedApps(current)
    }
}
