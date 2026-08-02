package com.recents.switcher.model

/**
 * Quick actions exposed for a selected card, both via the on-screen action
 * bar and keyboard shortcuts.
 */
sealed class CardAction(val label: String) {
    data class Launch(val app: AppInfo) : CardAction("Launch")
    data class CloseTask(val app: AppInfo) : CardAction("Close Task")
    data class ForceStop(val app: AppInfo) : CardAction("Force Stop")
    data class AppDetails(val app: AppInfo) : CardAction("App Info")
    data class TogglePin(val app: AppInfo) : CardAction("Pin")
    data class ToggleHide(val app: AppInfo) : CardAction("Hide")
}

/** Bulk operations offered for multi-task cleanup. */
sealed class BulkAction {
    /** Close every non-pinned application's task. */
    object CloseAllNonPinned : BulkAction()

    /** Force-stop every application except protected system components. */
    object ForceStopAllExceptProtected : BulkAction()
}
