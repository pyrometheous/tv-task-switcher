package com.recents.switcher.system

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.recents.switcher.util.Logger

/**
 * Launches apps by package name, always reusing an existing task instead of
 * creating a duplicate one (Android's default behavior for
 * [Intent.FLAG_ACTIVITY_NEW_TASK] already resumes a matching existing task
 * for standard-launch-mode apps, which covers the overwhelming majority of
 * TV apps).
 */
class AppLauncher(private val context: Context) {

    /** Returns true if an intent was dispatched. */
    fun launch(packageName: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName)
            ?: run {
                Logger.d(TAG, "No launch intent for $packageName")
                return false
            }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (e: SecurityException) {
            Logger.d(TAG, "Launch denied for $packageName: ${e.message}")
            false
        } catch (e: android.content.ActivityNotFoundException) {
            Logger.d(TAG, "No activity found for $packageName: ${e.message}")
            false
        }
    }

    /** Opens the system "App Info" screen for the given package. */
    fun openAppDetails(packageName: String): Boolean {
        val intent = Intent(
            android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            android.net.Uri.parse("package:$packageName"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (e: android.content.ActivityNotFoundException) {
            false
        }
    }

    /** Sends the user back to the default home/launcher app. */
    fun goHome() {
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (e: android.content.ActivityNotFoundException) {
            Logger.d(TAG, "No home launcher found: ${e.message}")
        }
    }

    private companion object {
        const val TAG = "AppLauncher"
    }
}
