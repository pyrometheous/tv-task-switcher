package com.recents.switcher.util

import android.app.Application
import com.recents.switcher.repository.PreferencesRepository
import com.recents.switcher.repository.RecentAppsRepository
import com.recents.switcher.system.ActivityManagerTaskSource
import com.recents.switcher.system.AppLauncher
import com.recents.switcher.system.IconLoader
import com.recents.switcher.system.PackageManagerTaskSource
import com.recents.switcher.system.TaskTerminator
import com.recents.switcher.system.UsageStatsTaskSource

/**
 * Application entry point acting as a minimal manual service locator. There
 * is no dependency-injection framework here (Hilt was intentionally
 * avoided per the project's low-footprint goals) - every dependency is a
 * plain constructor call, wired up once here and handed to ViewModels via
 * [com.recents.switcher.ui.ViewModelFactory].
 */
class RecentsApplication : Application() {

    lateinit var iconLoader: IconLoader
        private set
    lateinit var preferencesRepository: PreferencesRepository
        private set
    lateinit var recentAppsRepository: RecentAppsRepository
        private set
    lateinit var appLauncher: AppLauncher
        private set
    lateinit var taskTerminator: TaskTerminator
        private set
    lateinit var usageStatsTaskSource: UsageStatsTaskSource
        private set

    override fun onCreate() {
        super.onCreate()
        iconLoader = IconLoader(this)
        preferencesRepository = PreferencesRepository(this)
        appLauncher = AppLauncher(this)
        taskTerminator = TaskTerminator(this)
        usageStatsTaskSource = UsageStatsTaskSource(this)
        recentAppsRepository = RecentAppsRepository(
            activityManagerSource = ActivityManagerTaskSource(this),
            usageStatsSource = usageStatsTaskSource,
            packageManagerSource = PackageManagerTaskSource(this),
            preferencesRepository = preferencesRepository,
            packageManager = packageManager,
            selfPackageName = packageName,
            imeManager = getSystemService(android.view.inputmethod.InputMethodManager::class.java),
            accessibilityManager = getSystemService(android.view.accessibility.AccessibilityManager::class.java),
        )
    }
}
