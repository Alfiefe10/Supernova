package com.supernova.launcher.ui

import android.appwidget.AppWidgetHostView
import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.abs

// The feed's card list. A press on a widget's own scrolling content (a
// bookmarks or notes list) is the widget's: the list scrolls under the
// finger and the feed holds still, even once the list reaches its end, as
// in the reference launcher (#354). The list took every vertical drag at
// the touch slop before, so a widget's list never moved.
class FeedRecyclerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : RecyclerView(context, attrs) {

    // True from a press on scrolling widget content until its lift.
    var widgetHolds = false
        private set

    // Whether a row is a "Fullscreen" card (FeedFillPages sets it).
    var fullPageRow: ((View) -> Boolean)? = null

    private var downY = 0f
    private var directionKnown = false
    private var heldStack: WidgetStackView? = null

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            // A press that stops a fling stays the list's, as it always was.
            MotionEvent.ACTION_DOWN -> {
                downY = ev.rawY
                directionKnown = false
                // A card's stack swiped up and down holds the list too,
                // until a swipe goes where it has no widget (onDragStarts).
                heldStack = stackAt(this, ev.rawX, ev.rawY)?.takeIf { !it.horizontal && it.count > 1 }
                widgetHolds = scrollState != SCROLL_STATE_SETTLING &&
                    (heldStack != null || scrollingWidgetAt(this, ev.rawX, ev.rawY, false, EITHER_WAY))
            }
            // A full-page widget covers the screen, so the page would have
            // nowhere left to be dragged by: once such a widget's own
            // content can go no further the drag is the page's, which is
            // what brings the search pill back. Smaller widgets keep every
            // drag, end of their list or not, as in the reference (#354).
            MotionEvent.ACTION_MOVE -> onDragStarts(ev)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> Unit
        }
        val handled = super.dispatchTouchEvent(ev)
        if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
            widgetHolds = false
        }
        return handled
    }

    // The drag's direction is known. A full-page card's widget covers the
    // screen, so the page would have nowhere left to be dragged by: it
    // hands the drag back to the page when its own content can go no
    // further that way (which brings the search pill in), and whenever the
    // page is still part way down, so an upward drag closes that gap
    // first and the card snaps back to the whole screen.
    private fun onDragStarts(ev: MotionEvent) {
        if (!widgetHolds || directionKnown) return
        val travel = ev.rawY - downY
        if (abs(travel) <= ViewConfiguration.get(context).scaledTouchSlop) return
        directionKnown = true
        val row = findChildViewUnder(ev.x, ev.y)?.takeIf { fullPageRow?.invoke(it) == true }
        val stack = heldStack
        if (stack != null) {
            // A finger going up brings the next widget.
            val direction = (if (travel < 0) 1 else -1) * stack.forward
            widgetHolds = stackNeighbour(stack.shown, stack.count, stack.loop, direction) >= 0
        } else if (row != null) {
            val up = travel < 0
            widgetHolds = !(up && row.top > 0) &&
                scrollingWidgetAt(this, ev.rawX, ev.rawY, false, if (up) 1 else -1)
        }
    }

    private companion object {
        // Any direction the widget's content can still move in.
        const val EITHER_WAY = 0
    }
}

// Scrolls only while the list lets it. held: a widget has the press (and no
// card is being dragged, whose edge scroll needs the list).
class FeedLayoutManager(context: Context, private val held: () -> Boolean) : LinearLayoutManager(context) {
    override fun canScrollVertically(): Boolean = !held() && super.canScrollVertically()
}

// The widget stack under the screen point (x, y), if any.
private fun stackAt(view: View, x: Float, y: Float): WidgetStackView? = when {
    view.visibility != View.VISIBLE || !contains(view, x, y) -> null
    view is WidgetStackView -> view
    view is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { stackAt(view.getChildAt(it), x, y) }
    else -> null
}

// Whether a view under the screen point (x, y), inside a hosted widget,
// can scroll - either way (direction 0), or the one way asked for.
private fun scrollingWidgetAt(view: View, x: Float, y: Float, inWidget: Boolean, direction: Int): Boolean {
    if (view.visibility != View.VISIBLE || !contains(view, x, y)) return false
    val widget = inWidget || view is AppWidgetHostView
    val scrolls = if (direction == 0) {
        view.canScrollVertically(1) || view.canScrollVertically(-1)
    } else {
        view.canScrollVertically(direction)
    }
    return (widget && scrolls) ||
        view is ViewGroup &&
        (0 until view.childCount).any { scrollingWidgetAt(view.getChildAt(it), x, y, widget, direction) }
}

private val location = IntArray(2)

private fun contains(view: View, x: Float, y: Float): Boolean {
    view.getLocationOnScreen(location)
    return x >= location[0] && x < location[0] + view.width && y >= location[1] && y < location[1] + view.height
}
