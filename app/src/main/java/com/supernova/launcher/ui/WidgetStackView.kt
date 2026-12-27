package com.supernova.launcher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import com.supernova.launcher.R
import com.supernova.launcher.widget.SupernovaWidgetHostView
import kotlin.math.abs
import kotlin.math.max

// A widget stack on the home screen: its widgets' views laid over each other
// in the item's cells, one in view, the others laid out at the same size but
// invisible - so each still hears the stack's size, and none takes a touch. A
// swipe along `swipe` (WidgetStackSwipeGesture) moves to the next or the
// previous one, which slides in under the finger; dots show how many there
// are and which is up.
class WidgetStackView(context: Context) : FrameLayout(context) {

    var swipe: WidgetStackSwipe = WidgetStackSwipe.HORIZONTAL
        set(value) {
            if (field == value) return
            field = value
            gesture.reset()
        }

    // Whether the last widget leads on to the first, and back.
    var loop = false

    // The widgets' own corner radius, which the stack's clip follows.
    var cornerRadiusPx = 0f
        set(value) {
            if (field == value) return
            field = value
            invalidateOutline()
        }

    var animationsOn: () -> Boolean = { true }

    // A swipe or an accessibility action brought another widget into view.
    var onShownChanged: (Int) -> Unit = {}

    // What a screen reader says for the stack showing widget `index`.
    var describe: (index: Int, count: Int) -> CharSequence = { _, _ -> "" }

    private val members = ArrayList<View>()
    val count: Int get() = members.size

    var shown = 0
        private set

    // The model's stackShown at the last bind: a rebind with the same value
    // leaves the stack on the widget it was swiped to, which the model may
    // not have saved yet; a new value (an add, an undo) is taken.
    private var boundShown = -1

    private val gesture = WidgetStackSwipeGesture(this)

    // True from the move that made a swipe the stack's to the end of its
    // settle; WidgetController reads it to keep the home gestures off it.
    val swiping: Boolean get() = gesture.swiping

    internal val horizontal: Boolean get() = swipe == WidgetStackSwipe.HORIZONTAL
    // Across, the next widget is on the reading side, as the next page is:
    // a finger towards the start brings it (left, or right in a right-to-left
    // language); up and down, it is below. 1, or -1 when mirrored.
    internal val forward: Int get() = if (horizontal && layoutDirection == LAYOUT_DIRECTION_RTL) -1 else 1
    internal val extent: Int get() = if (horizontal) width else height
    internal val shownView: View? get() = members.getOrNull(shown)

