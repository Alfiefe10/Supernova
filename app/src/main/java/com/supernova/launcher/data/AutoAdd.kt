package com.supernova.launcher.data

// Where a new install goes: into the folder chosen for new apps while there
// is one, else where "Add new apps to Home screen" puts it. An app that is
// already on the home screen, in the dock or in any of their folders stays
// where it is.
object AutoAdd {

    // knownApp: it only came back (unarchived, say), so the folder, which is
    // for new apps, doesn't take it.
    fun added(
        current: LauncherModel,
        app: LaunchableApp,
        itemId: String,
        prefs: LauncherPrefs,
        knownApp: Boolean
    ): LauncherModel = when {
        FolderPaths.isShown(current.items, prefs.newAppsFolder) ->
            if (knownApp) current else intoFolder(current, app, itemId, prefs.newAppsFolder)
        prefs.autoAddApps -> place(current, app, itemId, prefs.gridCols, prefs.gridRows)
        else -> current
    }

    // The folder's last item. Nothing changes with the folder gone.
    fun intoFolder(current: LauncherModel, app: LaunchableApp, itemId: String, folderId: String): LauncherModel {
        if (isPlaced(current, app) || !FolderPaths.isShown(current.items, folderId)) return current
        val lastRank = NestedFolders.members(current.items, folderId).maxOfOrNull { it.rank } ?: -1
        val item = LauncherItem(
            id = itemId,
            itemType = ItemType.APP,
            container = ContainerType.FOLDER,
            folderId = folderId,
            rank = lastRank + 1,
            label = app.label,
            packageName = app.packageName,
            className = app.className,
            userSerial = app.userSerial
        )
        return current.copy(items = current.items + item)
    }

    private fun isPlaced(current: LauncherModel, app: LaunchableApp): Boolean = current.items.any {
        it.itemType == ItemType.APP && it.packageName == app.packageName && it.userSerial == app.userSerial
    }

    // Pages are searched from the first, top row first; with every page full
    // the app goes on a new page after the last. Only when no page can be
    // added is it left out.
    fun place(current: LauncherModel, app: LaunchableApp, itemId: String, cols: Int, rows: Int): LauncherModel {
        val spot = if (isPlaced(current, app)) null else spotFor(current, cols, rows)
        return if (spot == null) {
            current
        } else {
            val (page, cell) = spot
            val item = LauncherItem(
                id = itemId,
                itemType = ItemType.APP,
                container = ContainerType.WORKSPACE,
                page = page,
                cellX = cell.first,
                cellY = cell.second,
                label = app.label,
                packageName = app.packageName,
                className = app.className,
                userSerial = app.userSerial
            )
            current.copy(items = current.items + item, pageCount = maxOf(current.pageCount, page + 1))
        }
    }

    private fun spotFor(current: LauncherModel, cols: Int, rows: Int): Pair<Int, Pair<Int, Int>>? {
        // The pager shows a page for every item, whatever pageCount says.
        val shown = maxOf(
            1,
            current.pageCount,
            (current.items.filter { it.container == ContainerType.WORKSPACE }.maxOfOrNull { it.page } ?: -1) + 1
        )
        return (0 until shown).firstNotNullOfOrNull { page ->
            WorkspaceGeometry.findFreeCell(current, page, 1, 1, cols, rows)?.let { page to it }
        } ?: (shown to (0 to 0)).takeIf { shown < LauncherRepository.MAX_PAGES }
    }
}
