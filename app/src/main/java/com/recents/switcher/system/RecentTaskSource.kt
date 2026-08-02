package com.recents.switcher.system

import com.recents.switcher.model.AppInfo

/**
 * A source capable of producing a list of "recent" apps. Implementations
 * must never throw - any failure (missing permission, restricted API,
 * unexpected OEM behavior) should be caught internally and reported via
 * [TaskSourceResult.Failure] so the repository can fall through to the next
 * source in the priority chain (ActivityManager -> UsageStatsManager ->
 * PackageManager).
 */
interface RecentTaskSource {
    /** Human-readable name used for logging/debug menu display. */
    val name: String

    suspend fun getRecentApps(maxResults: Int): TaskSourceResult
}

sealed class TaskSourceResult {
    data class Success(val apps: List<AppInfo>) : TaskSourceResult()

    /** Source ran but has nothing useful to contribute (e.g. empty history). */
    object Empty : TaskSourceResult()

    /** Source could not run at all (missing permission, API restriction). */
    data class Unavailable(val reason: String) : TaskSourceResult()
}
