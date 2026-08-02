package com.recents.switcher.system

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.provider.Settings
import com.recents.switcher.model.AppInfo
import com.recents.switcher.model.TaskState
import com.recents.switcher.util.Logger
import java.util.concurrent.TimeUnit

/**
 * Second-priority recents source. This is the most reliable, permission-gated
 * way for a normal (non-system) app to learn which apps were used recently
 * and when, via [UsageStatsManager]. Requires the special
 * `PACKAGE_USAGE_STATS` app-op, which can only be granted from
 * Settings > Apps > Special app access > Usage access - never via a runtime
 * permission dialog.
 */
class UsageStatsTaskSource(private val context: Context) : RecentTaskSource {

    override val name: String = "UsageStatsManager"

    /** Lookback window for usage history. One week comfortably covers "recent". */
    private val lookbackMillis = TimeUnit.DAYS.toMillis(7)

    fun hasUsageAccess(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
            ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** Intent to guide the user to grant usage access, per the "never repeatedly prompt" rule. */
    fun usageAccessSettingsIntent(): Intent =
        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    override suspend fun getRecentApps(maxResults: Int): TaskSourceResult {
        if (!hasUsageAccess()) {
            return TaskSourceResult.Unavailable("Usage access not granted")
        }
        return try {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                ?: return TaskSourceResult.Unavailable("UsageStatsManager unavailable")
            val pm = context.packageManager
            val end = System.currentTimeMillis()
            val start = end - lookbackMillis

            val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_BEST, start, end)
                ?: emptyList()

            val apps = stats
                .asSequence()
                .filter { it.lastTimeUsed > 0 && it.packageName != context.packageName }
                .sortedByDescending { it.lastTimeUsed }
                .distinctBy { it.packageName }
                .mapNotNull { usage ->
                    val label = resolveLabel(pm, usage.packageName) ?: return@mapNotNull null
                    AppInfo(
                        packageName = usage.packageName,
                        label = label,
                        lastUsedTime = usage.lastTimeUsed,
                        taskState = TaskState.UNKNOWN,
                        isSystemApp = isSystemApp(pm, usage.packageName),
                    )
                }
                .take(maxResults)
                .toList()

            if (apps.isEmpty()) TaskSourceResult.Empty else TaskSourceResult.Success(apps)
        } catch (e: SecurityException) {
            TaskSourceResult.Unavailable(e.message ?: "SecurityException")
        } catch (e: Exception) {
            Logger.d(TAG, "Unexpected failure: ${e.message}")
            TaskSourceResult.Unavailable(e.message ?: "Unknown error")
        }
    }

    private fun resolveLabel(pm: PackageManager, packageName: String): String? {
        return try {
            val ai = pm.getApplicationInfo(packageName, 0)
            // Skip apps with no launcher entry point - they are not
            // switchable and would just clutter the list.
            if (pm.getLaunchIntentForPackage(packageName) == null) return null
            pm.getApplicationLabel(ai).toString()
        } catch (e: PackageManager.NameNotFoundException) {
            null
        }
    }

    private fun isSystemApp(pm: PackageManager, packageName: String): Boolean {
        return try {
            val ai = pm.getApplicationInfo(packageName, 0)
            (ai.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }
    }

    private companion object {
        const val TAG = "UsageStatsSource"
    }
}
