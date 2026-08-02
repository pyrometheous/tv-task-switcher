package com.recents.switcher.system

import android.content.ComponentName
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import com.recents.switcher.BuildConfig
import com.recents.switcher.util.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import kotlin.coroutines.resume

/**
 * Runs privileged shell commands via [Shizuku] - a companion app that
 * bridges ADB-shell (or root) privilege to apps that request it, without
 * requiring the device itself to be rooted. This is the primary elevated
 * -privilege channel used to force-stop/verify other apps (see
 * [ElevatedShell], [TaskTerminator]): confirmed on real hardware that the
 * shell user (uid 2000, exactly what Shizuku grants when started via ADB)
 * can `am force-stop` arbitrary third-party apps even with no root at all.
 *
 * Commands actually run inside a small [ShellUserService] process that
 * Shizuku spawns with that elevated identity (Shizuku's older, simpler
 * `newProcess` API was removed in newer library versions - `UserService`
 * is the current replacement, see the Shizuku-API docs).
 *
 * The user must separately install Shizuku (https://shizuku.rikka.app) and
 * start it (once, via ADB, or every boot if the device isn't rooted) and
 * grant this app permission - see `ui/settings/SettingsActivity`.
 */
object ShizukuShell : ElevatedShell {

    override val name: String = "Shizuku"

    private const val TAG = "ShizukuShell"
    private const val PERMISSION_REQUEST_CODE = 5721
    private const val BIND_TIMEOUT_MS = 5000L

    private val userServiceArgs = Shizuku.UserServiceArgs(
        ComponentName(BuildConfig.APPLICATION_ID, ShellUserService::class.java.name),
    )
        .daemon(true)
        .processNameSuffix("shizuku_shell")
        .debuggable(BuildConfig.DEBUG)
        .version(1)

    @Volatile
    private var service: IShellService? = null

    /** True if the Shizuku (or Sui) service is currently running and reachable. */
    fun isBinderAvailable(): Boolean = try {
        Shizuku.pingBinder()
    } catch (e: Throwable) {
        false
    }

    /** True if the binder is up and this app already holds permission to use it. */
    fun hasPermission(): Boolean = try {
        isBinderAvailable() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (e: Throwable) {
        false
    }

    override suspend fun isAvailable(): Boolean = hasPermission()

    /**
     * Starts the (async) system permission prompt. [listener] receives the
     * result via Shizuku's own callback mechanism - register it before
     * calling this and unregister it when the calling screen is destroyed.
     */
    fun requestPermission(listener: Shizuku.OnRequestPermissionResultListener) {
        Shizuku.addRequestPermissionResultListener(listener)
        Shizuku.requestPermission(PERMISSION_REQUEST_CODE)
    }

    fun removePermissionListener(listener: Shizuku.OnRequestPermissionResultListener) {
        Shizuku.removeRequestPermissionResultListener(listener)
    }

    override suspend fun run(command: String): Boolean = runForOutput(command) != null

    override suspend fun runForOutput(command: String): String? = withContext(Dispatchers.IO) {
        val svc = getOrBindService() ?: return@withContext null
        try {
            val result = svc.exec(command)
            val newlineIndex = result.indexOf('\n')
            if (newlineIndex < 0) return@withContext null
            val exitCode = result.substring(0, newlineIndex).toIntOrNull() ?: -1
            val output = result.substring(newlineIndex + 1)
            if (exitCode == 0) output else null
        } catch (e: Throwable) {
            Logger.d(TAG, "exec failed: ${e.message}")
            service = null
            null
        }
    }

    private suspend fun getOrBindService(): IShellService? {
        service?.let { return it }
        if (!hasPermission()) return null
        return withTimeoutOrNull(BIND_TIMEOUT_MS) {
            suspendCancellableCoroutine { continuation ->
                val connection = object : ServiceConnection {
                    override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                        val bound = IShellService.Stub.asInterface(binder)
                        service = bound
                        if (continuation.isActive) continuation.resume(bound)
                    }

                    override fun onServiceDisconnected(name: ComponentName?) {
                        service = null
                    }
                }
                try {
                    Shizuku.bindUserService(userServiceArgs, connection)
                } catch (e: Throwable) {
                    Logger.d(TAG, "bindUserService failed: ${e.message}")
                    if (continuation.isActive) continuation.resume(null)
                }
            }
        }
    }
}

