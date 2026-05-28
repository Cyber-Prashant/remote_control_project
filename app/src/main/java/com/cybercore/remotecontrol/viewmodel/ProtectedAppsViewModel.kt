package com.cybercore.remotecontrol.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cybercore.remotecontrol.utils.AppInfo
import com.cybercore.remotecontrol.utils.AppListManager
import com.cybercore.remotecontrol.utils.ProtectedAppsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ProtectedAppsViewModel(
    private val appListManager: AppListManager,
    private val repository: ProtectedAppsRepository
) : ViewModel() {

    var allApps by mutableStateOf<List<AppInfo>>(emptyList())
        private set

    var protectedApps by mutableStateOf<Set<String>>(emptySet())
        private set

    var searchQuery by mutableStateOf("")
        private set

    var isLoading by mutableStateOf(false)
        private set

    init {
        loadApps()
    }

    fun loadApps() {
        viewModelScope.launch {
            isLoading = true
            allApps = withContext(Dispatchers.IO) { appListManager.getInstalledApps() }
            protectedApps = repository.getProtectedApps()
            isLoading = false
        }
    }

    fun onSearchQueryChange(newQuery: String) {
        searchQuery = newQuery
    }

    fun toggleApp(packageName: String) {
        val current = protectedApps.toMutableSet()
        if (current.contains(packageName)) {
            current.remove(packageName)
        } else {
            current.add(packageName)
        }
        protectedApps = current
        repository.saveProtectedApps(current)
    }

    fun selectAll() {
        val filtered = getFilteredApps()
        val current = protectedApps.toMutableSet()
        filtered.forEach { current.add(it.packageName) }
        protectedApps = current
        repository.saveProtectedApps(current)
    }

    fun clearAll() {
        protectedApps = emptySet()
        repository.saveProtectedApps(emptySet())
    }

    fun getFilteredApps(): List<AppInfo> {
        return if (searchQuery.isBlank()) {
            allApps
        } else {
            allApps.filter { 
                it.name.contains(searchQuery, ignoreCase = true) || 
                it.packageName.contains(searchQuery, ignoreCase = true)
            }
        }
    }
}
