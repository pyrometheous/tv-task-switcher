package com.recents.switcher.ui

import com.recents.switcher.model.AppInfo
import com.recents.switcher.model.BulkAction

/** One-off UI events that shouldn't be re-delivered on configuration change. */
sealed class UiEvent {
    data class ShowMessage(val message: String) : UiEvent()
    data class LaunchAndFinish(val packageName: String) : UiEvent()
    object NavigateToUsageAccessSettings : UiEvent()
    object OpenSettings : UiEvent()
    data class ConfirmBulkAction(val action: BulkAction) : UiEvent()
    object Finish : UiEvent()
}

/** Full UI state for the switcher screen. */
data class RecentsUiState(
    val isLoading: Boolean = true,
    val allApps: List<AppInfo> = emptyList(),
    val displayedApps: List<AppInfo> = emptyList(),
    val selectedIndex: Int = 0,
    val selectedZone: FocusZone = FocusZone.CAROUSEL,
    val searchQuery: String = "",
    val showUsageAccessBanner: Boolean = false,
    val isBusy: Boolean = false,
) {
    val taskCount: Int get() = allApps.size
    val selectedApp: AppInfo? get() = displayedApps.getOrNull(selectedIndex)
}
