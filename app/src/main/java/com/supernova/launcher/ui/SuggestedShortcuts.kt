package com.supernova.launcher.ui

import android.graphics.drawable.Drawable
import com.supernova.launcher.data.AppCatalog
import com.supernova.launcher.data.LaunchableApp
import com.supernova.launcher.runLogged
import com.supernova.launcher.search.AppSearchProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// "Suggested shortcuts": the first shortcuts of the most-launched
// apps, shown as icon+label pills on the feed page and in the search window.
// Launchers are left out: trying one out racks up launches, and its
// shortcuts ("Launcher settings", "Set launcher") are no use from inside
// another home app.
//
// Reading them asks the system once per app and draws an icon for each: off
// the main thread, so the search window's opening doesn't wait for it. It
// shows the ones last read, and reads them again each time it opens.
class SuggestedShortcuts(private val scope: CoroutineScope, private val viewModel: LauncherViewModel) {

    class Pill(
        val label: String,
        val icon: Drawable?,
        val packageName: String,
        val shortcutId: String,
        val userSerial: Long
    ) {
        // The gesture LAUNCH_SHORTCUT payload encoding.
        val target: String get() = "$packageName|$shortcutId@$userSerial"
    }

    private var lastRead: List<Pill> = emptyList()
    private var pending: Job? = null

    // Suggested shortcuts are app shortcuts too: "Search app shortcuts" off
    // leaves them out (#510).
    fun pills(): List<Pill> =
        if (enabled()) stillVisible(lastRead, viewModel.visibleApps()) else emptyList()

    fun reload(onChange: () -> Unit) {
        pending?.cancel()
        if (!enabled()) return
        pending = scope.launch {
            val shown = lastRead.map { it.target to it.label }
            val catalog = viewModel.appCatalog()
            val apps = viewModel.visibleApps()
            val counts = viewModel.launchCounts()
            lastRead = withContext(Dispatchers.IO) {
                runLogged("load suggested shortcuts") { read(catalog, apps, counts) }.getOrDefault(emptyList())
            }
            if (lastRead.map { it.target to it.label } != shown) onChange()
        }
    }

    private fun enabled() = viewModel.state.value.prefs.searchShortcuts

    private fun read(catalog: AppCatalog, apps: List<LaunchableApp>, counts: Map<String, Int>): List<Pill> {
        val launchers = catalog.homePackages()
        val topApps = apps
            .filterNot { it.packageName in launchers }
            .sortedByDescending { counts[AppSearchProvider.countKey(it)] ?: 0 }
            .take(8)
        return buildList {
            for (app in topApps) {
                if (size >= MAX_PILLS) break
                catalog.appShortcuts(app.packageName, app.userSerial).take(2).forEach { shortcut ->
                    if (size < MAX_PILLS) {
                        add(
                            Pill(
                                label = (shortcut.shortLabel ?: shortcut.longLabel ?: app.label).toString(),
                                icon = catalog.shortcutIcon(shortcut) ?: catalog.iconFor(app),
                                packageName = app.packageName,
                                shortcutId = shortcut.id,
                                userSerial = app.userSerial
                            )
                        )
                    }
                }
            }
        }
    }

    companion object {
        private const val MAX_PILLS = 12

        // Without those of an app hidden, locked away or uninstalled since.
        fun stillVisible(pills: List<Pill>, apps: List<LaunchableApp>): List<Pill> {
            if (pills.isEmpty()) return pills
            val visible = apps.mapTo(HashSet()) { it.userSerial to it.packageName }
            return pills.filter { (it.userSerial to it.packageName) in visible }
        }
    }
}
