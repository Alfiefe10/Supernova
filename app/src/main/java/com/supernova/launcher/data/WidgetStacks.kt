package com.supernova.launcher.data

import java.util.UUID

// Widget stacks: several widgets sharing one widget item's cells, shown one at
// a time. The stack is still one WIDGET item, so placing, dragging, resizing
// and reordering it work as they do for any widget; its first widget is the
// item's own (appWidgetId, widgetProvider, label, userSerial), the rest are
// LauncherItem.stackedWidgets. Every change to a stack goes through here, pure
// for tests.
object WidgetStacks {

    fun isStack(item: LauncherItem): Boolean =
        item.itemType == ItemType.WIDGET && item.stackedWidgets.isNotEmpty()

    fun size(item: LauncherItem): Int = 1 + item.stackedWidgets.size

    // The stack's widgets in order, its first being the item's own, named by
    // the item's id. A plain widget is a stack of one.
    fun members(item: LauncherItem): List<StackedWidget> =
        listOf(
            StackedWidget(
                id = item.id,
                appWidgetId = item.appWidgetId,
                widgetProvider = item.widgetProvider,
                label = item.label,
                userSerial = item.userSerial
            )
        ) + item.stackedWidgets

    // The stack's own options, or none set.
    fun options(item: LauncherItem): StackOptions = item.stackOptions ?: StackOptions.DEFAULT

    fun shownIndex(item: LauncherItem): Int = item.stackShown.coerceIn(0, size(item) - 1)

    fun shown(item: LauncherItem): StackedWidget = members(item)[shownIndex(item)]

    // Every host id the item holds: the orphan sweep keeps these, and a final
    // removal deletes them.
    fun widgetIds(item: LauncherItem): List<Int> =
        if (item.itemType == ItemType.WIDGET) members(item).mapNotNull { it.appWidgetId } else emptyList()

    // The item holding these widgets, in this order, showing `shown`. The
    // first becomes the item's own widget; one that was the item's own and
    // now comes later is given an id of its own, as the item's id names the
    // first. Empty members leave the item as it is.
    fun withMembers(
        item: LauncherItem,
        members: List<StackedWidget>,
        shown: Int,
        newId: () -> String = ::randomId
    ): LauncherItem {
        val first = members.firstOrNull() ?: return item
        val rest = members.drop(1).map { if (it.id == item.id) it.copy(id = newId()) else it }
        return item.copy(
            appWidgetId = first.appWidgetId,
            widgetProvider = first.widgetProvider,
            label = first.label,
            userSerial = first.userSerial,
            stackedWidgets = rest,
            stackShown = shown.coerceIn(0, members.size - 1)
        )
    }

    // Each widget of a stack through `transform`; null drops that widget.
    // Null when none is left, and the item should go.
    fun mapMembers(item: LauncherItem, transform: (StackedWidget) -> StackedWidget?): LauncherItem? {
        val all = members(item)
        val kept = all.mapNotNull(transform)
        // The widget in view stays in view, if it stayed; if not, the one
        // after it comes, or the one before when it was the last, as for a
        // widget taken off by hand.
        val keptIds = kept.mapTo(HashSet()) { it.id }
        val shown = shownIndex(item)
        val next = all.drop(shown).firstOrNull { it.id in keptIds } ?: all.take(shown).lastOrNull { it.id in keptIds }
        return when {
            kept.isEmpty() -> null
            kept == all -> item
            else -> withMembers(item, kept, kept.indexOfFirst { it.id == next?.id }.coerceAtLeast(0))
        }
    }

    private fun randomId(): String = UUID.randomUUID().toString()
}

// The changes a stack goes through, each a whole layout in and out: a widget
// dropped or added on it, one taken off, put back, moved, or taken out on its
// own. Pure for tests; LauncherRepository saves what they return.
object WidgetStackEdits {

    // The widget `movingId` (a stack, or a plain widget) dropped on the widget
    // `targetId`: its widgets join the target's after them, the target keeps
    // its cells, size and padding, and shows the first that came. Null when
    // the two can't stack.
    fun stackedOnto(model: LauncherModel, movingId: String, targetId: String): LauncherModel? {
        val target = model.items.firstOrNull { it.id == targetId }?.takeIf(stackable)
        val moving = model.items.firstOrNull { it.id == movingId }?.takeIf(stackable)
        if (target == null || moving == null || movingId == targetId) return null
        val combined = WidgetStacks.members(target) + WidgetStacks.members(moving)
        val stacked = WidgetStacks.withMembers(
            target, combined, WidgetStacks.size(target) + WidgetStacks.shownIndex(moving)
        )
        return model.copy(
            items = model.items.mapNotNull {
                when (it.id) {
                    movingId -> null
                    targetId -> stacked
                    else -> it
                }
            }
        )
    }

    // A new widget added to the stack (or plain widget) `targetId`, shown.
    fun withAdded(model: LauncherModel, targetId: String, widget: StackedWidget): LauncherModel =
        withItem(model, targetId) { target ->
            val combined = WidgetStacks.members(target) + widget
            WidgetStacks.withMembers(target, combined, combined.size - 1)
        }

    fun withShown(model: LauncherModel, itemId: String, index: Int): LauncherModel =
        withItem(model, itemId) { item ->
            val shown = index.coerceIn(0, WidgetStacks.size(item) - 1)
            if (shown == item.stackShown) item else item.copy(stackShown = shown)
        }

