package com.supernova.launcher.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetStacksTest {

    private fun widget(id: String, widgetId: Int?, page: Int = 0, x: Int = 0, y: Int = 0) = LauncherItem(
        id = id,
        itemType = ItemType.WIDGET,
        page = page,
        cellX = x,
        cellY = y,
        spanX = 2,
        spanY = 2,
        appWidgetId = widgetId,
        widgetProvider = "p.$id/.W",
        label = "W$id"
    )

    private fun member(id: String, widgetId: Int?, provider: String = "p.$id/.W") =
        StackedWidget(id = id, appWidgetId = widgetId, widgetProvider = provider, label = "W$id")

    private fun LauncherModel.item(id: String) = items.first { it.id == id }

    private fun stack(id: String, first: Int, vararg rest: StackedWidget, shown: Int = 0) =
        widget(id, first).copy(stackedWidgets = rest.toList(), stackShown = shown)

    @Test
    fun aPlainWidgetIsAStackOfOne() {
        val plain = widget("a", 1)
        assertFalse(WidgetStacks.isStack(plain))
        assertEquals(1, WidgetStacks.size(plain))
        assertEquals(listOf(1), WidgetStacks.widgetIds(plain))
        assertEquals("a", WidgetStacks.shown(plain).id)
    }

    @Test
    fun droppingAWidgetOnAnotherStacksThemInTheTargetsCells() {
        val target = widget("t", 1, x = 1, y = 2).copy(widgetPadding = 6, halfCells = true)
        val moving = widget("m", 2, x = 3, y = 0)
        val model = LauncherModel(items = listOf(target, moving, widget("other", 3, page = 1)))

        val stacked = WidgetStackEdits.stackedOnto(model, "m", "t")!!

        assertEquals(listOf("t", "other"), stacked.items.map { it.id })
        val result = stacked.item("t")
        assertTrue(WidgetStacks.isStack(result))
        assertEquals(listOf(1, 2), WidgetStacks.widgetIds(result))
        // The target's place, size and padding; the newcomer in view.
        assertEquals(1, result.cellX)
        assertEquals(2, result.cellY)
        assertEquals(6, result.widgetPadding)
        assertTrue(result.halfCells)
        assertEquals(1, result.stackShown)
        assertEquals("m", WidgetStacks.shown(result).id)
        assertEquals("p.m/.W", WidgetStacks.shown(result).widgetProvider)
    }

    @Test
    fun aStackDroppedOnAStackBringsAllItsWidgets() {
        val target = stack("t", 1, member("x", 2))
        val moving = stack("m", 3, member("y", 4), shown = 1)
        val stacked = WidgetStackEdits.stackedOnto(LauncherModel(items = listOf(target, moving)), "m", "t")!!
        val result = stacked.item("t")
        assertEquals(listOf(1, 2, 3, 4), WidgetStacks.widgetIds(result))
        // The moving stack's widget that was in view stays in view.
        assertEquals(4, WidgetStacks.shown(result).appWidgetId)
        assertEquals(WidgetStacks.members(result).size, WidgetStacks.members(result).map { it.id }.toSet().size)
    }

    @Test
    fun onlyHomeScreenWidgetsStack() {
        val app = LauncherItem(id = "app", itemType = ItemType.APP)
        val model = LauncherModel(items = listOf(widget("t", 1), app, widget("m", 2)))
        assertNull(WidgetStackEdits.stackedOnto(model, "app", "t"))
        assertNull(WidgetStackEdits.stackedOnto(model, "m", "app"))
        assertNull(WidgetStackEdits.stackedOnto(model, "t", "t"))
        assertNull(WidgetStackEdits.stackedOnto(model, "m", "gone"))
    }

    @Test
    fun anAddedWidgetJoinsTheEndAndShows() {
        val model = LauncherModel(items = listOf(stack("t", 1, member("x", 2))))
        val added = WidgetStackEdits.withAdded(model, "t", member("new", 9)).item("t")
        assertEquals(listOf(1, 2, 9), WidgetStacks.widgetIds(added))
        assertEquals(2, added.stackShown)
    }

    @Test
    fun removingAWidgetKeepsTheNextInViewAndALastOneIsAPlainWidget() {
        val model = LauncherModel(items = listOf(stack("t", 1, member("x", 2), member("y", 3), shown = 1)))

        val (once, removed) = WidgetStackEdits.withoutMember(model, "t", 1)!!
        assertEquals(2, removed.appWidgetId)
        val left = once.item("t")
        assertEquals(listOf(1, 3), WidgetStacks.widgetIds(left))
        assertEquals(3, WidgetStacks.shown(left).appWidgetId)

        // The stack's first widget leaving: the next one becomes the item's own.
        val (twice, first) = WidgetStackEdits.withoutMember(once, "t", 0)!!
        assertEquals(1, first.appWidgetId)
        assertEquals("t", first.id)
        val plain = twice.item("t")
        assertFalse(WidgetStacks.isStack(plain))
        assertEquals(3, plain.appWidgetId)
        assertEquals("p.y/.W", plain.widgetProvider)
        assertEquals("Wy", plain.label)
        assertEquals(0, plain.stackShown)

        // A plain widget is removed as an item, not from a stack.
        assertNull(WidgetStackEdits.withoutMember(twice, "t", 0))
    }

    @Test
    fun undoPutsTheRemovedWidgetBackWhereItWas() {
        val model = LauncherModel(items = listOf(stack("t", 1, member("x", 2), member("y", 3))))
        val (without, removed) = WidgetStackEdits.withoutMember(model, "t", 0)!!
        val restored = WidgetStackEdits.withMemberRestored(without, "t", removed, 0)!!.item("t")
        assertEquals(listOf(1, 2, 3), WidgetStacks.widgetIds(restored))
        assertEquals(0, restored.stackShown)
        // Every widget still has an id of its own within the stack.
        assertEquals(3, WidgetStacks.members(restored).map { it.id }.toSet().size)
        // A double undo changes nothing; a stack gone meanwhile can't take it.
        val again = WidgetStackEdits.withMemberRestored(LauncherModel(items = listOf(restored)), "t", removed, 0)!!
        assertEquals(listOf(1, 2, 3), WidgetStacks.widgetIds(again.item("t")))
        assertNull(WidgetStackEdits.withMemberRestored(LauncherModel(), "t", removed, 0))
    }

    @Test
    fun reorderingKeepsTheWidgetInView() {
        val model = LauncherModel(items = listOf(stack("t", 1, member("x", 2), member("y", 3), shown = 2)))
        val (next, removed) = WidgetStackEdits.withMembersEdited(model, "t", listOf("y", "t", "x"))
        val moved = next.item("t")
        assertEquals(listOf(3, 1, 2), WidgetStacks.widgetIds(moved))
        assertEquals(0, moved.stackShown)
        assertEquals(3, moved.appWidgetId)
        assertTrue(removed.isEmpty())
    }

    @Test
    fun editingTakesOffTheWidgetsLeftOut() {
        val model = LauncherModel(items = listOf(stack("t", 1, member("x", 2), member("y", 3), shown = 2)))
        val (next, removed) = WidgetStackEdits.withMembersEdited(model, "t", listOf("t", "y"))
        assertEquals(listOf(1, 3), WidgetStacks.widgetIds(next.item("t")))
        assertEquals(1, next.item("t").stackShown)
        assertEquals(listOf(2), removed.map { it.appWidgetId })
    }

    @Test
    fun editingDownToOneMakesAPlainWidgetAndMovesTheViewOn() {
        val model = LauncherModel(items = listOf(stack("t", 1, member("x", 2), member("y", 3), shown = 2)))
        val (next, removed) = WidgetStackEdits.withMembersEdited(model, "t", listOf("x"))
        val single = next.item("t")
        assertFalse(WidgetStacks.isStack(single))
        assertEquals(2, single.appWidgetId)
        assertEquals(0, single.stackShown)
        assertEquals(listOf(1, 3), removed.map { it.appWidgetId })
    }

    @Test
    fun aWidgetInViewThatGoesLeavesTheNextInView() {
        val model = LauncherModel(items = listOf(stack("t", 1, member("x", 2), member("y", 3), shown = 1)))
        // The one in view (x) goes: the one after it comes.
        val afterX = WidgetStacks.mapMembers(model.item("t")) { it.takeUnless { m -> m.id == "x" } }!!
        assertEquals(listOf(1, 3), WidgetStacks.widgetIds(afterX))
        assertEquals(3, WidgetStacks.shown(afterX).appWidgetId)
        // The last one in view goes: the one before it comes.
        val last = model.item("t").copy(stackShown = 2)
        val afterY = WidgetStacks.mapMembers(last) { it.takeUnless { m -> m.id == "y" } }!!
        assertEquals(2, WidgetStacks.shown(afterY).appWidgetId)
    }

    @Test
    fun aNewlyBoundIdIsTakenFromAStaleHolder() {
        // Android handed out again the dead id 4 a stack member still named.
        val model = LauncherModel(items = listOf(stack("t", 2, member("x", 3), member("y", 4)), widget("w", 5)))
        val claimed = RestoredWidgets.withIdClaimed(model, 4)
        assertEquals(listOf(2, 3), WidgetStacks.widgetIds(claimed.item("t")))
        assertEquals(3, WidgetStacks.size(claimed.item("t")))
        assertEquals(1, RestoredWidgets.needingRebind(claimed))
        // Then bound to the member it was meant for, it is held once.
        val bound = WidgetStackEdits.withMemberWidgetId(claimed, "t", "x", 4)
        assertEquals(listOf(2, 4), WidgetStacks.widgetIds(bound.item("t")))
        // An id no one holds changes nothing.
        assertSame(model, RestoredWidgets.withIdClaimed(model, 9))
    }

    @Test
    fun anEditNamingNoneChangesNothing() {
        val model = LauncherModel(items = listOf(stack("t", 1, member("x", 2))))
        assertSame(model, WidgetStackEdits.withMembersEdited(model, "t", emptyList()).first)
        assertSame(model, WidgetStackEdits.withMembersEdited(model, "t", listOf("nope")).first)
        assertSame(model, WidgetStackEdits.withMembersEdited(model, "gone", listOf("t")).first)
    }

    @Test
    fun aWidgetThatWentWhileEditingIsPassedOver() {
        // y's app went while Edit stack was open: Done still saves the rest.
        val model = LauncherModel(items = listOf(stack("t", 1, member("x", 2))))
        val (next, removed) = WidgetStackEdits.withMembersEdited(model, "t", listOf("x", "y", "t"))
        assertEquals(listOf(2, 1), WidgetStacks.widgetIds(next.item("t")))
        assertTrue(removed.isEmpty())
    }

    @Test
    fun splittingOutMakesAWidgetOfItsOwnWithTheStacksPlace() {
        val model = LauncherModel(items = listOf(stack("t", 1, member("x", 2)).copy(widgetPadding = 4)))
        val (without, single) = WidgetStackEdits.splitOut(model, "t", 1, "new")!!
        assertEquals(listOf(1), WidgetStacks.widgetIds(without.item("t")))
        assertEquals("new", single.id)
        assertEquals(2, single.appWidgetId)
        assertEquals("p.x/.W", single.widgetProvider)
        assertEquals(4, single.widgetPadding)
        assertTrue(single.stackedWidgets.isEmpty())
    }

    @Test
    fun splittingOutOfADockStackGoesToThePageInView() {
        val docked = stack("t", 1, member("x", 2)).copy(container = ContainerType.DOCK, rank = 2, spanY = 1)
        val (without, single) = WidgetStackEdits.splitOut(LauncherModel(items = listOf(docked)), "t", 1, "new", 3)!!
        assertEquals(ContainerType.DOCK, without.item("t").container)
        assertEquals(ContainerType.WORKSPACE, single.container)
        assertEquals(3, single.page)
        assertEquals(0, single.rank)
    }

    @Test
    fun showingAWidgetIsClampedToTheStack() {
        val model = LauncherModel(items = listOf(stack("t", 1, member("x", 2))))
        assertEquals(1, WidgetStackEdits.withShown(model, "t", 5).item("t").stackShown)
        assertSame(model, WidgetStackEdits.withShown(model, "t", 0))
    }

    @Test
    fun aRestoredStackWidgetTakesItsNewId() {
        val model = LauncherModel(items = listOf(stack("t", 1, member("x", null))))
        val rebound = WidgetStackEdits.withMemberWidgetId(model, "t", "x", 42).item("t")
        assertEquals(listOf(1, 42), WidgetStacks.widgetIds(rebound))
    }

    @Test
    fun restoreRemapsAndClearsEveryWidgetInAStack() {
        val model = LauncherModel(items = listOf(stack("t", 7, member("x", 8, "a/.B"), member("y", 9, "a/.C"))))
        val remapped = RestoredWidgets.withRemappedIds(model, mapOf(7 to 70, 8 to 80, 9 to 90)) { id, _ -> id != 90 }
        assertEquals(listOf(70, 80, 9), WidgetStacks.widgetIds(remapped.item("t")))

        val cleared = RestoredWidgets.withStaleCleared(model) { id, _ -> id == 8 }
        assertEquals(listOf(null, 8, null), WidgetStacks.members(cleared.item("t")).map { it.appWidgetId })
        assertEquals(2, RestoredWidgets.needingRebind(cleared))
    }

    @Test
    fun uninstallingAnAppTakesOnlyItsWidgetsFromAStack() {
        val stack = widget("t", 1).copy(
            widgetProvider = "gone/.A",
            stackedWidgets = listOf(member("x", 2, "kept/.B"), member("y", 3, "gone/.C"))
        )
        val alone = widget("solo", 4).copy(widgetProvider = "gone/.D")
        val model = LauncherModel(items = listOf(stack, alone))

        val after = PackageRemoval.applied(model, "gone", 0L, 0L)

        assertEquals(listOf("t"), after.items.map { it.id })
        val left = after.item("t")
        assertFalse(WidgetStacks.isStack(left))
        assertEquals(2, left.appWidgetId)
        assertEquals("kept/.B", left.widgetProvider)

        // A stack of that app's widgets only goes whole.
        val allGone = LauncherModel(items = listOf(stack.copy(stackedWidgets = listOf(member("y", 3, "gone/.C")))))
        assertTrue(PackageRemoval.applied(allGone, "gone", 0L, 0L).items.isEmpty())
        // Another app's uninstall leaves the stack as it is.
        assertSame(model, PackageRemoval.applied(model, "other", 0L, 0L))
    }

    @Test
    fun aLayoutFromBeforeStacksStillReads() {
        val json = Json { ignoreUnknownKeys = true }
        val old = """{"version":6,"items":[{"id":"w","itemType":"WIDGET","appWidgetId":5,"widgetProvider":"a/.B"}]}"""
        val item = json.decodeFromString(LauncherModel.serializer(), old).item("w")
        assertTrue(item.stackedWidgets.isEmpty())
        assertEquals(0, item.stackShown)

        // And a stack reads back as it was written.
        val model = LauncherModel(items = listOf(stack("t", 1, member("x", 2), shown = 1)))
        val written = json.encodeToString(LauncherModel.serializer(), model)
        val back = json.decodeFromString(LauncherModel.serializer(), written)
        assertEquals(model, back)
        assertNotEquals(back.item("t").stackedWidgets, emptyList<StackedWidget>())
    }
}
