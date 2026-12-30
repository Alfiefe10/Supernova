package com.supernova.launcher.ui

import android.annotation.SuppressLint
import android.graphics.drawable.Drawable
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.supernova.launcher.R
import com.supernova.launcher.data.StackOptions
import com.supernova.launcher.databinding.DialogWidgetStackEditorBinding
import com.supernova.launcher.databinding.ItemWidgetStackMemberBinding

// Edit stack: the stack's name, its widgets in a list - top to bottom in the
// order a swipe goes through them - and its own settings. A widget's handle
// drags it to a new place, or out of the dialog onto the home screen; its
// remove button takes it off (never the last one); its gear opens its own
// settings, or sets up one waiting for that. Add widget brings another.
// Nothing changes until Done, which saves it all at once; Add widget, a
// setup and a drag out save first. Each is handed the widgets' ids in their
// new order, those taken off left out, and the stack's options.
class WidgetStackEditor(
    private val activity: AppCompatActivity,
    private val rows: List<Row>,
    private val options: StackOptions,
    private val callbacks: Callbacks
) {

    class Row(
        val id: String,
        val label: String,
        val icon: Drawable?,
        val inView: Boolean,
        // What the widget needs: setting up, or a bigger stack. Null for
        // nothing.
        val note: String? = null,
        val action: RowAction? = null
    )

    enum class RowAction { SETTINGS, SET_UP }

    // The stack as Edit stack leaves it.
    class Edit(val order: List<String>, val options: StackOptions)

    class Callbacks(
        val onDone: (Edit) -> Unit,
        val onAdd: (Edit) -> Unit,
        // A row's gear. SET_UP has saved and closed the dialog first.
        val onRowAction: (Edit, rowId: String, RowAction) -> Unit,
        // A row dragged out of the dialog, the finger still down: the
        // dialog has gone out of sight, and from here on hands the rest of
        // the gesture to `carry` (WidgetStackEditorCarry).
        // Null where a widget can't be dragged out (a feed card's stack).
        val onDragOut: ((Edit, rowId: String, event: MotionEvent, carry: WidgetStackEditorCarry) -> Unit)?,
        // A picture of the widget for its row, when one comes.
        val loadPreview: (rowId: String, (Drawable?) -> Unit) -> Unit,
        val options: OptionCallbacks
    )

    class OptionCallbacks(
        // A setting's choices, against its value pill.
        val choose: (anchor: View, labels: List<CharSequence>, selected: Int, onPick: (Int) -> Unit) -> Unit,
        // Each setting's value as the settings have it.
        val defaults: OptionDefaults,
        // Smart rotate needs notification access: false while it has none,
        // and the ask for it.
        val canSmartRotate: () -> Boolean,
        val askSmartRotate: () -> Unit
    )

    class OptionDefaults(val swipe: WidgetStackSwipe, val loop: Boolean, val dots: Boolean)

    // The dialog went, by any way out.
    var onClosed: () -> Unit = {}

    private var dialog: AlertDialog? = null
    private var adapter: WidgetStackEditorAdapter? = null
    private var binding: DialogWidgetStackEditorBinding? = null
    private var optionsView: WidgetStackEditorOptions? = null

    fun show() {
        val binding = DialogWidgetStackEditorBinding.inflate(LayoutInflater.from(activity))
        this.binding = binding
        val adapter = WidgetStackEditorAdapter(rows.toMutableList(), callbacks.loadPreview) { rowId, action ->
            onRowAction(rowId, action)
        }
        this.adapter = adapter
        val drag = WidgetStackEditorDrag(adapter)
        val helper = ItemTouchHelper(drag)
        adapter.startDrag = helper::startDrag
        binding.stackEditorList.layoutManager = LinearLayoutManager(activity)
        binding.stackEditorList.adapter = adapter
        helper.attachToRecyclerView(binding.stackEditorList)
        binding.stackEditorName.setText(options.name)
        optionsView = WidgetStackEditorOptions(binding, options, callbacks)
        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.widget_stack_edit)
            .setView(binding.root)
            .setPositiveButton(R.string.widget_stack_editor_done) { _, _ -> callbacks.onDone(edit()) }
            .setNegativeButton(android.R.string.cancel, null)
            .showTracked()
        this.dialog = dialog
        binding.stackEditorAdd.setOnClickListener {
            val edit = edit()
            dialog.dismiss()
            callbacks.onAdd(edit)
        }
        // A row's drag that leaves the dialog takes the widget to the home
        // screen.
        val dragOut = callbacks.onDragOut
        binding.stackEditorDragHint.visibility = if (dragOut != null) View.VISIBLE else View.GONE
        WidgetStackEditorCarry.watch(dialog, { dragOut != null && drag.draggedId != null }, { onClosed() }) { event ->
            val rowId = drag.draggedId ?: return@watch null
            val carry = WidgetStackEditorCarry(dialog)
            dragOut?.invoke(edit(), rowId, event, carry)
            carry
        }
    }

    // The stack's widgets as they are now: one went with its app.
    fun keepOnly(ids: Set<String>) {
        adapter?.keepOnly(ids)
    }

    fun dismiss() {
        dialog?.dismiss()
    }

    private fun onRowAction(rowId: String, action: RowAction) {
        val edit = edit()
        if (action == RowAction.SET_UP) dialog?.dismiss()
        callbacks.onRowAction(edit, rowId, action)
    }

    private fun edit(): Edit {
        val name = binding?.stackEditorName?.text?.toString().orEmpty().trim()
        val own = optionsView?.options ?: options
        return Edit(adapter?.order().orEmpty(), own.copy(name = name))
    }
}

