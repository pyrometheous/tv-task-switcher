package com.recents.switcher.ui.adapter

import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import com.recents.switcher.model.AppInfo
import com.recents.switcher.model.AppSettings
import com.recents.switcher.system.IconLoader
import kotlinx.coroutines.CoroutineScope

/**
 * Horizontal carousel adapter. Uses [ListAdapter] + [DiffUtil] so cards can
 * be removed (task closed) or reordered (pin toggled) without a full
 * rebind, keeping scroll position stable and avoiding unnecessary
 * allocations during updates.
 */
class AppCardAdapter(
    private val iconLoader: IconLoader,
    private val scope: CoroutineScope,
    private var settings: AppSettings,
    private val onLaunch: (AppInfo) -> Unit,
) : ListAdapter<AppInfo, AppCardViewHolder>(DIFF_CALLBACK) {

    fun updateSettings(newSettings: AppSettings) {
        settings = newSettings
        notifyItemRangeChanged(0, itemCount)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppCardViewHolder =
        AppCardViewHolder.create(parent, iconLoader, scope, onLaunch)

    override fun onBindViewHolder(holder: AppCardViewHolder, position: Int) {
        holder.bind(getItem(position), settings)
    }

    companion object {
        private val DIFF_CALLBACK = object : DiffUtil.ItemCallback<AppInfo>() {
            override fun areItemsTheSame(oldItem: AppInfo, newItem: AppInfo) =
                oldItem.packageName == newItem.packageName

            override fun areContentsTheSame(oldItem: AppInfo, newItem: AppInfo) =
                oldItem == newItem
        }
    }
}
