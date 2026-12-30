package com.supernova.launcher.ui

import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.supernova.launcher.R
import com.supernova.launcher.data.ItemType
import com.supernova.launcher.data.LauncherItem
import com.supernova.launcher.data.LauncherModel
import com.supernova.launcher.data.StackOptions
import com.supernova.launcher.data.StackedWidget
import com.supernova.launcher.data.WidgetStacks
import com.supernova.launcher.notification.SupernovaNotificationListener
import kotlinx.coroutines.launch

// Opens Edit stack (WidgetStackEditor) for a home-screen stack and carries
// out what it asks: the rows it shows (a picture of each widget, what each
// needs), and its saves. The stack may change under the open dialog - a
// widget going with its app - so a row is the widget it showed, not an id:
// it leaves the list when its widget goes, and Done names the stack's
// widgets as they are by then.
internal class WidgetStackEditing(
    private val activity: AppCompatActivity,
    private val viewModel: LauncherViewModel,
    private val widgets: WidgetController,
    // Saves the stack's order and options (with an Undo for widgets taken
    // off), then runs the last argument with the layout as saved: the view
    // model's state may not have it yet.
    private val save: (order: List<String>, options: StackOptions, then: (LauncherModel) -> Unit) -> Unit,
    // A widget dragged out, now a widget of its own (its new item id), to
    // go on under the finger.
    private val dragOut: (newId: String, carry: WidgetStackEditorCarry) -> Unit,
    // The dialog's dim, which the activity draws, off as the dialog goes
    // out of sight.
    private val undim: (android.view.View) -> Unit = {}
) {

    private var itemId = ""
    private var members: List<StackedWidget> = emptyList()

    fun show(itemId: String) {
        val item = current(itemId)?.takeIf(WidgetStacks::isStack) ?: return
        this.itemId = itemId
        members = WidgetStacks.members(item)
        val shown = widgets.shownStackIndex(item)
        val icons = WidgetPickerIcons.of(viewModel.appCatalog())
        val prefs = viewModel.state.value.prefs
        val rows = members.mapIndexed { i, member -> row(item, member, i == shown, icons) }
        val editor = WidgetStackEditor(
            activity, rows, WidgetStacks.options(item),
            WidgetStackEditor.Callbacks(
                onDone = { edit -> save(orderNow(edit.order), edit.options) {} },
                onAdd = { edit ->
                    save(orderNow(edit.order), edit.options) { widgets.showPickerForStack(itemId) }
                },
                onRowAction = ::onRowAction,
                // A card's widget has no home-screen spot to go to.
                onDragOut = if (onCard(itemId)) null else { edit, rowId, _, carry -> takeOut(edit, rowId, carry) },
                loadPreview = ::loadPreview,
                options = WidgetStackEditor.OptionCallbacks(
                    choose = { anchor, labels, selected, onPick ->
                        WidgetStackRows.choose(anchor, viewModel.state.value.prefs, labels, selected, onPick)
                    },
                    defaults = WidgetStackEditor.OptionDefaults(
                        prefs.widgetStackSwipe, prefs.widgetStackLoop, prefs.widgetStackDots
                    ),
                    canSmartRotate = { SupernovaNotificationListener.isEnabled(activity) },
                    askSmartRotate = {
                        PermissionPrompts.explainNotificationAccess(activity, R.string.notification_access_stack)
                    }
                )
            )
        )
        // A widget going with its app while the dialog is open leaves its
        // row; the whole stack going closes the dialog.
        val watch = activity.lifecycleScope.launch {
            viewModel.state.collect { state ->
                val now = of(state.model, itemId)
                if (now == null) {
                    editor.dismiss()
                } else {
                    val there = WidgetStacks.members(now).mapTo(HashSet(), ::identity)
                    editor.keepOnly(members.filter { identity(it) in there }.mapTo(HashSet()) { it.id })
                }
            }
        }
        editor.onClosed = { watch.cancel() }
        editor.show()
    }

    // The stack as it is now: a home-screen widget, or a widget card seen
    // as one (CardStacks).
    private fun current(id: String): LauncherItem? = of(viewModel.state.value.model, id)

    private fun of(model: LauncherModel, id: String): LauncherItem? =
        model.items.firstOrNull { it.id == id && it.itemType == ItemType.WIDGET }
            ?: model.feedCards.firstOrNull { it.id == id && com.supernova.launcher.feed.CardItems.isWidget(it) }
                ?.let(com.supernova.launcher.data.CardStacks::asItem)

    private fun onCard(id: String): Boolean = viewModel.state.value.model.items.none { it.id == id }

    // The dialog's rows (the stack's widgets as it opened) as the stack's
    // widgets are now.
    private fun orderNow(rowIds: List<String>): List<String> {
        val item = current(itemId) ?: return emptyList()
        val byIdentity = WidgetStacks.members(item).associateBy(::identity)
        val opened = members.associateBy { it.id }
        return rowIds.mapNotNull { id -> opened[id]?.let(::identity)?.let(byIdentity::get)?.id }
    }

    private fun row(
        item: LauncherItem,
        member: StackedWidget,
        inView: Boolean,
        icons: WidgetPickerIcons
    ): WidgetStackEditor.Row {
        val packageName = member.widgetProvider?.let(android.content.ComponentName::unflattenFromString)?.packageName
        val icon = packageName?.let {
            icons.app(it, member.userSerial)
                ?: runCatching { activity.packageManager.getApplicationIcon(it) }.getOrNull()
        }
        val id = member.appWidgetId
        val label = id?.let(widgets::label) ?: member.label
        if (id == null) {
            val installed = widgets.installedInfo(member.widgetProvider, member.userSerial) != null
            return WidgetStackEditor.Row(
                member.id, label, icon, inView, activity.getString(R.string.widget_stack_editor_needs_setup),
                WidgetStackEditor.RowAction.SET_UP.takeIf { installed }
            )
        }
        val action = WidgetStackEditor.RowAction.SETTINGS.takeIf { widgets.isReconfigurable(id) }
        return WidgetStackEditor.Row(member.id, label, icon, inView, sizeNote(item, id), action)
    }

    // "Needs at least 3 × 2 cells", for a widget the stack is too small for.
    // A card has no cells: its height is the card's.
    private fun sizeNote(item: LauncherItem, widgetId: Int): String? {
        val info = widgets.providerInfo(widgetId)?.takeUnless { onCard(item.id) } ?: return null
        val frame = widgets.hostViewOf(widgetId)?.parent as? View
        val (cellW, cellH) = widgets.cellSize()
        val have = WidgetStackRows.Size(
            frame?.width?.takeIf { it > 0 } ?: (cellW * item.spanX),
            frame?.height?.takeIf { it > 0 } ?: (cellH * item.spanY)
        )
        val cell = WidgetStackRows.Size(cellW, cellH)
        val cells = WidgetStackRows.cellsNeeded(WidgetStackRows.smallest(info), have, cell)
        return cells?.let { activity.getString(R.string.widget_stack_editor_too_small, it.width, it.height) }
    }

    private fun onRowAction(edit: WidgetStackEditor.Edit, rowId: String, action: WidgetStackEditor.RowAction) {
        val member = members.firstOrNull { it.id == rowId } ?: return
        when (action) {
            WidgetStackEditor.RowAction.SETTINGS -> widgets.openWidgetSettings(member.appWidgetId)
            // Saved first; the widget is found again by what it is, as the
            // save may have given it another place and id.
            WidgetStackEditor.RowAction.SET_UP -> save(orderNow(edit.order), edit.options) { saved ->
                val item = of(saved, itemId) ?: return@save
                WidgetStacks.members(item).firstOrNull { identity(it) == identity(member) }
                    ?.let { widgets.setUpStackWidget(itemId, it) }
            }
        }
    }

    // Saved, then the widget out of the stack as one of its own, near it,
    // to go on under the finger.
    private fun takeOut(edit: WidgetStackEditor.Edit, rowId: String, carry: WidgetStackEditorCarry) {
        carry.root?.let(undim)
        val member = members.firstOrNull { it.id == rowId }
        if (member == null) {
            carry.drop()
            return
        }
        save(orderNow(edit.order), edit.options) { saved ->
            val item = of(saved, itemId)
            val index = item?.let(WidgetStacks::members)?.indexOfFirst { identity(it) == identity(member) } ?: -1
            if (item == null || index < 0 || !WidgetStacks.isStack(item)) {
                carry.drop()
                return@save
            }
            viewModel.splitStackWidget(itemId, index) { newId ->
                if (newId == null) {
                    android.widget.Toast
                        .makeText(activity, R.string.no_room_on_page, android.widget.Toast.LENGTH_SHORT).show()
                    carry.drop()
                } else {
                    dragOut(newId, carry)
                }
            }
        }
    }

    // The widget as it looks now, its provider's preview, or nothing (the
    // row keeps its app's icon).
    private fun loadPreview(rowId: String, done: (android.graphics.drawable.Drawable?) -> Unit) {
        val member = members.firstOrNull { it.id == rowId }
        val live = member?.let { WidgetStackRows.snapshot(widgets.hostViewOf(it.appWidgetId), activity) }
        val info = member?.takeIf { live == null }?.let {
            widgets.providerInfo(it.appWidgetId) ?: widgets.installedInfo(it.widgetProvider, it.userSerial)
        }
        if (info != null) WidgetStackRows.loadPreview(activity, info, done) else done(live)
    }

    private companion object {
        // What a widget is, whatever its id in the stack: its bound id, or
        // for one waiting for a bind, its provider and name.
        fun identity(member: StackedWidget): String =
            member.appWidgetId?.toString() ?: "${member.widgetProvider}|${member.label}"
    }
}
