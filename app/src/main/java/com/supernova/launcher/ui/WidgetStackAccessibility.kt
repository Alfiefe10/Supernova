package com.supernova.launcher.ui

import android.os.Bundle
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import androidx.core.view.ViewCompat
import com.supernova.launcher.R

// A widget stack to a screen reader: named (its own name, or "Widget stack"),
// with which widget is up as its state - "Widget 2 of 4, Weather" - which a
// reader says again each time another comes into view. It scrolls: the
// standard scroll forward and back, which readers offer as their scroll
// gestures, and the named Next widget and Previous widget actions, all
// following the stack's loop.
internal class WidgetStackAccessibility(private val stack: WidgetStackView) : View.AccessibilityDelegate() {

    fun announce() {
        val n = stack.count
        val context = stack.context
        stack.contentDescription = if (n > 1) {
            stack.stackName.ifBlank { context.getString(R.string.widget_stack_name) }
        } else {
            null
        }
        val state = if (n > 1) {
            context.getString(R.string.widget_stack_state, stack.shown + 1, n, stack.widgetName(stack.shown))
        } else {
            null
        }
        ViewCompat.setStateDescription(stack, state)
    }

    override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(host, info)
        addActions(info)
    }

    override fun performAccessibilityAction(host: View, action: Int, args: Bundle?): Boolean =
        perform(action) || super.performAccessibilityAction(host, action, args)

    // Also called by a home screen widget's own delegate (ItemMoveActions),
    // which takes this one's place on the view.
    fun addActions(info: AccessibilityNodeInfo) {
        val n = stack.count
        if (n < 2) return
        info.isScrollable = true
        val forward = stackNeighbour(stack.shown, n, stack.loop, 1) >= 0
        val back = stackNeighbour(stack.shown, n, stack.loop, -1) >= 0
        val context = stack.context
        if (forward) {
            info.addAction(AccessibilityAction.ACTION_SCROLL_FORWARD)
            val label = context.getString(R.string.widget_stack_next)
            info.addAction(AccessibilityAction(R.id.action_widget_stack_next, label))
        }
        if (back) {
            info.addAction(AccessibilityAction.ACTION_SCROLL_BACKWARD)
            val label = context.getString(R.string.widget_stack_previous)
            info.addAction(AccessibilityAction(R.id.action_widget_stack_previous, label))
        }
    }

    // False for an action that isn't the stack's.
    fun perform(action: Int): Boolean {
        val step = when (action) {
            R.id.action_widget_stack_next, AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> 1
            R.id.action_widget_stack_previous, AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> -1
            else -> 0
        }
        return step != 0 && stack.count >= 2 && stack.step(step)
    }
}