internal class WidgetStackEditorAdapter(
    private val rows: MutableList<WidgetStackEditor.Row>,
    loadPreview: (String, (Drawable?) -> Unit) -> Unit,
    private val onAction: (String, WidgetStackEditor.RowAction) -> Unit
) : RecyclerView.Adapter<WidgetStackEditorAdapter.Holder>() {

    var startDrag: (RecyclerView.ViewHolder) -> Unit = {}

    // Pictures that came, by row: a row bound again keeps its own.
    private val previews = WidgetStackEditorPreviews(loadPreview)

    class Holder(val binding: ItemWidgetStackMemberBinding) : RecyclerView.ViewHolder(binding.root) {
        // The screen reader's Move up and Move down, replaced on each bind.
        val actions = mutableListOf<Int>()
    }

    fun order(): List<String> = rows.map { it.id }

    fun idAt(position: Int): String? = rows.getOrNull(position)?.id

    fun move(from: Int, to: Int) {
        if (from !in rows.indices || to !in rows.indices || from == to) return
        rows.add(to, rows.removeAt(from))
        notifyItemMoved(from, to)
        // The ends' Move up and Move down change with the rows at them.
        notifyItemRangeChanged(minOf(from, to), kotlin.math.abs(from - to) + 1, PAYLOAD_ACTIONS)
    }

    @SuppressLint("NotifyDataSetChanged")
    fun keepOnly(ids: Set<String>) {
        if (rows.all { it.id in ids }) return
        rows.removeAll { it.id !in ids }
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = rows.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(ItemWidgetStackMemberBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    @SuppressLint("ClickableViewAccessibility")
    override fun onBindViewHolder(holder: Holder, position: Int) {
        val row = rows[position]
        val b = holder.binding
        val context = b.root.context
        b.stackMemberName.text = row.label
        b.stackMemberInView.visibility = if (row.inView) View.VISIBLE else View.GONE
        b.stackMemberNote.text = row.note
        b.stackMemberNote.visibility = if (row.note != null) View.VISIBLE else View.GONE
        previews.bind(b.stackMemberIcon, row)
        // The last widget left stays: a stack of none is no widget at all.
        b.stackMemberRemove.isEnabled = rows.size > 1
        b.stackMemberRemove.alpha = if (rows.size > 1) 1f else DISABLED_ALPHA
        b.stackMemberRemove.contentDescription = context.getString(R.string.widget_stack_editor_remove, row.label)
        b.stackMemberRemove.setOnClickListener { button ->
            // Its borderless ripple draws on the list: ended now, or it stays
            // there, stuck, once the row has gone.
            button.jumpDrawablesToCurrentState()
            remove(holder.bindingAdapterPosition)
        }
        val action = row.action
        b.stackMemberSettings.visibility = if (action != null) View.VISIBLE else View.GONE
        b.stackMemberSettings.contentDescription = when (action) {
            WidgetStackEditor.RowAction.SETTINGS -> context.getString(R.string.widget_stack_editor_settings, row.label)
            WidgetStackEditor.RowAction.SET_UP -> context.getString(R.string.widget_stack_editor_setup, row.label)
            null -> null
        }
        b.stackMemberSettings.setOnClickListener { button ->
            button.jumpDrawablesToCurrentState()
            if (action != null) onAction(row.id, action)
        }
        b.stackMemberHandle.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) startDrag(holder)
            false
        }
        bindActions(holder)
    }

    override fun onBindViewHolder(holder: Holder, position: Int, payloads: MutableList<Any>) {
        if (payloads.isNotEmpty() && payloads.all { it == PAYLOAD_ACTIONS }) bindActions(holder)
        else onBindViewHolder(holder, position)
    }

    private fun remove(position: Int) {
        if (position !in rows.indices || rows.size < 2) return
        rows.removeAt(position)
        notifyItemRemoved(position)
        // Each row's remove button, and the ends' actions, may change.
        notifyItemRangeChanged(0, rows.size)
    }

    private fun bindActions(holder: Holder) {
        val view = holder.binding.root
        holder.actions.forEach { ViewCompat.removeAccessibilityAction(view, it) }
        holder.actions.clear()
        val position = holder.bindingAdapterPosition.takeIf { it != RecyclerView.NO_POSITION } ?: return
        val context = view.context
        if (position > 0) {
            holder.actions += ViewCompat.addAccessibilityAction(view, context.getString(R.string.move_up)) { _, _ ->
                move(holder.bindingAdapterPosition, holder.bindingAdapterPosition - 1)
                true
            }
        }
        if (position < rows.size - 1) {
            holder.actions += ViewCompat.addAccessibilityAction(view, context.getString(R.string.move_down)) { _, _ ->
                move(holder.bindingAdapterPosition, holder.bindingAdapterPosition + 1)
                true
            }
        }
    }

    private companion object {
        const val PAYLOAD_ACTIONS = "actions"
        const val DISABLED_ALPHA = 0.38f
    }
}

