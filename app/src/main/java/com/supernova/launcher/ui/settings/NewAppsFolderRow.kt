package com.supernova.launcher.ui.settings

import android.content.Context
import com.supernova.launcher.R
import com.supernova.launcher.data.FolderPaths
import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.data.Pref
import com.supernova.launcher.ui.LauncherViewModel

// "Put new apps in a folder": Off, or one of the home and dock folders, by
// its path. The setting holds the folder's id and keeps it while the folder
// is gone: an undo or a restored layout brings it back.
internal class NewAppsFolderRow(
    private val context: Context,
    private val viewModel: LauncherViewModel,
    private val actions: SettingsCatalogue.Actions
) {
    private val off get() = context.getString(R.string.mode_off)
    private val unnamed get() = context.getString(R.string.folder)

    fun row() = SettingItem.Row(R.string.new_apps_folder, subtitle = ::current, onClick = ::pick)

    private fun current(prefs: LauncherPrefs): CharSequence? {
        val state = viewModel.state.value
        return when {
            prefs.newAppsFolder.isEmpty() -> off
            !state.loaded -> null
            else -> FolderPaths.of(state.model.items, prefs.newAppsFolder, unnamed)
                ?: context.getString(R.string.new_apps_folder_gone)
        }
    }

    private fun pick() {
        val state = viewModel.state.value
        val folders = FolderPaths.all(state.model.items, unnamed)
        val ids = listOf("") + folders.map { it.id }
        actions.pickChoice(
            Choice(
                R.string.new_apps_folder,
                labels = listOf(off) + folders.map { it.path },
                selected = ids.indexOf(state.prefs.newAppsFolder),
                onPick = { viewModel.set(Pref.newAppsFolder, ids[it]) }
            )
        )
    }
}
