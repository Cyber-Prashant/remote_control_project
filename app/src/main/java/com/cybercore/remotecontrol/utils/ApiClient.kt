package com.cybercore.remotecontrol.utils

import android.content.Context
import com.google.gson.Gson
import com.cybercore.remotecontrol.service.Command
import com.cybercore.remotecontrol.service.CommandResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

object ApiClient {
    // SECURITY: Use a dedicated header key
    private const val DEVICE_KEY = "device-auth-key-456" 
    private const val BASE_URL = "https://unethnologic-superzealously-giavanna.ngrok-free.dev/api"
    
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .build()

    private val gson = Gson()
    private const val PREFS_NAME = "remote_control_prefs"
    private const val KEY_TOKEN = "permanent_token"
    private const val KEY_ADMIN_KEY = "saved_admin_key"

    private fun getPrefs(context: Context) = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getSavedAdminKey(context: Context): String {
        return getPrefs(context).getString(KEY_ADMIN_KEY, "NOT_SET") ?: "NOT_SET"
    }

    suspend fun registerDevice(context: Context, deviceId: String, deviceName: String, osVersion: Int) = withContext(Dispatchers.IO) {
        val json = gson.toJson(mapOf(
            "deviceId" to deviceId,
            "deviceName" to deviceName,
            "osVersion" to osVersion
        ))

        val request = Request.Builder()
            .url("$BASE_URL/register")
            .header("x-device-key", DEVICE_KEY)
            .post(json.toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(request).execute().use { response ->
            if (response.isSuccessful) {
                val body = response.body?.string()
                val result = gson.fromJson(body, Map::class.java)
                val token = result["token"] as? String
                if (token != null) {
                    getPrefs(context).edit().putString(KEY_TOKEN, token).apply()
                }
            } else {
                throw Exception("Auth failed: ${response.code}")
            }
        }
    }

    suspend fun getCommand(context: Context, deviceId: String): Command? = withContext(Dispatchers.IO) {
        val token = getPrefs(context).getString(KEY_TOKEN, "")
        
        val request = Request.Builder()
            .url("$BASE_URL/device/$deviceId/commands")
            .header("x-device-key", DEVICE_KEY)
            .header("Authorization", "Bearer $token")
            .get()
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@withContext null
            val json = response.body?.string() ?: return@withContext null
            val obj = gson.fromJson(json, Map::class.java)
            if (obj["status"] == "no_commands") return@withContext null
            
            gson.fromJson(json, Command::class.java)
        }
    }

    suspend fun reportCommandResult(context: Context, deviceId: String, commandId: String, result: CommandResult) = withContext(Dispatchers.IO) {
        val json = gson.toJson(result)
        val token = getPrefs(context).getString(KEY_TOKEN, "")

        val request = Request.Builder()
            .url("$BASE_URL/device/$deviceId/command/$commandId/result")
            .header("x-device-key", DEVICE_KEY)
            .header("Authorization", "Bearer $token")
            .post(json.toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(request).execute().close()
    }

    suspend fun logEvent(context: Context, deviceId: String, event: String, details: Map<String, Any> = emptyMap()) = withContext(Dispatchers.IO) {
        val token = getPrefs(context).getString(KEY_TOKEN, "")
        val json = gson.toJson(mapOf("event" to event, "details" to details))

        val request = Request.Builder()
            .url("$BASE_URL/device/$deviceId/event")
            .header("x-device-key", DEVICE_KEY)
            .header("Authorization", "Bearer $token")
            .post(json.toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(request).execute().close()
    }

    suspend fun updateAdminKey(context: Context, key: String) = withContext(Dispatchers.IO) {
        val json = gson.toJson(mapOf("newAdminKey" to key))

        val request = Request.Builder()
            .url("$BASE_URL/set-admin-key")
            .header("x-device-key", DEVICE_KEY)
            .post(json.toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw Exception("Failed to update admin key")
            getPrefs(context).edit().putString(KEY_ADMIN_KEY, key).apply()
        }
    }
}
