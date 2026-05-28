package com.cybercore.remotecontrol.utils

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable

data class AppInfo(
    val name: String,
    val packageName: String,
    val icon: Drawable?,
    val isSystemApp: Boolean
)

class AppListManager(private val context: Context) {

    fun getInstalledApps(): List<AppInfo> {
        val pm = context.packageManager
        val packages = pm.getInstalledApplications(PackageManager.GET_META_DATA)
        val appList = mutableListOf<AppInfo>()

        for (app in packages) {
            // Filter out system apps that are usually critical
            val isSystem = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            
            // Allow some system apps but exclude core android and our own app
            if (app.packageName == context.packageName) continue
            if (app.packageName == "android" || app.packageName == "com.android.systemui") continue

            appList.add(
                AppInfo(
                    name = app.loadLabel(pm).toString(),
                    packageName = app.packageName,
                    icon = app.loadIcon(pm),
                    isSystemApp = isSystem
                )
            )
        }
        return appList.sortedBy { it.name.lowercase() }
    }
}
