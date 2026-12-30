package com.supernova.launcher.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Outline
import android.os.SystemClock
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.supernova.launcher.widget.SupernovaWidgetHostView
import kotlin.math.abs
import kotlin.math.max

// A widget stack on the home screen (or on a feed card): its widgets' views
// laid over each other in the item's cells, one in view, the others laid out
// at the same size but invisible - so each still hears the stack's size, and
// none takes a touch. A swipe along `swipe` (WidgetStackSwipeGesture) moves
// to the next or the previous one, which slides in under the finger; dots
// (WidgetStackDots) show how many there are and which is up, and an optional
// label under the widgets names the stack or the widget in view.
class WidgetStackView(context: Context) : LinearLayout(context) {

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
            frame.invalidateOutline()
        }

    var animationsOn: () -> Boolean = { true }

    // The animation-speed factor, for the stack's own animations.
    var motionFactor: () -> Float = { 1f }

    // A tick as a swipe lands on another widget.
    var haptics = true

    // A swipe, a glide or an accessibility action brought another widget into
    // view.
    var onShownChanged: (Int) -> Unit = {}

    // A rotation brought it, unsaved (Edit stack's auto-rotate).
    var onShownUnsaved: (Int) -> Unit = {}

    // On a feed card: the list, not the stack, settles who has a swipe
    // (FeedRecyclerView), and a long-press there picks the card up.
    var inList = false

    // A finger came down on the stack.
    var onTouched: () -> Unit = {}

    // Widget `index`'s name, for the label and a screen reader.
    var widgetName: (index: Int) -> CharSequence = { "" }

    // The stack's own name (Edit stack); blank for none.
    var stackName: String = ""

    private val members = ArrayList<View>()
    internal val memberViews: List<View> get() = members
    val count: Int get() = members.size

    var shown = 0
        private set

    // The model's stackShown at the last bind: a rebind with the same value
    // leaves the stack on the widget it was swiped to, which the model may
    // not have saved yet; a new value (an add, an undo) is taken.
    private var boundShown = -1

    internal val motion = WidgetStackMotion(this)
    private val gesture = WidgetStackSwipeGesture(this)

    // When each widget was last in sight (uptime), for releaseUnseen.
    internal val lastSeen = HashMap<View, Long>()

    // True from the move that made a swipe the stack's to the end of its
    // settle; WidgetController reads it to keep the home gestures off it.
    val swiping: Boolean get() = gesture.swiping

    // No pager under the dock's widgets takes the swipe a stack leaves.
    internal val inDock: Boolean get() = (parent as? WorkspaceCanvas)?.dockRow == true
    internal val horizontal: Boolean get() = swipe == WidgetStackSwipe.HORIZONTAL
    // Across, the next widget is on the reading side, as the next page is:
    // a finger towards the start brings it (left, or right in a right-to-left
    // language); up and down, it is below. 1, or -1 when mirrored.
    internal val forward: Int get() = if (horizontal && layoutDirection == LAYOUT_DIRECTION_RTL) -1 else 1
    internal val extent: Int get() = if (horizontal) frame.width else frame.height
    internal val shownView: View? get() = members.getOrNull(shown)

    // The widgets' own frame: the clip that keeps the one sliding in to the
    // stack's shape, and the dots drawn over them.
    private val frame = Frame(context)
    private val dots = WidgetStackDots(frame)

    // Under the widgets, when the stack shows its name.
    internal val nameLabel: TextView = FadingTextView(context).apply {
        gravity = Gravity.CENTER
        maxLines = 1
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        visibility = View.GONE
    }
    private val label = NameLabel(nameLabel)
    internal val accessibility = WidgetStackAccessibility(this)

    init {
        orientation = VERTICAL
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        accessibilityDelegate = accessibility
        addView(frame, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(nameLabel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    // The stack's look and behaviour, its own options over the settings.
    internal fun configure(look: WidgetStackLook) {
        swipe = look.swipe
        loop = look.loop
        haptics = look.haptics
        dots.configure(look.dots, look.dotsAutoHide, look.dotColor, motionFactor())
        stackName = look.name
        nameLabel.visibility = if (look.showName) View.VISIBLE else View.GONE
    }

    // The stack's widgets' views, in order, and the one the model has in view.
    // A view already in another parent (a widget moved into the stack) is
    // taken from it.
    fun setMembers(views: List<View>, modelShown: Int) {
        val keepShown = views == members && modelShown == boundShown
        if (views != members) {
            gesture.reset()
            for (i in frame.childCount - 1 downTo 0) {
                val child = frame.getChildAt(i)
                if (child in views) continue
                // A widget leaving the stack goes as it would stand alone.
                (child as? SupernovaWidgetHostView)?.holdUpdates = false
                child.visibility = View.VISIBLE
                child.translationX = 0f
                child.translationY = 0f
                frame.removeViewAt(i)
                lastSeen.remove(child)
            }
            views.forEach { view ->
                if (view.parent !== frame) {
                    (view.parent as? ViewGroup)?.removeView(view)
                    frame.addView(view, FrameLayout.LayoutParams(MATCH, MATCH))
                    // A widget just dropped on the stack comes in hidden, as
                    // the drag left it (its drag's restore is 400ms off), and
                    // the stack stood empty until then.
                    view.animate().cancel()
                    view.alpha = 1f
                }
            }
            members.clear()
            members.addAll(views)
        }
        boundShown = modelShown
        shown = (if (keepShown) shown else modelShown).coerceIn(0, max(0, members.size - 1))
        place(0f, -1)
        accessibility.announce()
    }

    // Brings widget `index` into view at once: at the end of a swipe's or a
    // glide's settle, or with animations off. `remember`: the model keeps it
    // (a rotation's isn't saved).
    fun show(index: Int, byHand: Boolean = false, remember: Boolean = true) {
        if (index !in members.indices || index == shown) return
        gesture.reset()
        shown = index
        place(0f, -1)
        accessibility.announce()
        if (byHand && haptics) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        if (remember) onShownChanged(index) else onShownUnsaved(index)
    }

    // The next (1) or previous (-1) widget slides in as a swipe would bring
    // it, or widget `to` from that side; `wrap` goes round the ends whatever
    // the loop setting (auto-rotate does). False when there is none.
    fun step(direction: Int, wrap: Boolean = loop, to: Int = -1, remember: Boolean = true): Boolean {
        val next = if (to >= 0) to.takeIf { it in members.indices && it != shown } ?: -1
        else stackNeighbour(shown, members.size, wrap, direction)
        if (next < 0 || gesture.swiping) return next >= 0
        (members[next] as? SupernovaWidgetHostView)?.holdUpdates = false
        dots.hold(true)
        val land = {
            show(next, remember = remember)
            pressed(false)
        }
        if (!motion.glide(next, direction, land)) land()
        return true
    }

    // The next widget comes a little way in and goes back: a new stack shows
    // it holds more than one.
    fun peek() {
        val direction = if (stackNeighbour(shown, members.size, false, 1) >= 0) 1 else -1
        val next = stackNeighbour(shown, members.size, loop, direction)
        if (next < 0 || gesture.swiping || motion.running) return
        (members[next] as? SupernovaWidgetHostView)?.holdUpdates = false
        dots.hold(true)
        motion.peek(next, direction) { pressed(false) }
    }

    // The widget in view sits `offset` along the axis, `target` beside it
    // coming in; the others rest unseen in place, their updates held
    // (SupernovaWidgetHostView.holdUpdates) - the stack's whole saving: a
    // widget out of view inflates, applies and lays out nothing.
    internal fun place(offset: Float, target: Int) {
        val size = extent.toFloat()
        val now = SystemClock.uptimeMillis()
        members.forEachIndexed { i, view ->
            val position = when {
                i == shown -> offset
                i == target && offset != 0f -> if (offset < 0) offset + size else offset - size
                else -> null
            }
            (view as? SupernovaWidgetHostView)?.holdUpdates = position == null
            if (position != null) lastSeen[view] = now
            view.visibility = if (position != null) View.VISIBLE else View.INVISIBLE
            view.translationX = if (horizontal) position ?: 0f else 0f
            view.translationY = if (horizontal) 0f else position ?: 0f
        }
        val progress = if (size > 0f && target >= 0) abs(offset) / size else 0f
        label.update(stackName, widgetName(shown), target.takeIf { it >= 0 }?.let(widgetName), progress)
        frame.invalidate()
    }

    // A finger on the stack (or a glide or a peek under way), and off it
    // again. On, the widgets a swipe could bring in take what they held now,
    // so it has landed (inflated off the main thread) by the time one slides
    // in, and the dots come into sight. Off, short of a swipe, they are held
    // again and the dots go.
    internal fun pressed(on: Boolean) {
        dots.hold(on)
        if (!on) {
            if (!gesture.swiping && !motion.running) place(0f, -1)
            return
        }
        onTouched()
        listOf(1, -1).map { stackNeighbour(shown, members.size, loop, it) }.forEach { i ->
            (members.getOrNull(i) as? SupernovaWidgetHostView)?.holdUpdates = false
        }
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = gesture.onIntercept(ev)

    // Only swipes end up here: the widgets take their own taps.
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean = gesture.onTouch(ev)

    override fun onDetachedFromWindow() {
        gesture.reset()
        dots.stop()
        super.onDetachedFromWindow()
    }

    private inner class Frame(context: Context) : FrameLayout(context) {
        init {
            // The dots draw over the widgets.
            setWillNotDraw(false)
            // The page lets its children draw past their bounds, so the stack
            // keeps the widget sliding in to its own frame, in the widgets'
            // shape: beside the stack, it isn't seen.
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, cornerRadiusPx)
                }
            }
            clipToOutline = true
        }

        override fun dispatchDraw(canvas: Canvas) {
            super.dispatchDraw(canvas)
            val size = extent.toFloat()
            val progress = if (size > 0f) abs(motion.offset) / size else 0f
            val axis = WidgetStackDots.Axis(
                horizontal, forward, width, height, WidgetStackDots.INSET_DP * resources.displayMetrics.density,
                layoutDirection == LAYOUT_DIRECTION_RTL
            )
            dots.draw(canvas, WidgetStackDots.Step(members.size, shown, motion.target, progress), axis)
        }
    }

    // The label under the widgets: the stack's name, or the widget in view's,
    // which a swipe fades over to the next one's as it comes in.
    private class NameLabel(private val view: TextView) {
        fun update(name: String, current: CharSequence, next: CharSequence?, progress: Float) {
            if (view.visibility != View.VISIBLE) return
            val text = when {
                name.isNotEmpty() -> name
                next != null && progress >= HALF -> next
                else -> current
            }
            if (view.text.toString() != text.toString()) view.text = text
            view.alpha = if (name.isEmpty() && next != null && next != current) abs(1f - 2f * progress) else 1f
        }

        private companion object {
            const val HALF = 0.5f
        }
    }

    private companion object {
        const val MATCH = FrameLayout.LayoutParams.MATCH_PARENT
    }
}

