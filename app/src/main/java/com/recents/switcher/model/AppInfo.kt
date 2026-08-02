package com.recents.switcher.model

/**
 * Immutable snapshot of a single application as displayed in the switcher.
 *
 * Icons are intentionally not stored here - they are loaded lazily and
 * cached by [com.recents.switcher.system.IconLoader] only for the cards
 * that are actually visible, keyed by [packageName].
 */
data class AppInfo(
    val packageName: String,
    val label: String,
    val taskId: Int? = null,
    val lastUsedTime: Long = 0L,
    val taskState: TaskState = TaskState.UNKNOWN,
    val isPinned: Boolean = false,
    val isHidden: Boolean = false,
    val isSystemApp: Boolean = false,
    val memoryEstimateKb: Long? = null,
) {
    /** Stable identity for DiffUtil - one card per package. */
    val id: String get() = packageName

    val isRunning: Boolean get() = taskState == TaskState.FOREGROUND ||
        taskState == TaskState.BACKGROUND ||
        taskState == TaskState.SERVICE_ONLY

    /** True for the synthetic, always-present "Settings" card - see [settingsEntry]. */
    val isSettingsEntry: Boolean get() = packageName == SETTINGS_ENTRY_ID

    companion object {
        private const val SETTINGS_ENTRY_ID = "__settings__"

        /**
         * A synthetic, non-closable card that always sits at the end of the
         * carousel so Settings (including permission grants and the
         * blocked-apps list) is reachable without a keyboard - see
         * [com.recents.switcher.ui.RecentsViewModel].
         */
        fun settingsEntry(): AppInfo = AppInfo(packageName = SETTINGS_ENTRY_ID, label = "Settings")
    }
}
