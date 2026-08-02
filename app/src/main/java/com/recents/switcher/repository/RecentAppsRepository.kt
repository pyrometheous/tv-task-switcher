package com.recents.switcher.repository

import android.content.Intent
import android.content.pm.PackageManager
import com.recents.switcher.model.AppInfo
import com.recents.switcher.model.TaskState
import com.recents.switcher.system.ActivityManagerTaskSource
import com.recents.switcher.system.ElevatedShell
import com.recents.switcher.system.PackageManagerTaskSource
import com.recents.switcher.system.RecentTaskSource
import com.recents.switcher.system.RootShell
import com.recents.switcher.system.ShizukuShell
import com.recents.switcher.system.TaskSourceResult
import com.recents.switcher.system.UsageStatsTaskSource
import com.recents.switcher.util.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Combines the prioritized recents data sources (ActivityManager ->
 * UsageStatsManager -> PackageManager) into the single, sorted, filtered
 * list the UI displays. All work here runs on a background dispatcher -
 * PackageManager/UsageStats queries and sorting are never done on the UI
 * thread.
 */
class RecentAppsRepository(
    private val activityManagerSource: ActivityManagerTaskSource,
    private val usageStatsSource: UsageStatsTaskSource,
    private val packageManagerSource: PackageManagerTaskSource,
    private val preferencesRepository: PreferencesRepository,
    private val packageManager: PackageManager,
    private val selfPackageName: String,
    private val imeManager: android.view.inputmethod.InputMethodManager? = null,
    private val accessibilityManager: android.view.accessibility.AccessibilityManager? = null,
) {

    /**
     * Fetches, merges and sorts the recents list for display.
     *
     * Sort order: pinned first, then by running priority, then by recency,
     * then alphabetically - matching the product spec exactly.
     */
    suspend fun loadRecentApps(): List<AppInfo> = withContext(Dispatchers.Default) {
        val settings = preferencesRepository.getSettings()
        val sources: List<RecentTaskSource> =
            listOf(activityManagerSource, usageStatsSource, packageManagerSource)

        var apps: List<AppInfo> = emptyList()
        for (source in sources) {
            when (val result = source.getRecentApps(settings.maxRecentApps * 2)) {
                is TaskSourceResult.Success -> {
                    Logger.d(TAG, "${source.name} produced ${result.apps.size} apps")
                    apps = result.apps
                }
                is TaskSourceResult.Empty -> Logger.d(TAG, "${source.name} was empty")
                is TaskSourceResult.Unavailable -> Logger.d(TAG, "${source.name} unavailable: ${result.reason}")
            }
            if (apps.isNotEmpty()) break
        }

        if (apps.isEmpty()) return@withContext emptyList()

        val runningPackages = getRealRunningPackages()
        val pinned = preferencesRepository.getPinnedPackages()
        val hidden = preferencesRepository.getHiddenPackages()
        val launcherPackages = if (settings.hideLauncher) defaultLauncherPackages() else emptySet()
        val recentlyClosed = preferencesRepository.getRecentlyClosedMap()
        val now = System.currentTimeMillis()

        val enriched = apps
            .asSequence()
            .filter { it.packageName != selfPackageName }
            .filter { it.packageName !in hidden }
            .filter { settings.hideLauncher.not() || it.packageName !in launcherPackages }
            .filter { app -> settings.showSystemApps || !app.isSystemApp || app.packageName in pinned }
            .filter { app -> !isSuppressedAsRecentlyClosed(app, recentlyClosed, now) }
            .map { app ->
                val isPinned = app.packageName in pinned
                val refinedState = when {
                    app.taskState == TaskState.FOREGROUND -> TaskState.FOREGROUND
                    app.packageName in runningPackages -> TaskState.BACKGROUND
                    app.lastUsedTime > 0 -> TaskState.CACHED
                    else -> app.taskState
                }
                app.copy(isPinned = isPinned, taskState = refinedState)
            }
            .sortedWith(sortComparator())
            .take(settings.maxRecentApps)
            .toList()

        enriched
    }

    /**
     * The real, currently-running package set, via whichever [ElevatedShell]
     * is available (`ps -A` can see every process system-wide once run with
     * shell/root privilege - confirmed on real hardware). Falls back to
     * [ActivityManagerTaskSource.getRunningPackages] (which, without
     * elevated access, normally only ever reports this app's own process on
     * modern Android) so the "Running" badge/sort still degrades gracefully
     * instead of crashing or throwing when neither Shizuku nor root is set up.
     */
    private suspend fun getRealRunningPackages(): Set<String> {
        for (shell in listOf(ShizukuShell, RootShell)) {
            if (!shell.isAvailable()) continue
            val output = shell.runForOutput("ps -A -o NAME") ?: continue
            val packages = output.lineSequence()
                .map { it.trim().substringBefore(':') }
                .filter { it.isNotEmpty() && it.contains('.') }
                .toSet()
            if (packages.isNotEmpty()) {
                Logger.d(TAG, "Real running packages via ${shell.name}: ${packages.size}")
                return packages
            }
        }
        return activityManagerSource.getRunningPackages()
    }

    /**
     * Keeps an app the user explicitly closed via this switcher out of the
     * list for a while, even if the active data source has no concept of
     * "still open" (e.g. the PackageManager fallback, which just lists every
     * installed app unconditionally). If the app has genuinely been used
     * again since it was closed (real `lastUsedTime` newer than the close
     * time), it's let back in immediately rather than waiting out the timer.
     */
    private fun isSuppressedAsRecentlyClosed(
        app: AppInfo,
        recentlyClosed: Map<String, Long>,
        now: Long,
    ): Boolean {
        val closedAt = recentlyClosed[app.packageName] ?: return false
        val usedAgainSince = app.lastUsedTime > closedAt
        if (usedAgainSince) return false
        return now - closedAt < PreferencesRepository.RECENTLY_CLOSED_SUPPRESSION_MS
    }

    private fun sortComparator(): Comparator<AppInfo> =
        compareByDescending<AppInfo> { it.isPinned }
            .thenByDescending { runningWeight(it.taskState) }
            .thenByDescending { it.lastUsedTime }
            .thenBy { it.label.lowercase() }

    private fun runningWeight(state: TaskState): Int = when (state) {
        TaskState.FOREGROUND -> 4
        TaskState.BACKGROUND -> 3
        TaskState.SERVICE_ONLY -> 2
        TaskState.CACHED -> 1
        TaskState.UNKNOWN -> 0
    }

    /**
     * Packages that "Force stop all" must never target: the default
     * launcher(s), System UI, enabled input methods (keyboards), enabled
     * accessibility services, and this app itself.
     */
    suspend fun getProtectedPackages(): Set<String> = withContext(Dispatchers.Default) {
        val protectedSet = mutableSetOf(selfPackageName, "com.android.systemui")
        protectedSet += defaultLauncherPackages()
        protectedSet += enabledInputMethodPackages()
        protectedSet += enabledAccessibilityServicePackages()
        protectedSet
    }

    private fun enabledInputMethodPackages(): Set<String> {
        return try {
            val imm = imeManager ?: return emptySet()
            imm.enabledInputMethodList.mapNotNull { it.packageName }.toSet()
        } catch (e: Exception) {
            emptySet()
        }
    }

    private fun enabledAccessibilityServicePackages(): Set<String> {
        return try {
            val am = accessibilityManager ?: return emptySet()
            am.getEnabledAccessibilityServiceList(android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                .mapNotNull { it.resolveInfo?.serviceInfo?.packageName }
                .toSet()
        } catch (e: Exception) {
            emptySet()
        }
    }

    private fun defaultLauncherPackages(): Set<String> {
        return try {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            packageManager.queryIntentActivities(intent, 0)
                .mapNotNull { it.activityInfo?.packageName }
                .toSet()
        } catch (e: Exception) {
            emptySet()
        }
    }

    private companion object {
        const val TAG = "RecentAppsRepository"
    }
}
