package com.recents.switcher.system

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.util.LruCache
import com.recents.switcher.util.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Loads and caches application icons. Only ever loads icons for cards that
 * are actually visible (called lazily from the RecyclerView adapter's
 * onBindViewHolder), and keeps at most ~32 entries to bound memory use on
 * very low-RAM hardware.
 */
class IconLoader(private val context: Context) {

    private val cache = object : LruCache<String, Drawable>(CACHE_SIZE) {}

    suspend fun load(packageName: String): Drawable? {
        cache.get(packageName)?.let { return it }
        return withContext(Dispatchers.IO) {
            try {
                val drawable = context.packageManager.getApplicationIcon(packageName)
                cache.put(packageName, drawable)
                drawable
            } catch (e: PackageManager.NameNotFoundException) {
                Logger.d(TAG, "Icon not found for $packageName")
                null
            } catch (e: Exception) {
                Logger.d(TAG, "Icon load failed for $packageName: ${e.message}")
                null
            }
        }
    }

    /** Synchronous cache peek, safe to call from the main thread. */
    fun peek(packageName: String): Drawable? = cache.get(packageName)

    fun clear() = cache.evictAll()

    private companion object {
        const val TAG = "IconLoader"
        const val CACHE_SIZE = 32
    }
}
