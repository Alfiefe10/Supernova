package com.supernova.launcher.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

// "Put new apps in a folder": a new install goes to the end of the chosen
// folder; without that folder, "Add new apps to Home screen" decides as ever.
class NewAppsFolderTest {

    private val newApp = LaunchableApp(packageName = "p.new", className = "c.new", label = "New")
    private val intoTry = LauncherPrefs(gridCols = 4, gridRows = 5, newAppsFolder = "try")

    private fun folder(id: String, label: String, inside: String? = null, rank: Int = 0) = LauncherItem(
        id = id, itemType = ItemType.FOLDER, label = label, rank = rank, folderId = inside,
        container = if (inside == null) ContainerType.WORKSPACE else ContainerType.FOLDER
    )

    private fun app(id: String, inside: String, rank: Int) = LauncherItem(
        id = id, itemType = ItemType.APP, container = ContainerType.FOLDER, folderId = inside, rank = rank,
        label = id, packageName = "p.$id", className = "c.$id"
    )

    // System holds a and To Try, which holds b and c.
    private val model = LauncherModel(
        version = CURRENT_MODEL_VERSION,
        items = listOf(
            folder("system", "System"), app("a", "system", 0), folder("try", "To Try", "system", 1),
            app("b", "try", 0), app("c", "try", 7)
        )
    )

    private fun add(current: LauncherModel, prefs: LauncherPrefs, app: LaunchableApp = newApp, known: Boolean = false) =
        AutoAdd.added(current, app, "id-${app.packageName}", prefs, known)

    private fun LauncherModel.added() = items.single { it.packageName == "p.new" }

    @Test
    fun aNewAppGoesLastInTheChosenSubfolder() {
        val after = add(model, intoTry)
        assertEquals(
            listOf(ContainerType.FOLDER, "try", 8),
            after.added().let { listOf(it.container, it.folderId, it.rank) }
        )
        assertEquals("nothing else moves", model.items, after.items - after.added())
    }

    @Test
    fun theFolderWorksWithAddToHomeOffToo() {
        assertEquals("try", add(model, intoTry.copy(autoAddApps = false)).added().folderId)
    }

    @Test
    fun withTheFolderOffNothingChanges() {
        assertEquals("", LauncherPrefs().newAppsFolder)
        val off = intoTry.copy(newAppsFolder = "")
        assertEquals(AutoAdd.place(model, newApp, "id-p.new", 4, 5), add(model, off))
        assertEquals(ContainerType.WORKSPACE, add(model, off).added().container)
        assertSame(model, add(model, off.copy(autoAddApps = false)))
    }

    @Test
    fun withTheFolderGoneAddToHomeDecides() {
        val gone = model.copy(items = model.items.filterNot { it.id == "try" || it.folderId == "try" })
        assertEquals(ContainerType.WORKSPACE, add(gone, intoTry).added().container)
        assertSame(gone, add(gone, intoTry.copy(autoAddApps = false)))
        assertSame("a missed install isn't added to home", gone, AutoAdd.intoFolder(gone, newApp, "n", "try"))
    }

    @Test
    fun aFolderInsideOneThatIsGoneCountsAsGone() {
        val orphaned = model.copy(items = model.items.filterNot { it.id == "system" })
        assertEquals(ContainerType.WORKSPACE, add(orphaned, intoTry).added().container)
    }

    @Test
    fun anAppAlreadyPlacedAnywhereIsLeftAlone() {
        val placed = app("x", "system", 5).copy(packageName = "p.new")
        listOf(
            placed,
            placed.copy(folderId = "try"),
            placed.copy(container = ContainerType.DOCK, folderId = null),
            placed.copy(container = ContainerType.WORKSPACE, folderId = null)
        ).forEach { item ->
            val before = model.copy(items = model.items + item)
            assertSame("${item.container} ${item.folderId}", before, add(before, intoTry))
        }
    }

    @Test
    fun theSameAppOfAnotherProfileIsAnotherApp() {
        val work = app("x", "system", 5).copy(packageName = "p.new", userSerial = 10L)
        val after = add(model.copy(items = model.items + work), intoTry)
        assertEquals(listOf(10L, 0L), after.items.filter { it.packageName == "p.new" }.map { it.userSerial })
    }

