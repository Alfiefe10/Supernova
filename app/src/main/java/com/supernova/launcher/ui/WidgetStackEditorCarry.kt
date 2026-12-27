package com.supernova.launcher.ui

import android.app.Dialog
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import android.view.Window

// A widget of Edit stack dragged past the dialog's edge goes to the home
// screen under the finger. The rest of that gesture only ever reaches the
// dialog's window - no other window can take it over - so the dialog stays
// open, out of sight, and passes every event on to `sink` (the home screen's
// drag) until the finger lifts; then it closes. Events that come before the
// home screen is ready (the widget is still being taken out of the stack)
// wait, the newest move kept.
class WidgetStackEditorCarry(private val dialog: Dialog) {

    // The dialog's window, out of sight from here on.
    val root: android.view.View? get() = dialog.window?.decorView

    // The home screen's drag, once it has begun.
    private var sink: ((MotionEvent) -> Unit)? = null
    private var held: MotionEvent? = null
    private var over = false

    // The home screen is ready: `start` begins its drag from the newest
    // event (false: it couldn't), and `sink` takes every one after. Nothing,
    // if the finger lifted in the meantime. False while no event has come
    // yet: try again.
    fun handOff(start: (MotionEvent) -> Boolean, sink: (MotionEvent) -> Unit): Boolean {
        val from = held.takeUnless { over }
        if (from != null) {
            held = null
            val started = start(from)
            from.recycle()
            if (started) this.sink = sink else finish()
        }
        return over || from != null
    }

    // Nothing to carry after all (no room for the widget on the page).
    fun drop() = finish()

    internal fun deliver(ev: MotionEvent) {
        if (over) return
        val to = sink
        val last = ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL
        when {
            to != null -> to(ev)
            // Lifted before the home screen was ready: the widget stays
            // where it was put out.
            last -> Unit
            else -> {
                held?.recycle()
                held = MotionEvent.obtain(ev)
            }
        }
        if (last) finish()
    }

    // The dialog went (a Home press, a rotation) with the finger still down:
    // the drag is called off.
    internal fun cancelled() {
        if (over) return
        val cancel = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
        sink?.invoke(cancel)
        cancel.recycle()
        over = true
    }

    private fun finish() {
        over = true
        held?.recycle()
        held = null
        if (dialog.isShowing) dialog.dismiss()
    }

    companion object {
        // Watches the dialog's touches: once a row in the hand (`dragging`)
        // goes past the dialog's edge by OUT_DP, the list's drag is called
        // off, the dialog goes out of sight, and `onOut` says where the rest
        // goes - or null to let the dialog have it after all.
        fun watch(
            dialog: Dialog,
            dragging: () -> Boolean,
            onClosed: () -> Unit,
            onOut: (MotionEvent) -> WidgetStackEditorCarry?
        ) {
            val window = dialog.window ?: return
            val original = window.callback
            var carry: WidgetStackEditorCarry? = null
            window.callback = object : Window.Callback by original {
                override fun dispatchTouchEvent(event: MotionEvent): Boolean {
                    val carrying = carry
                    val leaving = carrying == null && event.actionMasked == MotionEvent.ACTION_MOVE &&
                        dragging() && outside(window, event)
                    when {
                        carrying != null -> carrying.deliver(event)
                        leaving -> {
                            val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
                            original.dispatchTouchEvent(cancel)
                            cancel.recycle()
                            hide(window)
                            carry = onOut(event)?.also { it.deliver(event) }
                            if (carry == null) dialog.dismiss()
                        }
                        else -> return original.dispatchTouchEvent(event)
                    }
                    return true
                }
            }
            dialog.setOnDismissListener {
                carry?.cancelled()
                onClosed()
            }
        }

        // Past the card's edge: the content's bounds on the screen, grown
        // by OUT_DP so a row dragged to the list's end doesn't leave.
        private fun outside(window: Window, event: MotionEvent): Boolean {
            val content = window.decorView.findViewById<View>(android.R.id.content) ?: return false
            val at = IntArray(2).also(content::getLocationOnScreen)
            val slack = (OUT_DP * content.resources.displayMetrics.density).toInt()
            val card = Rect(at[0], at[1], at[0] + content.width, at[1] + content.height)
            card.inset(-slack, -slack)
            return !card.contains(event.rawX.toInt(), event.rawY.toInt())
        }

        // Out of sight, the home screen undimmed, with the window still up.
        private fun hide(window: Window) {
            window.decorView.alpha = 0f
            window.setDimAmount(0f)
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        }

        private const val OUT_DP = 24
    }
}
