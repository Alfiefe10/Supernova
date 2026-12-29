package com.supernova.launcher.ui

import android.os.Looper
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.isActive

// The first open of the search window inflated it and a whole screen of app
// tiles on the tap. Once the apps are known it is done while the main thread
// is idle, a tile at a time, as the drawer's are (AppDrawerAdapter.prefillPool).
class SearchPrefill(
    private val root: View,
    private val scope: CoroutineScope,
    private val isOpen: () -> Boolean
) {
    private var started = false

    // `prepare` readies the window and gives its list, or null for one with
    // no grid to fill.
    fun whenIdle(prepare: () -> Pair<SearchResultsAdapter, RecyclerView>?) {
        if (started) return
        started = true
        var target: Pair<SearchResultsAdapter, RecyclerView>? = null
        Looper.myQueue().addIdleHandler {
            val ready = target
            when {
                isOpen() || !scope.isActive -> false
                ready == null -> {
                    target = prepare()
                    target != null
                }
                else -> ready.first.stockTile(ready.second, screenLines(ready.first))
            }
        }
    }

    // The grid lines that fill the screen.
    private fun screenLines(adapter: SearchResultsAdapter): Int {
        val row = adapter.tileLook?.rowPx?.takeIf { it > 0 } ?: root.dp(TILE_MIN_HEIGHT_DP).toInt()
        return root.height / row + 1
    }

    private companion object {
        // item_drawer_app's own, for rows with no set height.
        const val TILE_MIN_HEIGHT_DP = 98f
    }
}
