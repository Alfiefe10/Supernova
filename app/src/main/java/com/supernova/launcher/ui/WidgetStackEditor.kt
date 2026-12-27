package com.supernova.launcher.ui

import android.annotation.SuppressLint
import android.graphics.drawable.Drawable
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.supernova.launcher.R
import com.supernova.launcher.databinding.DialogWidgetStackEditorBinding
import com.supernova.launcher.databinding.ItemWidgetStackMemberBinding

// Edit stack: the stack's widgets in a list, top to bottom in the order a
// swipe goes through them. A widget's handle drags it to a new place, its
// remove button takes it off (never the last one), and Add widget brings
// another. Nothing changes until Done, which saves it all at once; Add
// widget saves first, then opens the picker. Each is handed the widgets'
// ids in their new order, those taken off left out.
class WidgetStackEditor(
    private val activity: AppCompatActivity,
    private val rows: List<Row>,
    private val onDone: (order: List<String>) -> Unit,
    private val onAdd: (order: List<String>) -> Unit
) {

    class Row(val id: String, val label: String, val icon: Drawable?, val inView: Boolean)

    fun show() {
        val binding = DialogWidgetStackEditorBinding.inflate(LayoutInflater.from(activity))
        val adapter = WidgetStackEditorAdapter(rows.toMutableList())
        val helper = ItemTouchHelper(WidgetStackEditorDrag(adapter))
        adapter.startDrag = helper::startDrag
        binding.stackEditorList.layoutManager = LinearLayoutManager(activity)
        binding.stackEditorList.adapter = adapter
        helper.attachToRecyclerView(binding.stackEditorList)
        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.widget_stack_edit)
            .setView(binding.root)
            .setPositiveButton(R.string.widget_stack_editor_done) { _, _ -> onDone(adapter.order()) }
            .setNegativeButton(android.R.string.cancel, null)
            .showTracked()
        binding.stackEditorAdd.setOnClickListener {
            dialog.dismiss()
            onAdd(adapter.order())
        }
    }
}

internal class WidgetStackEditorAdapter(
    private val rows: MutableList<WidgetStackEditor.Row>
) : RecyclerView.Adapter<WidgetStackEditorAdapter.Holder>() {

    var startDrag: (RecyclerView.ViewHolder) -> Unit = {}

    class Holder(val binding: ItemWidgetStackMemberBinding) : RecyclerView.ViewHolder(binding.root) {
        // The screen reader's Move up and Move down, replaced on each bind.
        val actions = mutableListOf<Int>()
    }

    fun order(): List<String> = rows.map { it.id }

    fun move(from: Int, to: Int) {
        if (from !in rows.indices || to !in rows.indices || from == to) return
        rows.add(to, rows.removeAt(from))
        notifyItemMoved(from, to)
        // The ends' Move up and Move down change with the rows at them.
        notifyItemRangeChanged(minOf(from, to), kotlin.math.abs(from - to) + 1, PAYLOAD_ACTIONS)
    }

    override fun getItemCount(): Int = rows.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(ItemWidgetStackMemberBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    @SuppressLint("ClickableViewAccessibility")
    override fun onBindViewHolder(holder: Holder, position: Int) {
        val row = rows[position]
        val b = holder.binding
        b.stackMemberName.text = row.label
        b.stackMemberInView.visibility = if (row.inView) View.VISIBLE else View.GONE
        b.stackMemberIcon.setImageDrawable(row.icon)
        // The last widget left stays: a stack of none is no widget at all.
        b.stackMemberRemove.isEnabled = rows.size > 1
        b.stackMemberRemove.alpha = if (rows.size > 1) 1f else DISABLED_ALPHA
        b.stackMemberRemove.contentDescription =
            b.root.context.getString(R.string.widget_stack_editor_remove, row.label)
        b.stackMemberRemove.setOnClickListener { button ->
            // Its borderless ripple draws on the list: ended now, or it stays
            // there, stuck, once the row has gone.
            button.jumpDrawablesToCurrentState()
            remove(holder.bindingAdapterPosition)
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
// row in the hand stands clear of the others.
internal class WidgetStackEditorDrag(
    private val adapter: WidgetStackEditorAdapter
) : ItemTouchHelper.Callback() {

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
        val view = viewHolder.itemView
        view.elevation = view.context.dp(LIFT_DP).toFloat()
        view.setBackgroundColor(liftedColor(view))
        view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
    }

    override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
        super.clearView(recyclerView, viewHolder)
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
