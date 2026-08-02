package com.recents.switcher.system

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import com.recents.switcher.model.AppInfo
import com.recents.switcher.model.TaskState
import com.recents.switcher.util.Logger

/**
 * Highest-priority recents source. On stock, non-privileged installs modern
 * Android restricts [ActivityManager.getAppTasks] and
 * [ActivityManager.getRunningAppProcesses] to the calling app's own
 * process/tasks, so this source will often be [TaskSourceResult.Empty] there.
 * If this app is installed as a privileged/system app on the LineageOS
 * build (common for a SystemUI Recents replacement), the OS may return a
 * broader view, which is why it is still attempted first.
 */
class ActivityManagerTaskSource(private val context: Context) : RecentTaskSource {

    override val name: String = "ActivityManager"

    override suspend fun getRecentApps(maxResults: Int): TaskSourceResult {
        return try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                ?: return TaskSourceResult.Unavailable("ActivityManager service unavailable")
            val pm = context.packageManager

            val tasks = try {
                am.appTasks
            } catch (e: SecurityException) {
                Logger.d(TAG, "appTasks denied: ${e.message}")
                emptyList()
            }

            if (tasks.isEmpty()) {
                return TaskSourceResult.Empty
            }

            val apps = tasks.mapNotNull { task ->
                val info = task.taskInfo ?: return@mapNotNull null
                val pkg = info.topActivity?.packageName
                    ?: info.baseActivity?.packageName
                    ?: return@mapNotNull null
                if (pkg == context.packageName) return@mapNotNull null
                val label = resolveLabel(pm, pkg) ?: return@mapNotNull null
                AppInfo(
                    packageName = pkg,
                    label = label,
                    taskId = info.taskId,
                    lastUsedTime = System.currentTimeMillis(),
                    taskState = if (info.isRunning) TaskState.FOREGROUND else TaskState.BACKGROUND,
                    isSystemApp = isSystemApp(pm, pkg),
                )
            }.distinctBy { it.packageName }

            if (apps.isEmpty()) TaskSourceResult.Empty else TaskSourceResult.Success(apps.take(maxResults))
        } catch (e: SecurityException) {
            TaskSourceResult.Unavailable(e.message ?: "SecurityException")
        } catch (e: Exception) {
            Logger.d(TAG, "Unexpected failure: ${e.message}")
            TaskSourceResult.Unavailable(e.message ?: "Unknown error")
        }
    }

    /**
     * Best-effort enrichment: identify which packages currently have a live
     * process, without requiring any extra permission beyond what a normal
     * app already has for itself. On modern Android this typically only
     * confirms our own process, but costs nothing to attempt.
     */
    fun getRunningPackages(): Set<String> {
        return try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                ?: return emptySet()
            am.runningAppProcesses
                ?.filter { it.uid == Process.myUid() || it.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE }
                ?.flatMap { it.pkgList?.toList() ?: emptyList() }
                ?.toSet()
                ?: emptySet()
        } catch (e: SecurityException) {
            emptySet()
        } catch (e: Exception) {
            emptySet()
        }
    }

    private fun resolveLabel(pm: PackageManager, packageName: String): String? {
        return try {
            val ai = pm.getApplicationInfo(packageName, 0)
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
        const val TAG = "ActivityManagerSource"
    }
}
