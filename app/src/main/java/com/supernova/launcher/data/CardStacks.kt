package com.supernova.launcher.data

import com.supernova.launcher.feed.CardItems
import com.supernova.launcher.feed.FeedCard

// Widget stacks on feed cards. A widget card holds a stack as a home-screen
// widget does: its own widget first, then FeedCard.stackedWidgets. Every
// stack edit (WidgetStackEdits) is written for a widget item; a card's runs
// on the card seen as one, and is written back, so the home screen and the
// feed share every rule. Pure for tests.
object CardStacks {

    fun isStack(card: FeedCard): Boolean = CardItems.isWidget(card) && card.stackedWidgets.isNotEmpty()

    // The card as the widget item its stack edits work on.
    fun asItem(card: FeedCard): LauncherItem = LauncherItem(
        id = card.id,
        itemType = ItemType.WIDGET,
        appWidgetId = card.appWidgetId,
        widgetProvider = card.widgetProvider,
        stackedWidgets = card.stackedWidgets,
        stackShown = card.stackShown,
        stackOptions = card.stackOptions
    )

    // The card holding what `item` (its stack, edited) holds.
    fun withItem(card: FeedCard, item: LauncherItem): FeedCard = card.copy(
        // The featured target names the card's own widget too.
        featuredTarget = item.appWidgetId?.toString() ?: card.featuredTarget,
        appWidgetId = item.appWidgetId,
        widgetProvider = item.widgetProvider,
        stackedWidgets = item.stackedWidgets,
        stackShown = item.stackShown,
        stackOptions = item.stackOptions
    )

    // The card's widgets, its own first; any card's own, as before stacks.
    fun members(card: FeedCard): List<StackedWidget> =
        if (CardItems.isWidget(card)) {
            WidgetStacks.members(asItem(card))
        } else {
            listOf(StackedWidget(card.id, card.appWidgetId, card.widgetProvider))
        }

    // Every host id the card holds.
    fun widgetIds(card: FeedCard): List<Int> = members(card).mapNotNull { it.appWidgetId }

    // A stack edit on whichever holds `id`: a home-screen widget, or a widget
    // card. A card's last widget can't go - the card keeps it, as a card
    // with no widget is a card removed, the feed's own doing.
    fun edit(model: LauncherModel, id: String, change: (LauncherModel) -> LauncherModel): LauncherModel {
        val card = model.feedCards.firstOrNull { it.id == id && CardItems.isWidget(it) }
        return when {
            model.items.any { it.id == id } -> change(model)
            card == null -> model
            else -> editCard(model, card, change)
        }
    }

    private fun editCard(
        model: LauncherModel,
        card: FeedCard,
        change: (LauncherModel) -> LauncherModel
    ): LauncherModel {
        val item = change(LauncherModel(items = listOf(asItem(card)))).items.firstOrNull { it.id == card.id }
        val next = item?.let { withItem(card, it) }
        return if (next == null || next == card) {
            model
        } else {
            model.copy(feedCards = model.feedCards.map { if (it.id == card.id) next else it })
        }
    }

    // Each card's widgets through `transform` (a restore's ids, an app's
    // widgets going); null drops that widget, but never a card's last.
    fun mapCards(model: LauncherModel, transform: (StackedWidget) -> StackedWidget?): List<FeedCard> =
        model.feedCards.map { card ->
            if (!CardItems.isWidget(card)) {
                // An id a card no longer shows, as before stacks.
                val alone = StackedWidget(card.id, card.appWidgetId, card.widgetProvider)
                val mapped = if (card.appWidgetId == null) null else transform(alone)
                return@map mapped?.let { card.copy(appWidgetId = it.appWidgetId) } ?: card
            }
            val item = asItem(card)
            val mapped = WidgetStacks.mapMembers(item, transform)
                ?: WidgetStacks.mapMembers(item) { member -> transform(member) ?: member }
                ?: item
            if (mapped == item) card else withItem(card, mapped)
        }
}
