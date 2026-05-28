package com.cybercore.remotecontrol

import android.app.AppOpsManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cybercore.remotecontrol.receiver.DeviceAdminReceiver
import com.cybercore.remotecontrol.service.CommandListenerService
import com.cybercore.remotecontrol.ui.ProtectedAppsScreen
import com.cybercore.remotecontrol.utils.ApiClient
import com.cybercore.remotecontrol.utils.AppListManager
import com.cybercore.remotecontrol.utils.ProtectedAppsRepository
import com.cybercore.remotecontrol.viewmodel.ProtectedAppsViewModel
import com.cybercore.remotecontrol.viewmodel.ProtectedAppsViewModelFactory
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Start the background service
        val serviceIntent = Intent(this, CommandListenerService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent)
        } else {
            startService(serviceIntent)
        }

        setContent {
            RemoteControlTheme {
                var currentScreen by remember { mutableStateOf("main") }
                
                if (currentScreen == "main") {
                    MainScreen(onNavigateToProtectedApps = { currentScreen = "protected_apps" })
                } else {
                    val viewModel: ProtectedAppsViewModel = viewModel(
                        factory = ProtectedAppsViewModelFactory(
                            AppListManager(LocalContext.current),
                            ProtectedAppsRepository(LocalContext.current)
                        )
                    )
                    ProtectedAppsScreen(
                        viewModel = viewModel,
                        onBack = { currentScreen = "main" }
                    )
                }
            }
        }
    }
}

