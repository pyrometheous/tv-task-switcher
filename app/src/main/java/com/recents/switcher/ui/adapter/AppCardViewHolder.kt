package com.recents.switcher.ui.adapter

import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.recents.switcher.R
import com.recents.switcher.model.AppInfo
import com.recents.switcher.model.AppSettings
import com.recents.switcher.model.CardSize
import com.recents.switcher.model.TaskState
import com.recents.switcher.system.IconLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * ViewHolder for a single app card. Icon loads are lazy (only for bound/
 * visible holders) and guarded against being applied to a recycled-and-
 * rebound holder via a simple generation tag check.
 */
class AppCardViewHolder(
    itemView: View,
    private val iconLoader: IconLoader,
    private val scope: CoroutineScope,
    private val onLaunch: (AppInfo) -> Unit,
) : RecyclerView.ViewHolder(itemView) {

    private val root: LinearLayout = itemView.findViewById(R.id.card_root)
    private val icon: ImageView = itemView.findViewById(R.id.icon)
    private val runningDot: ImageView = itemView.findViewById(R.id.running_dot)
    private val title: TextView = itemView.findViewById(R.id.title)
    private val subtitle: TextView = itemView.findViewById(R.id.subtitle)

    private var boundPackage: String? = null

    fun bind(app: AppInfo, settings: AppSettings) {
        boundPackage = app.packageName
        applyCardSize(settings.cardSize)
        root.stateListAnimator = android.animation.AnimatorInflater.loadStateListAnimator(
            itemView.context,
            if (settings.animationsEnabled) R.animator.card_focus_animator else R.animator.card_focus_animator_instant,
        )

        title.text = app.label
        root.contentDescription = buildContentDescription(app, settings)
        root.setOnClickListener { onLaunch(app) }

        if (app.isSettingsEntry) {
            runningDot.visibility = View.GONE
            subtitle.visibility = View.GONE
            icon.setImageResource(R.drawable.ic_settings)
            return
        }

        runningDot.visibility =
            if (settings.showRunningIndicator && app.isRunning) View.VISIBLE else View.GONE

        if (settings.showTimestamps && app.lastUsedTime > 0) {
            subtitle.visibility = View.VISIBLE
            subtitle.text = DateUtils.getRelativeTimeSpanString(
                app.lastUsedTime,
                System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS,
            )
        } else {
            subtitle.visibility = View.GONE
        }

        icon.setImageDrawable(iconLoader.peek(app.packageName))
        if (iconLoader.peek(app.packageName) == null) {
            icon.setImageResource(R.drawable.ic_placeholder)
            scope.launch {
                val drawable = iconLoader.load(app.packageName)
                if (boundPackage == app.packageName && drawable != null) {
                    icon.setImageDrawable(drawable)
                }
            }
        }
    }

    private fun applyCardSize(size: CardSize) {
        val ctx = itemView.context
        val (widthRes, heightRes, iconRes) = when (size) {
            CardSize.SMALL -> Triple(R.dimen.card_width_small, R.dimen.card_height_small, R.dimen.card_icon_size_small)
            CardSize.MEDIUM -> Triple(R.dimen.card_width_medium, R.dimen.card_height_medium, R.dimen.card_icon_size_medium)
            CardSize.LARGE -> Triple(R.dimen.card_width_large, R.dimen.card_height_large, R.dimen.card_icon_size_large)
        }
        val lp = root.layoutParams
        lp.width = ctx.resources.getDimensionPixelSize(widthRes)
        lp.height = ctx.resources.getDimensionPixelSize(heightRes)
        root.layoutParams = lp
        val iconSize = ctx.resources.getDimensionPixelSize(iconRes)
        icon.layoutParams = icon.layoutParams.apply {
            width = iconSize
            height = iconSize
        }
    }

    private fun buildContentDescription(app: AppInfo, settings: AppSettings): String {
        val parts = mutableListOf(app.label)
        if (app.isPinned) parts.add(itemView.context.getString(R.string.badge_pinned))
        if (settings.showRunningIndicator && app.isRunning) parts.add(itemView.context.getString(R.string.badge_running))
        return parts.joinToString(", ")
    }

    companion object {
        fun create(
            parent: ViewGroup,
            iconLoader: IconLoader,
            scope: CoroutineScope,
            onLaunch: (AppInfo) -> Unit,
        ): AppCardViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_app_card, parent, false)
            return AppCardViewHolder(view, iconLoader, scope, onLaunch)
        }
    }
}
