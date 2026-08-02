package com.recents.switcher.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.recents.switcher.model.AppInfo
import com.recents.switcher.model.BulkAction
import com.recents.switcher.model.CardAction
import com.recents.switcher.repository.PreferencesRepository
import com.recents.switcher.repository.RecentAppsRepository
import com.recents.switcher.system.AppLauncher
import com.recents.switcher.system.TaskTerminator
import com.recents.switcher.system.UsageStatsTaskSource
import com.recents.switcher.util.Logger
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/**
 * Holds all switcher UI state and drives every user action. All
 * PackageManager/UsageStats/sorting work happens off the main thread inside
 * [RecentAppsRepository]; this class only orchestrates.
 */
class RecentsViewModel(
    private val recentAppsRepository: RecentAppsRepository,
    private val preferencesRepository: PreferencesRepository,
    private val appLauncher: AppLauncher,
    private val taskTerminator: TaskTerminator,
    private val usageStatsTaskSource: UsageStatsTaskSource,
) : ViewModel() {

    private val _uiState = MutableStateFlow(RecentsUiState())
    val uiState: StateFlow<RecentsUiState> = _uiState

    private val eventChannel = Channel<UiEvent>(Channel.BUFFERED)
    val events = eventChannel.receiveAsFlow()

    private var searchTimeoutJob: Job? = null

    /**
     * Decides whether this invocation should be treated as a quick
     * "alt-tab" re-press. Must be called once, exactly at startup, before
     * the first frame is shown. Returns the package to immediately launch,
     * or null if the full carousel UI should be shown instead.
     */
    suspend fun resolveQuickSwitch(): String? {
        val now = System.currentTimeMillis()
        val delta = now - preferencesRepository.lastInvocationTimeMillis
        preferencesRepository.lastInvocationTimeMillis = now

        val isQuickSwitch = delta in 1 until PreferencesRepository.QUICK_SWITCH_WINDOW_MS
        val cursor = if (isQuickSwitch) preferencesRepository.quickSwitchCursor + 1 else 0
        preferencesRepository.quickSwitchCursor = cursor

        if (!isQuickSwitch) return null

        val apps = recentAppsRepository.loadRecentApps()
        if (apps.isEmpty()) return null
        return apps[cursor % apps.size].packageName
    }

    fun loadRecents() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true)
            val apps = recentAppsRepository.loadRecentApps()
            val showBanner = !usageStatsTaskSource.hasUsageAccess()
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                allApps = apps,
                displayedApps = withSettingsEntry(apps, ""),
                selectedIndex = 0,
                selectedZone = FocusZone.CAROUSEL,
                showUsageAccessBanner = showBanner,
            )
        }
    }

    fun refresh() {
        preferencesRepository.quickSwitchCursor = 0
        loadRecents()
    }

    fun selectIndex(index: Int) {
        val state = _uiState.value
        if (index !in state.displayedApps.indices) return
        _uiState.value = state.copy(selectedIndex = index, selectedZone = FocusZone.CAROUSEL)
    }

    // ---- D-pad zone navigation -------------------------------------------

    /**
     * Left/Right always cycle the carousel selection with wraparound,
     * regardless of which zone currently has focus (so the user can park on
     * "Close" and rapidly cycle+close several apps). Up/Down move between
     * the three vertically-stacked zones: Close All -> Carousel -> Close
     * Selected.
     */
    fun navigate(direction: NavDirection) {
        val state = _uiState.value
        if (state.displayedApps.isEmpty()) return
        when (direction) {
            NavDirection.LEFT -> cycleIndex(-1)
            NavDirection.RIGHT -> cycleIndex(1)
            NavDirection.UP -> moveZone(up = true)
            NavDirection.DOWN -> moveZone(up = false)
        }
    }

    private fun cycleIndex(delta: Int) {
        val state = _uiState.value
        val size = state.displayedApps.size
        if (size == 0) return
        val newIndex = ((state.selectedIndex + delta) % size + size) % size
        _uiState.value = state.copy(selectedIndex = newIndex)
    }

    private fun moveZone(up: Boolean) {
        val state = _uiState.value
        val newZone = when (state.selectedZone) {
            FocusZone.CLOSE_ALL -> if (up) FocusZone.CLOSE_ALL else FocusZone.CAROUSEL
            FocusZone.CAROUSEL -> when {
                up -> FocusZone.CLOSE_ALL
                // The Settings card isn't a real task, so there's nothing to close.
                state.selectedApp?.isSettingsEntry == true -> FocusZone.CAROUSEL
                else -> FocusZone.CLOSE_SELECTED
            }
            FocusZone.CLOSE_SELECTED -> if (up) FocusZone.CAROUSEL else FocusZone.CLOSE_SELECTED
        }
        _uiState.value = state.copy(selectedZone = newZone)
    }

    /**
     * The single OK/Enter action - its meaning depends entirely on which
     * zone currently has focus: switch to the app (Carousel), close just
     * that app (Close Selected), or close every non-pinned app with no
     * extra confirmation step (Close All) - the deliberate Up + OK gesture
     * already acts as the "are you sure" step.
     */
    fun confirmSelection() {
        val state = _uiState.value
        when (state.selectedZone) {
            FocusZone.CLOSE_ALL -> executeBulkAction(BulkAction.CloseAllNonPinned)
            FocusZone.CAROUSEL -> state.selectedApp?.let { performAction(CardAction.Launch(it)) }
            FocusZone.CLOSE_SELECTED -> state.selectedApp?.let { performAction(CardAction.CloseTask(it)) }
        }
    }

    // ---- Search ---------------------------------------------------------

    fun onSearchCharacter(char: Char) {
        val newQuery = _uiState.value.searchQuery + char
        applySearch(newQuery)
        searchTimeoutJob?.cancel()
        searchTimeoutJob = viewModelScope.launch {
            delay(SEARCH_TIMEOUT_MS)
            applySearch("")
        }
    }

    fun clearSearch() {
        searchTimeoutJob?.cancel()
        applySearch("")
    }

    private fun applySearch(query: String) {
        val state = _uiState.value
        val filtered = if (query.isEmpty()) {
            state.allApps
        } else {
            state.allApps.filter { it.label.contains(query, ignoreCase = true) }
        }
        _uiState.value = state.copy(
            searchQuery = query,
            displayedApps = withSettingsEntry(filtered, query),
            selectedIndex = 0,
        )
    }

    /**
     * Appends the always-present, synthetic Settings card to [apps]. While
     * searching, it's only kept if "Settings" itself matches the query, so
     * search results stay focused on real apps unless the user is actually
     * typing towards it.
     */
    private fun withSettingsEntry(apps: List<AppInfo>, query: String): List<AppInfo> {
        val settingsEntry = AppInfo.settingsEntry()
        return if (query.isEmpty() || settingsEntry.label.contains(query, ignoreCase = true)) {
            apps + settingsEntry
        } else {
            apps
        }
    }

    // ---- Single-card actions ---------------------------------------------

    fun performAction(action: CardAction) {
        when (action) {
            is CardAction.Launch -> launchApp(action.app)
            is CardAction.CloseTask -> if (!action.app.isSettingsEntry) closeTask(action.app)
            is CardAction.ForceStop -> if (!action.app.isSettingsEntry) forceStop(action.app)
            is CardAction.AppDetails -> if (!action.app.isSettingsEntry) openAppDetails(action.app)
            is CardAction.TogglePin -> if (!action.app.isSettingsEntry) togglePin(action.app)
            is CardAction.ToggleHide -> if (!action.app.isSettingsEntry) hideApp(action.app)
        }
    }

    private fun launchApp(app: AppInfo) {
        if (app.isSettingsEntry) {
            eventChannel.trySend(UiEvent.OpenSettings)
        } else {
            eventChannel.trySend(UiEvent.LaunchAndFinish(app.packageName))
        }
    }

    private fun closeTask(app: AppInfo) {
        viewModelScope.launch {
            setBusy(true)
            when (val result = taskTerminator.closeTask(app)) {
                is TaskTerminator.Result.Success -> removeAppFromList(app)
                is TaskTerminator.Result.Failed -> reportFailure(app, result.reason)
            }
            setBusy(false)
        }
    }

    private fun forceStop(app: AppInfo) {
        viewModelScope.launch {
            setBusy(true)
            when (val result = taskTerminator.forceStop(app)) {
                is TaskTerminator.Result.Success -> removeAppFromList(app)
                is TaskTerminator.Result.Failed -> reportFailure(app, result.reason)
            }
            setBusy(false)
        }
    }

    private fun openAppDetails(app: AppInfo) {
        if (!appLauncher.openAppDetails(app.packageName)) {
            eventChannel.trySend(UiEvent.ShowMessage("Couldn't open App Info for ${app.label}"))
        }
    }

    private fun togglePin(app: AppInfo) {
        preferencesRepository.setPinned(app.packageName, !app.isPinned)
        loadRecents()
    }

    private fun hideApp(app: AppInfo) {
        preferencesRepository.setHidden(app.packageName, true)
        removeAppFromList(app)
    }

    // ---- Bulk actions -----------------------------------------------------

    fun requestBulkAction(action: BulkAction) {
        eventChannel.trySend(UiEvent.ConfirmBulkAction(action))
    }

    fun executeBulkAction(action: BulkAction) {
        viewModelScope.launch {
            setBusy(true)
            val targets = when (action) {
                is BulkAction.CloseAllNonPinned -> _uiState.value.allApps.filterNot { it.isPinned }
                is BulkAction.ForceStopAllExceptProtected -> {
                    val protectedPackages = recentAppsRepository.getProtectedPackages()
                    _uiState.value.allApps.filterNot { it.isPinned || it.packageName in protectedPackages }
                }
            }
            for (app in targets) {
                val result = when (action) {
                    is BulkAction.CloseAllNonPinned -> taskTerminator.closeTask(app)
                    is BulkAction.ForceStopAllExceptProtected -> taskTerminator.forceStop(app)
                }
                if (result is TaskTerminator.Result.Success) {
                    removeAppFromList(app)
                }
            }
            setBusy(false)
        }
    }

    fun openUsageAccessSettings() {
        eventChannel.trySend(UiEvent.NavigateToUsageAccessSettings)
    }

    fun closeSwitcher() {
        eventChannel.trySend(UiEvent.Finish)
    }

    // ---- Helpers ------------------------------------------------------

    /**
     * Removes [app] from the current session's list immediately (so cards
     * disappear without a full reload) and records it as recently-closed so
     * it stays gone on the *next* invocation too, even if the active data
     * source has no real "still running" concept - see
     * [PreferencesRepository.markRecentlyClosed].
     */
    private fun removeAppFromList(app: AppInfo) {
        preferencesRepository.markRecentlyClosed(app.packageName)
        val state = _uiState.value
        val newAll = state.allApps.filterNot { it.packageName == app.packageName }
        val newDisplayed = state.displayedApps.filterNot { it.packageName == app.packageName }
        val newIndex = state.selectedIndex.coerceAtMost((newDisplayed.size - 1).coerceAtLeast(0))
        _uiState.value = state.copy(allApps = newAll, displayedApps = newDisplayed, selectedIndex = newIndex)
    }

    private fun reportFailure(app: AppInfo, reason: String) {
        Logger.d(TAG, "Failed to stop ${app.packageName}: $reason")
        eventChannel.trySend(UiEvent.ShowMessage("${app.label}: $reason"))
    }

    private fun setBusy(busy: Boolean) {
        _uiState.value = _uiState.value.copy(isBusy = busy)
    }

    private companion object {
        const val TAG = "RecentsViewModel"
        const val SEARCH_TIMEOUT_MS = 2000L
    }
}