// Rows move up and down by their handles, or by a hold anywhere on them; the
// row in the hand stands clear of the others. Which row is in the hand is
// kept for a drag out of the dialog (WidgetStackEditorCarry).
internal class WidgetStackEditorDrag(
    private val adapter: WidgetStackEditorAdapter
) : ItemTouchHelper.Callback() {

    // The row in the hand, while one is.
    var draggedId: String? = null
        private set

    override fun getMovementFlags(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder): Int =
        makeMovementFlags(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0)

    override fun onMove(
        recyclerView: RecyclerView,
        viewHolder: RecyclerView.ViewHolder,
        target: RecyclerView.ViewHolder
    ): Boolean {
        adapter.move(viewHolder.bindingAdapterPosition, target.bindingAdapterPosition)
        return true
    }

    override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) = Unit

    override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
        super.onSelectedChanged(viewHolder, actionState)
        if (actionState != ItemTouchHelper.ACTION_STATE_DRAG || viewHolder == null) return
        draggedId = adapter.idAt(viewHolder.bindingAdapterPosition)
        val view = viewHolder.itemView
        view.elevation = view.context.dp(LIFT_DP).toFloat()
        view.setBackgroundColor(liftedColor(view))
        view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
    }

    override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
        super.clearView(recyclerView, viewHolder)
        draggedId = null
        viewHolder.itemView.elevation = 0f
        viewHolder.itemView.background = null
    }

    // The dialog's own surface, so the lifted row hides the rows it passes.
    // The default where a theme has none (one without throws).
    private fun liftedColor(view: View): Int =
        com.google.android.material.color.MaterialColors.getColor(
            view, com.google.android.material.R.attr.colorSurface, android.graphics.Color.DKGRAY
        )

    private companion object {
        const val LIFT_DP = 6
    }
}

// Each row's picture: the app's icon until the widget's own comes. Pictures
// that came are kept by row, so a row bound again keeps its own.
internal class WidgetStackEditorPreviews(private val load: (String, (Drawable?) -> Unit) -> Unit) {

    private val pictures = HashMap<String, Drawable?>()

    fun bind(view: android.widget.ImageView, row: WidgetStackEditor.Row) {
        view.tag = row.id
        if (pictures.containsKey(row.id)) {
            view.setImageDrawable(pictures[row.id] ?: row.icon)
            return
        }
        view.setImageDrawable(row.icon)
        pictures[row.id] = null
        load(row.id) { picture ->
            pictures[row.id] = picture
            if (picture != null && view.tag == row.id) view.setImageDrawable(picture)
        }
    }
}
