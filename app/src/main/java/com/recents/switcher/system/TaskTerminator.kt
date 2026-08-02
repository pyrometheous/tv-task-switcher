package com.recents.switcher.system

import android.app.ActivityManager
import android.content.Context
import com.recents.switcher.model.AppInfo
import com.recents.switcher.util.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Attempts to stop another application's task/process, and - critically -
 * verifies it actually happened before ever reporting success. Every
 * strategy is wrapped so a failure simply falls through to the next one;
 * this class must never throw and must never block the calling (UI)
 * thread; callers should invoke it from a coroutine already switched to a
 * background dispatcher, but each suspend function here also defensively
 * hops to [Dispatchers.IO] itself.
 *
 * Normal (non-privileged) apps have **no public API to force-stop or check
 * the running state of another app** on modern Android - `finishAndRemoveTask`
 * only ever matches this app's own tasks in practice, and
 * `ActivityManager.killBackgroundProcesses` gives no feedback at all about
 * whether it did anything (it's a best-effort hint to the OS, not a
 * command - previously this class incorrectly treated "no exception" from
 * that call as proof the app was closed, which is why apps could appear to
 * close in the UI while remaining fully alive in the background). The only
 * way to *actually* force-stop and *verify* another app is through an
 * [ElevatedShell] - [ShizukuShell] (works without root, confirmed on real
 * hardware) or [RootShell] (rooted devices without Shizuku). If neither is
 * available, this reports failure honestly instead of guessing.
 */
class TaskTerminator(private val context: Context) {

    sealed class Result {
        data class Success(val strategy: String) : Result()
        data class Failed(val reason: String) : Result()
    }

    /** Tried in order; the first one that's available handles the request. */
    private val elevatedShells: List<ElevatedShell> = listOf(ShizukuShell, RootShell)

    /**
     * "Close Task" (Delete key): tries the free, gentle
     * `finishAndRemoveTask()` first (only ever succeeds for a task this app
     * is actually allowed to manage), then falls back to a verified
     * force-stop via whichever [ElevatedShell] is available.
     */
    suspend fun closeTask(app: AppInfo): Result = withContext(Dispatchers.IO) {
        if (tryFinishAndRemoveTask(app)) return@withContext Result.Success("finishAndRemoveTask")
        forceStopVerified(app)
    }

    /**
     * "Force Stop" (Shift+Delete): goes straight for a verified force-stop
     * via an elevated shell, matching what Android Settings' own Force
     * Stop button does.
     */
    suspend fun forceStop(app: AppInfo): Result = withContext(Dispatchers.IO) {
        forceStopVerified(app)
    }

    private suspend fun forceStopVerified(app: AppInfo): Result {
        val shell = elevatedShells.firstOrNull { it.isAvailable() }
            ?: return Result.Failed(
                "No elevated access available. Install and start Shizuku " +
                    "(shizuku.rikka.app) or root this device, then grant " +
                    "permission in Settings, to actually force-stop other apps.",
            )

        shell.run("am force-stop ${app.packageName}")
        // Give the OS a brief moment to tear the process down before checking.
        delay(300)

        // Deliberately shaped so the wrapper command ALWAYS exits 0 and
        // prints an unambiguous marker - `pidof`'s own exit code alone
        // can't tell "confirmed not running" apart from "the shell
        // connection itself failed", and treating the latter as success
        // is exactly the false-positive bug this class used to have.
        val verification = shell.runForOutput(
            "if pidof ${app.packageName} >/dev/null 2>&1; then echo RUNNING; else echo STOPPED; fi",
        )?.trim()

        return when (verification) {
            "STOPPED" -> Result.Success("am force-stop (${shell.name}, verified)")
            "RUNNING" -> Result.Failed("${app.label} is still running after a force-stop attempt via ${shell.name}.")
            else -> {
                Logger.e(TAG, "Verification via ${shell.name} for ${app.packageName} returned no usable result: $verification")
                Result.Failed(
                    "Couldn't verify whether ${app.label} actually stopped - the " +
                        "${shell.name} connection may have dropped. Nothing was removed from the list.",
                )
            }
        }
    }

    private fun activityManager(): ActivityManager? =
        context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager

    private fun tryFinishAndRemoveTask(app: AppInfo): Boolean {
        return try {
            val am = activityManager() ?: return false
            val task = am.appTasks.firstOrNull { t ->
                val info = t.taskInfo ?: return@firstOrNull false
                (app.taskId != null && info.taskId == app.taskId) ||
                    info.topActivity?.packageName == app.packageName ||
                    info.baseActivity?.packageName == app.packageName
            } ?: return false
            task.finishAndRemoveTask()
            true
        } catch (e: SecurityException) {
            Logger.d(TAG, "finishAndRemoveTask denied: ${e.message}")
            false
        } catch (e: Exception) {
            Logger.d(TAG, "finishAndRemoveTask failed: ${e.message}")
            false
        }
    }

    private companion object {
        const val TAG = "TaskTerminator"
    }
}
