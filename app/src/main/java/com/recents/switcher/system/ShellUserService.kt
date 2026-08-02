package com.recents.switcher.system

import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * Runs inside a separate process spawned by Shizuku with shell (ADB) or
 * root privilege - see [ShizukuShell]. Because *this process itself* is
 * already running with that elevated identity, it can run `am force-stop`
 * (and anything else) via a plain [ProcessBuilder] with no `su`/wrapper
 * needed, exactly like a real `adb shell` session would.
 *
 * Must have a public no-arg constructor - Shizuku instantiates it via
 * reflection in the spawned process.
 */
class ShellUserService : IShellService.Stub() {

    override fun exec(command: String): String {
        return try {
            val process = ProcessBuilder("sh", "-c", command)
                .redirectErrorStream(true)
                .start()
            val output = BufferedReader(InputStreamReader(process.inputStream)).use { it.readText() }
            val exitCode = process.waitFor()
            "$exitCode\n$output"
        } catch (e: Exception) {
            "-1\n${e.message}"
        }
    }

    override fun destroy() {
        System.exit(0)
    }
}