    // The stack without its widget at `index`, and that widget. The one after
    // it comes into view, or the one before when it was the last. Null when
    // the item is no stack: its only widget is the item, removed as one.
    fun withoutMember(model: LauncherModel, itemId: String, index: Int): Pair<LauncherModel, StackedWidget>? {
        val item = model.items.firstOrNull { it.id == itemId }?.takeIf(WidgetStacks::isStack)
        val all = item?.let(WidgetStacks::members).orEmpty()
        val removed = all.getOrNull(index)
        if (item == null || removed == null) return null
        val kept = all.filterIndexed { i, _ -> i != index }
        val shown = WidgetStacks.shownIndex(item).let { if (it > index) it - 1 else it }
        val next = WidgetStacks.withMembers(item, kept, shown)
        return model.copy(items = model.items.map { if (it.id == itemId) next else it }) to removed
    }

    // Undo of withoutMember: the widget goes back where it was, in view. A
    // stack gone in between leaves the model as it is (the caller frees the
    // widget then).
    fun withMemberRestored(model: LauncherModel, itemId: String, member: StackedWidget, index: Int): LauncherModel? {
        val item = model.items.firstOrNull { it.id == itemId && it.itemType == ItemType.WIDGET } ?: return null
        val all = WidgetStacks.members(item)
        // Already back (a double undo): nothing to do.
        val back = all.any { it.appWidgetId != null && it.appWidgetId == member.appWidgetId }
        val at = index.coerceIn(0, all.size)
        val next = WidgetStacks.withMembers(item, all.toMutableList().apply { add(at, member) }, at)
        return if (back) model else model.copy(items = model.items.map { if (it.id == itemId) next else it })
    }

    // The stack's own options as Edit stack left them; none set is stored
    // as none.
    fun withOptions(model: LauncherModel, itemId: String, options: StackOptions): LauncherModel =
        withItem(model, itemId) { item ->
            item.copy(stackOptions = options.takeIf { it != StackOptions.DEFAULT })
        }

    // Edit stack's Done: the stack's widgets in the order `order` names them
    // by id, those it leaves out taken off; the one in view stays in view (or
    // the first, when it went). One left makes a plain widget. With the widgets
    // taken off. A widget `order` names that the stack no longer has (its app
    // went while Edit stack was open) is passed over. The model as it was
    // when `order` names none of the stack's widgets.
    fun withMembersEdited(
        model: LauncherModel,
        itemId: String,
        order: List<String>
    ): Pair<LauncherModel, List<StackedWidget>> {
        val item = model.items.firstOrNull { it.id == itemId && it.itemType == ItemType.WIDGET }
        val all = item?.let(WidgetStacks::members).orEmpty()
        val byId = all.associateBy { it.id }
        val kept = order.distinct().mapNotNull(byId::get)
        if (item == null || kept.isEmpty()) return model to emptyList()
        val shownId = all[WidgetStacks.shownIndex(item)].id
        val next = WidgetStacks.withMembers(item, kept, kept.indexOfFirst { it.id == shownId }.coerceAtLeast(0))
        val removed = all.filter { it.id !in order }
        return model.copy(items = model.items.map { if (it.id == itemId) next else it }) to removed
    }

    // The widget at `index` taken out of the stack as a widget of its own: the
    // same page, cells and padding to start from (the caller finds it a free
    // spot), under `newItemId`. Null when the item is no stack.
    fun splitOut(
        model: LauncherModel,
        itemId: String,
        index: Int,
        newItemId: String,
        // The page in view, where a widget out of a dock's stack goes.
        pageInView: Int = 0
    ): Pair<LauncherModel, LauncherItem>? {
        val (without, member) = withoutMember(model, itemId, index) ?: return null
        val stack = model.items.first { it.id == itemId }
        val single = stack.copy(
            id = newItemId,
            container = ContainerType.WORKSPACE,
            page = if (stack.container == ContainerType.WORKSPACE) stack.page else pageInView,
            rank = 0,
            appWidgetId = member.appWidgetId,
            widgetProvider = member.widgetProvider,
            label = member.label,
            userSerial = member.userSerial,
            stackedWidgets = emptyList(),
            stackShown = 0,
            // The stack's name and options stay with the stack.
            stackOptions = null
        )
        return without to single
    }

    // A restored stack widget bound again under a new id.
    fun withMemberWidgetId(model: LauncherModel, itemId: String, memberId: String, appWidgetId: Int): LauncherModel =
        withItem(model, itemId) { item ->
            WidgetStacks.mapMembers(item) { if (it.id == memberId) it.copy(appWidgetId = appWidgetId) else it } ?: item
        }

    // Widgets on the home screen stack; the search bar's and the feed's aren't
    // items at all.
    private val stackable: (LauncherItem) -> Boolean =
        { item -> item.itemType == ItemType.WIDGET && item.container == ContainerType.WORKSPACE }

    private inline fun withItem(
        model: LauncherModel,
        itemId: String,
        change: (LauncherItem) -> LauncherItem
    ): LauncherModel {
        var changed = false
        val items = model.items.map {
            if (it.id == itemId && it.itemType == ItemType.WIDGET) {
                change(it).also { next -> changed = next != it }
            } else {
                it
            }
        }
        return if (changed) model.copy(items = items) else model
    }
}
