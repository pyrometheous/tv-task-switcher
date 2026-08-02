package com.recents.switcher.system

import com.recents.switcher.util.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * Executes a command as root via the `su` binary, if available. This is the
 * fallback elevated-privilege channel (see [ElevatedShell]), used when
 * [ShizukuShell] isn't set up but the device happens to be rooted - this
 * mirrors exactly what Android Settings' own "Force Stop" button does at
 * the shell level (`am force-stop <package>`).
 *
 * Never blocks the calling thread - always invoked from a background
 * coroutine with a hard timeout so a missing/hanging `su` binary can never
 * freeze the UI.
 */
object RootShell : ElevatedShell {

    override val name: String = "root"

    private const val TAG = "RootShell"
    private const val TIMEOUT_MS = 3000L

    override suspend fun isAvailable(): Boolean = withContext(Dispatchers.IO) {
        runCommand("su -c id") != null
    }

    override suspend fun run(command: String): Boolean = runForOutput(command) != null

    override suspend fun runForOutput(command: String): String? = withContext(Dispatchers.IO) {
        runCommand("su -c $command")
    }

    private suspend fun runCommand(command: String): String? = withTimeoutOrNull(TIMEOUT_MS) {
        withContext(Dispatchers.IO) {
            var process: Process? = null
            try {
                process = ProcessBuilder("sh", "-c", command)
                    .redirectErrorStream(true)
                    .start()
                val output = BufferedReader(InputStreamReader(process.inputStream)).use { it.readText() }
                val exitCode = process.waitFor()
                if (exitCode == 0) output else null
            } catch (e: Exception) {
                Logger.d(TAG, "Command failed: ${e.message}")
                null
            } finally {
                process?.destroy()
            }
        }
    } ?: run {
        Logger.d(TAG, "Command timed out: $command")
        null
    }
}