    @Test
    fun anAppThatOnlyCameBackStaysOut() {
        assertSame(model, add(model, intoTry, known = true))
    }

    // Every open screen hears each install, and they come one after another.
    @Test
    fun severalInstallsHeardTwiceGoInOnceEach() {
        val apps = listOf("p.1", "p.2", "p.3").map { newApp.copy(packageName = it) }
        val after = (apps + apps).fold(model) { current, app -> add(current, intoTry, app) }
        val inside = NestedFolders.members(after.items, "try").sortedBy { it.rank }.map { it.packageName }
        assertEquals(listOf("p.b", "p.c", "p.1", "p.2", "p.3"), inside)
    }

    @Test
    fun aFolderRemovedBetweenTwoInstallsOnlyChangesTheSecond() {
        val first = add(model, intoTry)
        val removed = first.copy(items = first.items.filterNot { it.id == "try" || it.folderId == "try" })
        val second = add(removed, intoTry, newApp.copy(packageName = "p.2"))
        assertEquals(ContainerType.WORKSPACE, second.items.single { it.packageName == "p.2" }.container)
    }

    @Test
    fun renamingOrMovingTheFolderKeepsTheChoice() {
        val moved = model.copy(
            items = model.items.map {
                if (it.id == "try") it.copy(label = "Later", container = ContainerType.DOCK, folderId = null) else it
            }
        )
        assertEquals("try", add(moved, intoTry).added().folderId)
        assertEquals("Later", FolderPaths.of(moved.items, "try", "Folder"))
    }

    @Test
    fun aBackupBringsTheChoiceAndItsFolderBackTogether() {
        val json = Json { encodeDefaults = true }
        val raw = json.encodeToString(BackupPayload.serializer(), BackupPayload(1, 1L, model, intoTry))
        val read = json.decodeFromString(BackupPayload.serializer(), raw)
        assertEquals("System / To Try", FolderPaths.of(read.model.items, read.prefs.newAppsFolder, "Folder"))
        assertEquals("try", add(read.model, read.prefs).added().folderId)
    }

    @Test
    fun foldersAreListedByWhereTheyAre() {
        val items = model.items + listOf(
            folder("games", "Games"), folder("try2", "To Try", "games"), folder("blank", " "),
            folder("lost", "Lost", "nowhere")
        )
        assertEquals(
            listOf("Folder", "Games", "Games / To Try", "System", "System / To Try"),
            FolderPaths.all(items, "Folder").map { it.path }
        )
        assertNull(FolderPaths.of(items, "lost", "Folder"))
        assertNull("an app is no folder", FolderPaths.of(items, "a", "Folder"))
        assertTrue(FolderPaths.isShown(items, "try2"))
    }

    @Test
    fun `the folder stays with one app left, and still takes the next one`() {
        val chosen = model.copy(newAppsFolder = "try")
        val left = ItemRemoval.removed(chosen, "b")
        assertEquals(listOf("system", "a", "try", "c"), left.items.map { it.id })
        assertEquals("try", left.items.single { it.id == "c" }.folderId)
        assertEquals("try", add(left, intoTry).added().folderId)
        // Uninstalling an app goes the same way.
        assertTrue(PackageRemoval.applied(chosen, "p.b", 0L, 0L).items.any { it.id == "try" })
    }

    @Test
    fun `an empty folder goes, and any other folder gives way as ever`() {
        val emptied = ItemRemoval.removed(ItemRemoval.removed(model.copy(newAppsFolder = "try"), "b"), "c")
        assertTrue(emptied.items.none { it.id == "try" })
        assertTrue(ItemRemoval.removed(model, "b").items.none { it.id == "try" })
    }

    @Test
    fun `the chosen folder isn't written with the layout`() {
        val chosen = model.copy(newAppsFolder = "try")
        assertEquals(
            Json.encodeToString(LauncherModel.serializer(), model),
            Json.encodeToString(LauncherModel.serializer(), chosen)
        )
    }
}
