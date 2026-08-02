package com.recents.switcher.ui

import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.ViewTreeObserver
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.recents.switcher.R
import com.recents.switcher.databinding.ActivityMainBinding
import com.recents.switcher.model.AppSettings
import com.recents.switcher.model.BulkAction
import com.recents.switcher.model.CardAction
import com.recents.switcher.model.CardSize
import com.recents.switcher.ui.adapter.AppCardAdapter
import com.recents.switcher.ui.settings.SettingsActivity
import com.recents.switcher.util.Logger
import com.recents.switcher.util.RecentsApplication
import kotlinx.coroutines.launch

/**
 * The task switcher itself. Designed to open, respond to a single keyboard
 * action, and close as fast as possible - see the translucent, no-animation
 * theme in themes.xml and the `singleTask`/`excludeFromRecents` manifest
 * flags for the other half of that goal.
 *
 * Navigation is a deliberately minimal 3-zone model driven entirely by
 * [RecentsViewModel.navigate]/[RecentsViewModel.confirmSelection] rather
 * than Android's default focus-search: Close All (top) <-> Carousel
 * (middle, looping left/right) <-> Close Selected (bottom). See
 * [FocusZone].
 */
class MainActivity : ComponentActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var adapter: AppCardAdapter
    private val app: RecentsApplication get() = application as RecentsApplication

    private val viewModel: RecentsViewModel by viewModels {
        ViewModelFactory(
            app.recentAppsRepository,
            app.preferencesRepository,
            app.appLauncher,
            app.taskTerminator,
            app.usageStatsTaskSource,
        )
    }

    /** Precomputed once so the selected card always lands centered on screen. */
    private var carouselSidePadding = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val settings = app.preferencesRepository.getSettings()
        adapter = AppCardAdapter(
            iconLoader = app.iconLoader,
            scope = lifecycleScope,
            settings = settings,
            onLaunch = { viewModel.performAction(CardAction.Launch(it)) },
        )
        binding.carousel.layoutManager =
            LinearLayoutManager(this, RecyclerView.HORIZONTAL, false)
        binding.carousel.adapter = adapter
        binding.carousel.setHasFixedSize(true)
        setUpCenteredCarousel(settings)

        binding.usageAccessBanner.setOnClickListener { viewModel.openUsageAccessSettings() }
        binding.closeAllButton.setOnClickListener {
            viewModel.executeBulkAction(BulkAction.CloseAllNonPinned)
        }
        binding.closeSelectedRow.setOnClickListener {
            viewModel.uiState.value.selectedApp?.let { selectedApp -> viewModel.performAction(CardAction.CloseTask(selectedApp)) }
        }

        observeState()
        observeEvents()
        handleInvocation()
    }

    /**
     * Computes the carousel's side padding from the current card size and
     * screen width so that, combined with `clipToPadding=false`, a card
     * positioned flush against the padding boundary appears centered on
     * screen. Done once up front using the display's known width rather
     * than waiting for a layout pass, since it doesn't depend on the
     * RecyclerView's own measurement.
     */
    private fun setUpCenteredCarousel(settings: AppSettings) {
        val displayWidth = resources.displayMetrics.widthPixels
        val cardWidthRes = when (settings.cardSize) {
            CardSize.SMALL -> R.dimen.card_width_small
            CardSize.MEDIUM -> R.dimen.card_width_medium
            CardSize.LARGE -> R.dimen.card_width_large
        }
        val cardWidthPx = resources.getDimensionPixelSize(cardWidthRes)
        carouselSidePadding = ((displayWidth - cardWidthPx) / 2).coerceAtLeast(0)
        binding.carousel.setPadding(
            carouselSidePadding,
            binding.carousel.paddingTop,
            carouselSidePadding,
            binding.carousel.paddingBottom,
        )
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleInvocation()
    }

    /**
     * Runs on every invocation (cold start or singleTask re-delivery via
     * onNewIntent). Decides between "quick switch" (instant launch of the
     * previous/cycled app, no UI) and the normal carousel.
     */
    private fun handleInvocation() {
        lifecycleScope.launch {
            val quickSwitchTarget = viewModel.resolveQuickSwitch()
            if (quickSwitchTarget != null) {
                app.appLauncher.launch(quickSwitchTarget)
                finish()
                overridePendingTransition(0, 0)
            } else {
                viewModel.loadRecents()
            }
        }
    }

    private fun observeState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state -> render(state) }
            }
        }
    }

    private fun observeEvents() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.events.collect { event -> handleEvent(event) }
            }
        }
    }

    private var lastZone: FocusZone? = null
    private var lastIndex: Int = -1

    private fun render(state: RecentsUiState) {
        binding.progress.visibility = if (state.isLoading) View.VISIBLE else View.GONE
        binding.taskCount.text = getString(R.string.task_count_format, state.taskCount)
        binding.usageAccessBanner.visibility =
            if (state.showUsageAccessBanner) View.VISIBLE else View.GONE

        if (state.searchQuery.isNotEmpty()) {
            binding.searchQuery.visibility = View.VISIBLE
            binding.searchQuery.text = getString(R.string.search_hint) + " " + state.searchQuery
        } else {
            binding.searchQuery.visibility = View.GONE
        }

        binding.emptyState.visibility =
            if (!state.isLoading && state.displayedApps.isEmpty()) View.VISIBLE else View.GONE

        adapter.submitList(state.displayedApps) {
            syncFocusAndCentering(state)
        }

        val selected = state.selectedApp
        if (selected != null && !selected.isSettingsEntry) {
            binding.closeSelectedRow.visibility = View.VISIBLE
            binding.closeSelectedLabel.text = getString(R.string.close_selected_format, selected.label)
        } else {
            // Nothing to close for the Settings card (or an empty list) -
            // keep the row's layout space reserved but hide its content.
            binding.closeSelectedRow.visibility = View.INVISIBLE
        }

        if (state.selectedZone != lastZone || state.selectedIndex != lastIndex) {
            lastZone = state.selectedZone
            lastIndex = state.selectedIndex
            syncFocusAndCentering(state)
        }
    }

    /** Moves real Android view-focus (and, for the carousel, scroll position) to match [state]. */
    private fun syncFocusAndCentering(state: RecentsUiState) {
        when (state.selectedZone) {
            FocusZone.CLOSE_ALL -> binding.closeAllButton.post { binding.closeAllButton.requestFocus() }
            FocusZone.CLOSE_SELECTED -> binding.closeSelectedRow.post { binding.closeSelectedRow.requestFocus() }
            FocusZone.CAROUSEL -> if (state.displayedApps.isNotEmpty()) {
                focusAndCenterCard(state.selectedIndex)
            }
        }
    }

    /**
     * Focuses the carousel item at [position] and scrolls it to the exact
     * horizontal center of the screen, retrying on subsequent layout passes
     * if the RecyclerView hasn't created that child view yet (e.g. right
     * after [AppCardAdapter.submitList] or a big index jump from
     * wraparound).
     */
    private fun focusAndCenterCard(position: Int) {
        val recycler = binding.carousel
        val holder = recycler.findViewHolderForAdapterPosition(position)
        if (holder != null) {
            centerCard(holder.itemView)
            holder.itemView.post { holder.itemView.requestFocus() }
            return
        }
        recycler.scrollToPosition(position)
        recycler.viewTreeObserver.addOnGlobalLayoutListener(
            object : ViewTreeObserver.OnGlobalLayoutListener {
                override fun onGlobalLayout() {
                    val attempt = recycler.findViewHolderForAdapterPosition(position)
                    if (attempt != null) {
                        centerCard(attempt.itemView)
                        attempt.itemView.post { attempt.itemView.requestFocus() }
                        recycler.viewTreeObserver.removeOnGlobalLayoutListener(this)
                    }
                }
            },
        )
    }

    /** Nudges the carousel so [itemView]'s horizontal center matches the RecyclerView's. */
    private fun centerCard(itemView: View) {
        val recycler = binding.carousel
        val recyclerCenter = recycler.width / 2
        val itemCenter = itemView.left + itemView.width / 2
        val delta = itemCenter - recyclerCenter
        if (delta == 0) return
        val animate = app.preferencesRepository.getSettings().animationsEnabled
        if (animate) recycler.smoothScrollBy(delta, 0) else recycler.scrollBy(delta, 0)
    }

    private fun handleEvent(event: UiEvent) {
        when (event) {
            is UiEvent.LaunchAndFinish -> {
                app.appLauncher.launch(event.packageName)
                finish()
                overridePendingTransition(0, 0)
            }
            is UiEvent.ShowMessage -> Toast.makeText(this, event.message, Toast.LENGTH_SHORT).show()
            is UiEvent.NavigateToUsageAccessSettings -> {
                startActivity(app.usageStatsTaskSource.usageAccessSettingsIntent())
            }
            is UiEvent.OpenSettings -> startActivity(android.content.Intent(this, SettingsActivity::class.java))
            is UiEvent.ConfirmBulkAction -> showBulkConfirmation(event.action)
            is UiEvent.Finish -> {
                finish()
                overridePendingTransition(0, 0)
            }
        }
    }

    private fun showBulkConfirmation(action: BulkAction) {
        val (title, message) = when (action) {
            is BulkAction.CloseAllNonPinned ->
                getString(R.string.confirm_close_all_title) to getString(R.string.confirm_close_all_message)
            is BulkAction.ForceStopAllExceptProtected ->
                getString(R.string.confirm_force_stop_all_title) to getString(R.string.confirm_force_stop_all_message)
        }
        android.app.AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(R.string.confirm_yes) { _, _ -> viewModel.executeBulkAction(action) }
            .setNegativeButton(R.string.confirm_cancel, null)
            .show()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(event)

        val ctrl = event.isCtrlPressed
        val shift = event.isShiftPressed
        val selected = viewModel.uiState.value.selectedApp

        when (event.keyCode) {
            KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_DEL -> {
                viewModel.closeSwitcher()
                return true
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                viewModel.navigate(NavDirection.LEFT)
                return true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                viewModel.navigate(NavDirection.RIGHT)
                return true
            }
            KeyEvent.KEYCODE_DPAD_UP -> {
                viewModel.navigate(NavDirection.UP)
                return true
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                viewModel.navigate(NavDirection.DOWN)
                return true
            }
            KeyEvent.KEYCODE_FORWARD_DEL -> {
                when {
                    ctrl && shift -> viewModel.requestBulkAction(BulkAction.ForceStopAllExceptProtected)
                    ctrl -> viewModel.requestBulkAction(BulkAction.CloseAllNonPinned)
                    shift && selected != null -> viewModel.performAction(CardAction.ForceStop(selected))
                    selected != null -> viewModel.performAction(CardAction.CloseTask(selected))
                }
                return true
            }
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_SPACE -> {
                viewModel.confirmSelection()
                return true
            }
            KeyEvent.KEYCODE_F5 -> {
                viewModel.refresh()
                return true
            }
            KeyEvent.KEYCODE_HOME -> {
                app.appLauncher.goHome()
                finish()
                return true
            }
            KeyEvent.KEYCODE_I -> {
                selected?.let { viewModel.performAction(CardAction.AppDetails(it)) }
                return true
            }
            KeyEvent.KEYCODE_P -> {
                selected?.let { viewModel.performAction(CardAction.TogglePin(it)) }
                return true
            }
            KeyEvent.KEYCODE_H -> {
                selected?.let { viewModel.performAction(CardAction.ToggleHide(it)) }
                return true
            }
            KeyEvent.KEYCODE_MENU -> {
                startActivity(android.content.Intent(this, SettingsActivity::class.java))
                return true
            }
        }

        // Incremental search: any printable letter/digit not already handled above.
        val unicodeChar = event.unicodeChar
        if (unicodeChar != 0) {
            val ch = unicodeChar.toChar()
            if (ch.isLetterOrDigit()) {
                viewModel.onSearchCharacter(ch)
                return true
            }
        }

        return super.dispatchKeyEvent(event)
    }

    override fun onDestroy() {
        super.onDestroy()
        Logger.d(TAG, "onDestroy")
    }

    private companion object {
        const val TAG = "MainActivity"
    }
}