// Whether `view` has content at (x, y), in its own coordinates, that scrolls
// that way itself: such content keeps a swipe from the stack. A text cut short
// says it scrolls, but no finger moves a widget's text.
internal fun scrollsAt(view: View, x: Float, y: Float, horizontal: Boolean, direction: Int): Boolean {
    val inside = x >= 0 && y >= 0 && x <= view.width && y <= view.height
    if (!inside || view.visibility != View.VISIBLE || view is TextView) return false
    val scrolls = if (horizontal) view.canScrollHorizontally(direction) else view.canScrollVertically(direction)
    return scrolls || view is ViewGroup && (0 until view.childCount).any { i ->
        val child = view.getChildAt(i)
        scrollsAt(child, x - child.left + view.scrollX, y - child.top + view.scrollY, horizontal, direction)
    }
}

// Lets the widgets of `stack` out of sight for longer than `afterMs` (and
// not beside the one in view) drop what they drew: the stack's memory goes
// back to about one widget's. They draw again, from their last update, when
// they next come into view. How many were let go.
internal fun releaseUnseen(stack: WidgetStackView, now: Long, afterMs: Long): Int {
    val members = stack.memberViews
    val near = setOf(
        stack.shown,
        stackNeighbour(stack.shown, members.size, stack.loop, 1),
        stackNeighbour(stack.shown, members.size, stack.loop, -1)
    )
    return members.withIndex().count { (i, view) ->
        val idle = now - (stack.lastSeen[view] ?: 0L) >= afterMs
        i !in near && idle && !stack.swiping && (view as? SupernovaWidgetHostView)?.updates?.release() == true
    }
}
