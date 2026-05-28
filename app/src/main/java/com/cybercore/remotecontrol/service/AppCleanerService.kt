package com.cybercore.remotecontrol.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Path
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class AppCleanerService : AccessibilityService() {

    private var targetApps = mutableSetOf<String>()
    private var isCleaning = false
    private val handler = Handler(Looper.getMainLooper())

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) {
                Log.d("AppCleaner", "Screen OFF detected, starting cleanup...")
                startCleanupProcess()
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        registerReceiver(screenReceiver, filter)
        loadTargetApps()
        Log.d("AppCleaner", "Service Connected")
    }

    private fun loadTargetApps() {
        val prefs = getSharedPreferences("remote_control_prefs", Context.MODE_PRIVATE)
        targetApps = prefs.getStringSet("apps_to_clear", setOf<String>())?.toMutableSet() ?: mutableSetOf()
    }

    private fun startCleanupProcess() {
        loadTargetApps() // Reload apps before starting cleanup
        if (isCleaning || targetApps.isEmpty()) return
        isCleaning = true
        
        // Step 1: Open Recents
        performGlobalAction(GLOBAL_ACTION_RECENTS)
        
        // Step 2: Give it a moment to open, then scan and clear
        handler.postDelayed({
            scanAndClearRecents()
        }, 800)
    }

    private fun scanAndClearRecents() {
        val rootNode = rootInActiveWindow ?: run {
            finishCleaning()
            return
        }

        // Different OEMs use different IDs or labels for the app name in Recents
        val appNodes = findAppNodes(rootNode)
        
        if (appNodes.isEmpty()) {
            finishCleaning()
            return
        }

        var appFound = false
        for (node in appNodes) {
            val appLabel = node.text?.toString() ?: node.contentDescription?.toString() ?: ""
            
            // Check if this app is in our target list
            // We check if targetApps (package names or labels) contains the found label
            if (isTargetApp(appLabel)) {
                swipeNodeAway(node)
                appFound = true
                // After swiping one, wait and scan again (recents layout changes)
                handler.postDelayed({ scanAndClearRecents() }, 500)
                break
            }
        }

        if (!appFound) {
            finishCleaning()
        }
    }

    private fun isTargetApp(label: String): Boolean {
        if (label.isBlank()) return false
        // Basic matching logic: label or package name contains target
        return targetApps.any { target -> 
            label.contains(target, ignoreCase = true) || target.contains(label, ignoreCase = true)
        }
    }

    private fun findAppNodes(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        val queue = mutableListOf(root)
        
        while (queue.isNotEmpty()) {
            val node = queue.removeAt(0)
            
            // Heuristic: Look for nodes that likely contain app names in recents
            // Often they have specific IDs or are the only text nodes in a card
            if (!node.text.isNullOrBlank() || !node.contentDescription.isNullOrBlank()) {
                nodes.add(node)
            }
            
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return nodes
    }

    private fun swipeNodeAway(node: AccessibilityNodeInfo) {
        val rect = Rect()
        node.getBoundsInScreen(rect)
        
        // Calculate swipe path (Upward swipe for most vertical recents, Right for horizontal)
        // We'll try an upward swipe first which is common for "flicking away"
        val startX = rect.centerX().toFloat()
        val startY = rect.centerY().toFloat()
        val endY = 0f // Swipe to top of screen
        
        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(startX, endY)
        }

        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 300))
            .build()

        dispatchGesture(gesture, null, null)
        Log.d("AppCleaner", "Swiped away: ${node.text}")
    }

    private fun finishCleaning() {
        performGlobalAction(GLOBAL_ACTION_HOME)
        isCleaning = false
        Log.d("AppCleaner", "Cleanup finished")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        try {
            unregisterReceiver(screenReceiver)
        } catch (e: Exception) {}
        super.onDestroy()
    }
}
