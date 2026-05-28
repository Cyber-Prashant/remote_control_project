package com.cybercore.remotecontrol.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.cybercore.remotecontrol.utils.AppListManager
import com.cybercore.remotecontrol.utils.ProtectedAppsRepository

class ProtectedAppsViewModelFactory(
    private val appListManager: AppListManager,
    private val repository: ProtectedAppsRepository
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(ProtectedAppsViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return ProtectedAppsViewModel(appListManager, repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