    private val density = resources.displayMetrics.density
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        setShadowLayer(DOT_SHADOW_DP * density, 0f, 0f, DOT_SHADOW_COLOR)
    }

    // A dark ring keeps the dots seen on a light widget.
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = DOT_RING_DP * density
        color = DOT_RING_COLOR
    }

    init {
        // The dots draw over the widgets.
        setWillNotDraw(false)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        // The page lets its children draw past their bounds, so the stack
        // keeps the widget sliding in to its own frame, in the widgets' shape:
        // beside the stack, it isn't seen.
        outlineProvider = StackOutline
        clipToOutline = true
    }

    // The stack's widgets' views, in order, and the one the model has in view.
    // A view already in another parent (a widget moved into the stack) is
    // taken from it.
    fun setMembers(views: List<View>, modelShown: Int) {
        val keepShown = views == members && modelShown == boundShown
        if (views != members) {
            gesture.reset()
            for (i in childCount - 1 downTo 0) {
                val child = getChildAt(i)
                if (child in views) continue
                // A widget leaving the stack goes as it would stand alone.
                (child as? SupernovaWidgetHostView)?.holdUpdates = false
                child.visibility = View.VISIBLE
                child.translationX = 0f
                child.translationY = 0f
                removeViewAt(i)
            }
            views.forEach { view ->
                if (view.parent !== this) {
                    (view.parent as? ViewGroup)?.removeView(view)
                    addView(view, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
                }
            }
            members.clear()
            members.addAll(views)
        }
        boundShown = modelShown
        shown = (if (keepShown) shown else modelShown).coerceIn(0, max(0, members.size - 1))
        place(0f, -1)
        contentDescription = if (members.size > 1) describe(shown, members.size) else null
    }

    // Brings widget `index` into view: at once from an accessibility action,
    // or at the end of a swipe's settle.
    fun show(index: Int) {
        if (index !in members.indices || index == shown) return
        gesture.reset()
        shown = index
        place(0f, -1)
        contentDescription = describe(shown, members.size)
        onShownChanged(index)
    }

    // The widget in view sits `offset` along the axis, `target` beside it
    // coming in; the others rest unseen in place, their updates held
    // (SupernovaWidgetHostView.holdUpdates) - the stack's whole saving: a
    // widget out of view inflates, applies and lays out nothing.
    internal fun place(offset: Float, target: Int) {
        val size = extent.toFloat()
        members.forEachIndexed { i, view ->
            val position = when {
                i == shown -> offset
                i == target && offset != 0f -> if (offset < 0) offset + size else offset - size
                else -> null
            }
            (view as? SupernovaWidgetHostView)?.holdUpdates = position == null
            view.visibility = if (position != null) View.VISIBLE else View.INVISIBLE
            view.translationX = if (horizontal) position ?: 0f else 0f
            view.translationY = if (horizontal) 0f else position ?: 0f
        }
        invalidate()
    }

    // A finger on the stack: the widgets a swipe could bring in take what
    // they held now, so it has landed (inflated off the main thread) by the
    // time one slides in. A press that comes to nothing holds them again.
    internal fun warmNeighbours(warm: Boolean) {
        if (!warm) {
            if (!gesture.swiping) place(0f, -1)
            return
        }
        listOf(1, -1).map { stackNeighbour(shown, members.size, loop, it) }.forEach { i ->
            (members.getOrNull(i) as? SupernovaWidgetHostView)?.holdUpdates = false
        }
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = gesture.onIntercept(ev)

    override fun onTouchEvent(ev: MotionEvent): Boolean = gesture.onTouch(ev)

    override fun onDetachedFromWindow() {
        gesture.reset()
        super.onDetachedFromWindow()
    }

    // The dots: along the bottom for a stack swiped across, down the end
    // edge for one swiped up and down. The one in view is solid; while a
    // swipe moves, the light passes between the two by how far it has gone.
    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        val n = members.size
        if (n < 2) return
        val radius = DOT_RADIUS_DP * density
        val inset = DOT_INSET_DP * density
        // Many widgets in a small stack: the dots close up to fit its edge.
        val room = (if (horizontal) width else height) - 2 * inset
        val gap = minOf(DOT_GAP_DP * density, room / (n - 1)).coerceAtLeast(0f)
        val run = (n - 1) * gap
        val progress = if (extent > 0) abs(gesture.offset) / extent else 0f
        for (i in 0 until n) {
            val lit = when (i) {
                shown -> 1f - progress
                gesture.target -> progress
                else -> 0f
            }
            dotPaint.alpha = (DOT_ALPHA_DIM + (DOT_ALPHA_LIT - DOT_ALPHA_DIM) * lit).toInt()
            val step = i * gap - run / 2f
            val x = when {
                horizontal -> width / 2f + step * forward
                layoutDirection == LAYOUT_DIRECTION_RTL -> inset
                else -> width - inset
            }
            val y = if (horizontal) height - inset else height / 2f + step
            canvas.drawCircle(x, y, radius, dotPaint)
            canvas.drawCircle(x, y, radius, ringPaint)
        }
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        if (members.size < 2) return
        listOf(
            R.id.action_widget_stack_next to R.string.widget_stack_next,
            R.id.action_widget_stack_previous to R.string.widget_stack_previous
        ).forEach { (id, label) ->
            info.addAction(AccessibilityNodeInfo.AccessibilityAction(id, context.getString(label)))
        }
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
        val n = members.size
        val step = when (action) {
            R.id.action_widget_stack_next -> 1
            R.id.action_widget_stack_previous -> -1
            else -> 0
        }
        val next = stackNeighbour(shown, n, loop, step)
        if (step == 0 || next < 0) return super.performAccessibilityAction(action, arguments)
        show(next)
        return true
    }

    private object StackOutline : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            val radius = (view as? WidgetStackView)?.cornerRadiusPx ?: 0f
            outline.setRoundRect(0, 0, view.width, view.height, radius)
        }
    }

    private companion object {
        const val DOT_RADIUS_DP = 2.5f
        const val DOT_GAP_DP = 9f
        const val DOT_INSET_DP = 7f
        const val DOT_SHADOW_DP = 2f
        const val DOT_SHADOW_COLOR = 0x66000000
        const val DOT_RING_DP = 0.75f
        const val DOT_RING_COLOR = 0x59000000
        const val DOT_ALPHA_LIT = 245
        const val DOT_ALPHA_DIM = 110
    }
}

// Whether `view` has content at (x, y), in its own coordinates, that scrolls
// that way itself: such content keeps a swipe from the stack.
internal fun scrollsAt(view: View, x: Float, y: Float, horizontal: Boolean, direction: Int): Boolean {
    val inside = x >= 0 && y >= 0 && x <= view.width && y <= view.height
    if (!inside || view.visibility != View.VISIBLE) return false
    val scrolls = if (horizontal) view.canScrollHorizontally(direction) else view.canScrollVertically(direction)
    return scrolls || view is ViewGroup && (0 until view.childCount).any { i ->
        val child = view.getChildAt(i)
        scrollsAt(child, x - child.left + view.scrollX, y - child.top + view.scrollY, horizontal, direction)
    }
}
