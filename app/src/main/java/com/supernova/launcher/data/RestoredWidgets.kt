package com.supernova.launcher.data

// A backup's widget ids mean something only on the install that wrote it, and
// then only while they are still bound: any other is cleared, so it can't show
// someone else's widget. The provider stays, for WidgetController to bind a
// new id to.
internal object RestoredWidgets {

    // What the import's message counts: widgets and widget cards with no id.
    fun needingRebind(model: LauncherModel): Int =
        model.items.filter { it.itemType == ItemType.WIDGET }
            .sumOf { item -> WidgetStacks.members(item).count { it.appWidgetId == null } } +
            model.feedCards.sumOf { card ->
                CardStacks.members(card).count { it.widgetProvider != null && it.appWidgetId == null }
            }

    // Android's own restore (WidgetHostRestore) re-bound every widget under a
    // new id and had its app move the settings across, so a layout saved with
    // the dead ids only has to follow the map: those widgets then come up as
    // they were, with no setup to repeat. A new id is taken only while it is
    // really bound to the provider the item was saved with - a map from some
    // other restore must never park a stranger's widget in a cell.
    fun withRemappedIds(
        model: LauncherModel,
        oldToNew: Map<Int, Int>,
        widgetBound: (appWidgetId: Int, provider: String?) -> Boolean
    ): LauncherModel {
        if (oldToNew.isEmpty()) return model
        fun remap(id: Int?, provider: String?): Int? {
            val moved = id?.let(oldToNew::get) ?: return id
            return if (widgetBound(moved, provider)) moved else id
        }
        return model.copy(
            items = model.items.map { item ->
                if (item.itemType != ItemType.WIDGET) {
                    item
                } else {
                    // A stack's widgets each follow the map.
                    WidgetStacks.mapMembers(item) { it.copy(appWidgetId = remap(it.appWidgetId, it.widgetProvider)) }
                        ?: item
                }
            },
            // A card's stack, too.
            feedCards = CardStacks.mapCards(model) { it.copy(appWidgetId = remap(it.appWidgetId, it.widgetProvider)) }
        )
    }

    // A widget id just bound is the new widget's alone. Android hands a freed
    // id out again, so a layout still naming it - a dead id an older build's
    // sweep or a cleared host left behind - would show the new widget twice,
    // or in a stack twice over, and freeing that holder would take the new
    // widget's id with it. Every other holder loses it, as a stale id does at
    // an import, and waits for a bind of its own.
    fun withIdClaimed(model: LauncherModel, appWidgetId: Int): LauncherModel {
        val held = model.items.any { appWidgetId in WidgetStacks.widgetIds(it) } ||
            model.feedCards.any { appWidgetId in CardStacks.widgetIds(it) }
        if (!held) return model
        return withStaleCleared(model) { id, _ -> id != appWidgetId }
    }

    fun withStaleCleared(
        model: LauncherModel,
        widgetBound: (appWidgetId: Int, provider: String?) -> Boolean
    ): LauncherModel = model.copy(
        items = model.items.map { item ->
            if (item.itemType != ItemType.WIDGET) return@map item
            WidgetStacks.mapMembers(item) { member ->
                val id = member.appWidgetId
                if (id != null && !widgetBound(id, member.widgetProvider)) member.copy(appWidgetId = null) else member
            } ?: item
        },
        feedCards = CardStacks.mapCards(model) { member ->
            val id = member.appWidgetId
            if (id != null && !widgetBound(id, member.widgetProvider)) member.copy(appWidgetId = null) else member
        }
    )
}
