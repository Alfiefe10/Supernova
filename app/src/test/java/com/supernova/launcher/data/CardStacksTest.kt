package com.supernova.launcher.data

import com.supernova.launcher.feed.FeedCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

// Widget stacks on feed cards: every stack edit runs on the card as on a
// home-screen widget, and restores, uninstalls and the orphan sweep see
// every widget a card holds.
class CardStacksTest {

    private fun card(id: String, widgetId: Int?, vararg rest: StackedWidget, shown: Int = 0) = FeedCard(
        id = id,
        featuredType = "WIDGET",
        featuredTarget = widgetId?.toString(),
        appWidgetId = widgetId,
        widgetProvider = "p.$id/.W",
        stackedWidgets = rest.toList(),
        stackShown = shown
    )

    private fun member(id: String, widgetId: Int?, provider: String = "p.$id/.W") =
        StackedWidget(id = id, appWidgetId = widgetId, widgetProvider = provider, label = "W$id")

    private fun LauncherModel.card(id: String) = feedCards.first { it.id == id }

    @Test
    fun aWidgetAddedToACardMakesItAStack() {
        val model = LauncherModel(feedCards = listOf(card("c", 1)))
        val added = CardStacks.edit(model, "c") { WidgetStackEdits.withAdded(it, "c", member("x", 2)) }
        val stacked = added.card("c")
        assertTrue(CardStacks.isStack(stacked))
        assertEquals(listOf(1, 2), CardStacks.widgetIds(stacked))
        assertEquals(1, stacked.stackShown)
        // The card stays where it was, with everything else it had.
        assertEquals("WIDGET", stacked.featuredType)
    }

    @Test
    fun reorderingACardsStackMovesItsOwnWidgetToo() {
        val model = LauncherModel(feedCards = listOf(card("c", 1, member("x", 2))))
        val edited = CardStacks.edit(model, "c") { WidgetStackEdits.withMembersEdited(it, "c", listOf("x", "c")).first }
        val after = edited.card("c")
        assertEquals(2, after.appWidgetId)
        // The featured target follows the card's own widget.
        assertEquals("2", after.featuredTarget)
        assertEquals(listOf(2, 1), CardStacks.widgetIds(after))
    }

    @Test
    fun anEditOnAHomeScreenWidgetIsLeftToIt() {
        val home = LauncherItem(id = "w", itemType = ItemType.WIDGET, appWidgetId = 5, widgetProvider = "a/.B")
        val model = LauncherModel(items = listOf(home), feedCards = listOf(card("c", 1)))
        val added = CardStacks.edit(model, "w") { WidgetStackEdits.withAdded(it, "w", member("x", 2)) }
        assertEquals(listOf(5, 2), WidgetStacks.widgetIds(added.items.single()))
        assertSame(model.feedCards, added.feedCards)
    }

    @Test
    fun anEditOnNoneLeavesTheModel() {
        val model = LauncherModel(feedCards = listOf(card("c", 1)))
        assertSame(model, CardStacks.edit(model, "gone") { WidgetStackEdits.withShown(it, "gone", 1) })
    }

    @Test
    fun theSweepKeepsEveryWidgetACardHolds() {
        assertEquals(listOf(1, 2, 3), CardStacks.widgetIds(card("c", 1, member("x", 2), member("y", 3))))
    }

    @Test
    fun aRestoreRemapsAndClearsEveryWidgetOfACard() {
        val model = LauncherModel(feedCards = listOf(card("c", 7, member("x", 8, "a/.B"))))
        val remapped = RestoredWidgets.withRemappedIds(model, mapOf(7 to 70, 8 to 80)) { _, _ -> true }
        assertEquals(listOf(70, 80), CardStacks.widgetIds(remapped.card("c")))

        val cleared = RestoredWidgets.withStaleCleared(model) { id, _ -> id == 7 }
        assertEquals(listOf(7), CardStacks.widgetIds(cleared.card("c")))
        assertEquals(1, RestoredWidgets.needingRebind(cleared))
        // A new bind takes a stale id from a card's stack too.
        val claimed = RestoredWidgets.withIdClaimed(model, 8)
        assertEquals(listOf(7), CardStacks.widgetIds(claimed.card("c")))
    }

    @Test
    fun anUninstallTakesItsWidgetsFromACardButNeverItsLast() {
        val model = LauncherModel(
            feedCards = listOf(
                card("c", 1, member("x", 2, "gone/.B")),
                card("solo", 3).copy(widgetProvider = "gone/.C")
            )
        )
        val after = PackageRemoval.applied(model, "gone", 0L, 0L)
        assertEquals(listOf(1), CardStacks.widgetIds(after.card("c")))
        // A card's only widget stays: the card shows it can't be hosted.
        assertEquals(listOf(3), CardStacks.widgetIds(after.card("solo")))
    }
}
