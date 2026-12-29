package com.supernova.launcher.data

// Home and dock folders by where they are: "System / To Try" for one inside
// another, so two of the same name can be told apart in a list.
object FolderPaths {

    class Place(val id: String, val path: String)

    // Every folder that can be reached, by path. unnamed stands in for a
    // folder without a name.
    fun all(items: List<LauncherItem>, unnamed: String): List<Place> {
        val places = items.filter { it.itemType == ItemType.FOLDER }
            .mapNotNull { folder -> of(items, folder.id, unnamed)?.let { Place(folder.id, it) } }
        return LabelOrder.sorted(places) { it.path }
    }

    // Null for a folder that is gone, or sits inside one that is.
    fun of(items: List<LauncherItem>, folderId: String, unnamed: String): String? {
        val folder = items.firstOrNull { it.id == folderId && it.itemType == ItemType.FOLDER } ?: return null
        val chain = listOf(folder) + NestedFolders.holders(items, folderId)
        return chain.asReversed().joinToString(" / ") { it.label.ifBlank { unnamed } }
            .takeIf { chain.last().container != ContainerType.FOLDER }
    }

    fun isShown(items: List<LauncherItem>, folderId: String): Boolean = of(items, folderId, "") != null
}
