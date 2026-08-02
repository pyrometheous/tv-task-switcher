package com.recents.switcher.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.recents.switcher.repository.PreferencesRepository
import com.recents.switcher.repository.RecentAppsRepository
import com.recents.switcher.system.AppLauncher
import com.recents.switcher.system.TaskTerminator
import com.recents.switcher.system.UsageStatsTaskSource

/**
 * Manual ViewModelProvider.Factory - constructor injection only, no DI
 * framework, per project constraints.
 */
class ViewModelFactory(
    private val recentAppsRepository: RecentAppsRepository,
    private val preferencesRepository: PreferencesRepository,
    private val appLauncher: AppLauncher,
    private val taskTerminator: TaskTerminator,
    private val usageStatsTaskSource: UsageStatsTaskSource,
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(RecentsViewModel::class.java)) {
            return RecentsViewModel(
                recentAppsRepository,
                preferencesRepository,
                appLauncher,
                taskTerminator,
                usageStatsTaskSource,
            ) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: $modelClass")
    }
}