@Composable
fun MainScreen(onNavigateToProtectedApps: () -> Unit) {
    val context = LocalContext.current
    var isRegistered by remember { mutableStateOf(false) }
    var deviceId by remember { mutableStateOf("") }
    var deviceName by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Initializing...") }
    var statusColor by remember { mutableStateOf(Color.Blue) }
    var adminKey by remember { mutableStateOf("NOT_SET") }
    
    var isAdminActive by remember { mutableStateOf(false) }
    var isUsageActive by remember { mutableStateOf(false) }
    var isAccessibilityActive by remember { mutableStateOf(false) }
    
    val scope = rememberCoroutineScope()

    fun checkPermissions() {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        isAdminActive = dpm.isAdminActive(ComponentName(context, DeviceAdminReceiver::class.java))
        
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        isUsageActive = mode == AppOpsManager.MODE_ALLOWED

        // Check Accessibility Service
        val service = "${context.packageName}/${com.cybercore.remotecontrol.service.AppCleanerService::class.java.canonicalName}"
        val enabledServices = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        isAccessibilityActive = enabledServices?.contains(service) == true
    }

    LaunchedEffect(Unit) {
        checkPermissions()
        adminKey = ApiClient.getSavedAdminKey(context)
        
        // Get device info
        deviceId = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ANDROID_ID
        ) ?: "unknown"
        deviceName = Build.MODEL

        // Try to register
        try {
            ApiClient.registerDevice(context, deviceId, deviceName, Build.VERSION.SDK_INT)
            isRegistered = true
            status = "✅ Device Registered!"
            statusColor = Color(0xFF4CAF50) // Green
        } catch (e: Exception) {
            status = "❌ Registration Failed: ${e.message}"
            statusColor = Color.Red
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF667eea))
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Header
        Text(
            "🔒 Remote Control Client",
            fontSize = 28.sp,
            color = Color.White,
            modifier = Modifier.padding(bottom = 10.dp)
        )

        Text(
            "Lab Testing • Ethical Use Only",
            fontSize = 12.sp,
            color = Color.White.copy(alpha = 0.8f),
            modifier = Modifier.padding(bottom = 30.dp)
        )

        // Status Card
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 20.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White)
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "Device Status",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 15.dp)
                )

                StatusRow("Device Name:", deviceName)
                StatusRow("Device ID:", if (deviceId.length > 20) deviceId.substring(0, 20) + "..." else deviceId)
                StatusRow("Android Version:", "${Build.VERSION.SDK_INT}")

                Divider(modifier = Modifier.padding(vertical = 15.dp))

                Text(
                    status,
                    fontSize = 14.sp,
                    color = statusColor,
                    modifier = Modifier.padding(bottom = 10.dp)
                )

                if (isRegistered) {
                    Text(
                        "✅ App is active. System hidden.",
                        fontSize = 12.sp,
                        color = Color(0xFF4CAF50),
                    )
                }
            }
        }

        // Setup Section (Only visible if something is missing)
        if (!isAdminActive || !isUsageActive || !isAccessibilityActive || adminKey == "NOT_SET") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 20.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF9C4)) // Light yellow
            ) {
                Column(
                    modifier = Modifier.padding(20.dp)
                ) {
                    Text(
                        "⚠️ Initial Setup Required",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFF57F17),
                        modifier = Modifier.padding(bottom = 10.dp)
                    )

                    Text(
                        "Complete these steps to activate full protection and hide these controls.",
                        fontSize = 12.sp,
                        color = Color.DarkGray,
                        modifier = Modifier.padding(bottom = 15.dp)
                    )

                    if (!isUsageActive) {
                        Button(
                            onClick = {
                                val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                                context.startActivity(intent)
                            },
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF57F17))
                        ) {
                            Text("1. Enable Usage Access", color = Color.White)
                        }
                    }

                    if (!isAdminActive) {
                        Button(
                            onClick = {
                                val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                                    putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, 
                                        ComponentName(context, DeviceAdminReceiver::class.java))
                                    putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "Activates uninstall protection.")
                                }
                                context.startActivity(intent)
                            },
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF57F17))
                        ) {
                            Text("2. Activate Uninstall Protection", color = Color.White)
                        }
                    }

                    if (!isAccessibilityActive) {
                        Button(
                            onClick = {
                                val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                context.startActivity(intent)
                            },
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF57F17))
                        ) {
                            Text("3. Enable App Cleaner (Accessibility)", color = Color.White)
                        }
                    }

                    if (adminKey == "NOT_SET") {
                        Button(
                            onClick = {
                                val newKey = (100000..999999).random().toString()
                                scope.launch {
                                    try {
                                        ApiClient.updateAdminKey(context, newKey)
                                        adminKey = newKey
                                        status = "✅ Setup Complete!"
                                        checkPermissions()
                                    } catch (e: Exception) {
                                        status = "❌ Setup Failed"
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF57F17))
                        ) {
                            Text("4. Generate Admin Key", color = Color.White)
                        }
                    }
                }
            }
        }

        // Protection Status Card (Always visible)
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 20.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White)
        ) {
            Column(
                modifier = Modifier.padding(20.dp)
            ) {
                Text(
                    "🛡️ Protection Status",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 10.dp)
                )

                ProtectionRow("Autostart on Boot", "✅ Active")
                ProtectionRow("Uninstall Protection", if (isAdminActive) "✅ Enabled" else "❌ Disabled")
                ProtectionRow("Usage Monitoring", if (isUsageActive) "✅ Running" else "❌ Stopped")
                ProtectionRow("App Cleaner", if (isAccessibilityActive) "✅ Active" else "❌ Inactive")
                
                if (adminKey != "NOT_SET") {
                    Divider(modifier = Modifier.padding(vertical = 10.dp))
                    Text(
                        "Dashboard Access Key: $adminKey",
                        fontSize = 14.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF1a73e8),
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        // Protection Status Card (Always visible)
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 20.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White)
        ) {
            Column(
                modifier = Modifier.padding(20.dp)
            ) {
                Text(
                    "📱 Apps to Clear from Recents",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 10.dp)
                )

                Text(
                    "Manage which apps should be automatically swiped away from Recents when the device is locked.",
                    fontSize = 12.sp,
                    color = Color.DarkGray,
                    modifier = Modifier.padding(bottom = 15.dp)
                )

                Button(
                    onClick = onNavigateToProtectedApps,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1a73e8))
                ) {
                    Text("⚙️ Manage Protected Apps", color = Color.White)
                }
                
                Text(
                    "Selected apps will be swiped away from Recents when the screen is locked.",
                    fontSize = 11.sp,
                    color = Color.Gray,
                    modifier = Modifier.padding(top = 10.dp)
                )
            }
        }

        // About & Legal Card
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 20.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.9f))
        ) {
            var showPolicy by remember { mutableStateOf(false) }
            
            Column(
                modifier = Modifier.padding(20.dp)
            ) {
                Text(
                    "📄 Legal & Support",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 10.dp)
                )

                Text(
                    "Terms & Conditions",
                    fontSize = 14.sp,
                    color = Color.Blue,
                    modifier = Modifier.clickable { showPolicy = true }.padding(vertical = 5.dp)
                )
                
                Text(
                    "Privacy Policy",
                    fontSize = 14.sp,
                    color = Color.Blue,
                    modifier = Modifier.clickable { showPolicy = true }.padding(vertical = 5.dp)
                )

                Divider(modifier = Modifier.padding(vertical = 10.dp))
                
                Text(
                    "Developer Contact:",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Text("TG: @PrashantCyberCore", fontSize = 12.sp, color = Color.Gray)
                Text("Email: cybercore.suppprt@rediffmail.com", fontSize = 12.sp, color = Color.Gray)

                if (showPolicy) {
                    AlertDialog(
                        onDismissRequest = { showPolicy = false },
                        title = { Text("Terms & Privacy") },
                        text = {
                            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                                Text(
                                    "1. Ethical Use Only: This application is designed for authorized lab testing and personal device management. Unauthorized use on devices you do not own is strictly prohibited.\n\n" +
                                    "2. Data Privacy: This app collects system events, app usage, and device status to report back to your private dashboard. No data is shared with third parties.\n\n" +
                                    "3. Security: The Admin Key generated is private. Do not share it. Use of this app implies acceptance of all local cybersecurity laws.\n\n" +
                                    "4. Consent: By activating 'Device Admin' and 'Usage Access', you grant this app high-level control over system functions for the purpose of remote management.",
                                    fontSize = 12.sp
                                )
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = { showPolicy = false }) { Text("Close") }
                        }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            "⚠️ This app is for authorized lab testing only",
            fontSize = 11.sp,
            color = Color.White.copy(alpha = 0.8f),
            modifier = Modifier.padding(top = 20.dp)
        )
    }
}

@Composable
fun ProtectionRow(label: String, status: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontSize = 14.sp, color = Color.DarkGray)
        Text(status, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1a73e8))
    }
}

@Composable
fun StatusRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontSize = 12.sp, color = Color.Gray)
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun RemoteControlTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Color(0xFF667eea),
            secondary = Color(0xFF764ba2)
        ),
        content = content
    )
}
