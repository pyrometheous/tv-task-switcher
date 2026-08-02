package com.recents.switcher.system

/**
 * A source of elevated (shell/root-equivalent) privilege capable of running
 * a command and reporting whether it exited cleanly. Normal (non-system)
 * apps have no public API to force-stop or verify the running state of
 * *other* apps on modern Android, so every "close another app" or
 * "is this app actually still running" operation in this app goes through
 * one of these - see [ShizukuShell] (primary; works without root) and
 * [RootShell] (fallback for rooted devices without Shizuku).
 */
interface ElevatedShell {
    /** Human-readable name used in success/failure messages and logs. */
    val name: String

    /** True if this shell is currently usable (permission granted, service reachable, etc). */
    suspend fun isAvailable(): Boolean

    /** Runs [command] via `sh -c`, returning true only if it exited with code 0. */
    suspend fun run(command: String): Boolean

    /** Runs [command] via `sh -c`, returning its stdout, or null if it failed/exited non-zero. */
    suspend fun runForOutput(command: String): String?
}
