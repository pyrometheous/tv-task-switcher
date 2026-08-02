package com.recents.switcher.util

import android.util.Log
import com.recents.switcher.BuildConfig

/**
 * Minimal logging wrapper. Timber is not part of this project's dependency
 * set, so plain [Log.d] is used, fully compiled out of release builds to
 * avoid any verbose-logging overhead.
 */
object Logger {
    private const val PREFIX = "Recents/"

    fun d(tag: String, message: String) {
        if (BuildConfig.DEBUG) {
            Log.d(PREFIX + tag, message)
        }
    }

    fun w(tag: String, message: String, throwable: Throwable? = null) {
        if (BuildConfig.DEBUG) {
            Log.w(PREFIX + tag, message, throwable)
        }
    }

    fun e(tag: String, message: String, throwable: Throwable? = null) {
        // Errors are always logged, even in release, to aid field debugging
        // via `adb logcat`, but never at verbose/debug level.
        Log.e(PREFIX + tag, message, throwable)
    }
}
