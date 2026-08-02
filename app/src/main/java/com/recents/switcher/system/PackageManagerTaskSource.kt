package com.recents.switcher.system

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.recents.switcher.model.AppInfo
import com.recents.switcher.model.TaskState
import com.recents.switcher.util.Logger

/**
 * Final-priority, permission-free fallback. Simply lists every launchable
 * app with no recency information, so the repository sorts these
 * alphabetically. This guarantees the switcher is never completely empty.
 */
class PackageManagerTaskSource(private val context: Context) : RecentTaskSource {

    override val name: String = "PackageManager"

    override suspend fun getRecentApps(maxResults: Int): TaskSourceResult {
        return try {
            val pm = context.packageManager
            val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = pm.queryIntentActivities(launcherIntent, 0)

            val apps = resolved
                .asSequence()
                .mapNotNull { it.activityInfo?.packageName }
                .filter { it != context.packageName }
                .distinct()
                .mapNotNull { pkg -> toAppInfo(pm, pkg) }
                .sortedBy { it.label.lowercase() }
                .take(maxResults)
                .toList()

            if (apps.isEmpty()) TaskSourceResult.Empty else TaskSourceResult.Success(apps)
        } catch (e: Exception) {
            Logger.d(TAG, "Unexpected failure: ${e.message}")
            TaskSourceResult.Unavailable(e.message ?: "Unknown error")
        }
    }

    private fun toAppInfo(pm: PackageManager, packageName: String): AppInfo? {
        return try {
            val ai = pm.getApplicationInfo(packageName, 0)
            AppInfo(
                packageName = packageName,
                label = pm.getApplicationLabel(ai).toString(),
                lastUsedTime = 0L,
                taskState = TaskState.UNKNOWN,
                isSystemApp = (ai.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0,
            )
        } catch (e: PackageManager.NameNotFoundException) {
            null
        } catch (e: SecurityException) {
            null
        }
    }

    private companion object {
        const val TAG = "PackageManagerSource"
    }
}
