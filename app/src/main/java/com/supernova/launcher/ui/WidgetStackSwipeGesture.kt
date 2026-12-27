package com.supernova.launcher.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import kotlin.math.abs

// A widget stack's swipe. The stream is the stack's only once it is clearly
// along the stack's axis, there is a widget that way, and the widget in view
// has no content under the finger that scrolls that way itself. Anything else
// stays with whoever would have had it: across, the page swipe at either end
// of the stack and the feed's pull; up and down, the home swipes.
//
// While it decides, a stack swiped across keeps the pager from taking the
// stream at the pager's own slop, which comes first; it lets go the moment
// the swipe turns out not to be its own.
internal class WidgetStackSwipeGesture(private val stack: WidgetStackView) {

    var swiping = false
        private set

    // How far the widget in view has moved along the axis, and the widget
    // coming in beside it (-1 none).
    var offset = 0f
        private set
    var target = -1
        private set

    private var deciding = false
    private var downX = 0f
    private var downY = 0f
    private var dragOrigin = 0f
    private var velocity: VelocityTracker? = null
    private var settle: ValueAnimator? = null

    private val config = ViewConfiguration.get(stack.context)
    private val touchSlop = config.scaledTouchSlop
    private val minFling = config.scaledMinimumFlingVelocity

    private val MotionEvent.along: Float get() = if (stack.horizontal) x else y

    fun onIntercept(ev: MotionEvent): Boolean {
        if (stack.count < 2) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> onDown(ev)
            MotionEvent.ACTION_MOVE -> if (deciding) decide(ev)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                deciding = false
                velocity = velocity.recycled()
                stack.warmNeighbours(false)
            }
        }
        return swiping
    }

    fun onTouch(ev: MotionEvent): Boolean {
        if (!swiping) {
            // A press none of the widgets took (a bare edge) is decided here.
            onIntercept(ev)
            return ev.actionMasked == MotionEvent.ACTION_DOWN && stack.count > 1 || deciding || swiping
        }
        velocity?.addMovement(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> dragTo(ev.along - dragOrigin)
            MotionEvent.ACTION_UP -> finish(cancelled = false)
            MotionEvent.ACTION_CANCEL -> finish(cancelled = true)
        }
        return true
    }

    // Back at rest at once: a settle under way lands where it was going.
    fun reset() {
        settle?.let {
            settle = null
            it.end()
        }
        deciding = false
        swiping = false
        offset = 0f
        target = -1
        velocity = velocity.recycled()
        stack.place(0f, -1)
    }

    private fun onDown(ev: MotionEvent) {
        // A press on a stack still settling finishes the settle.
        settle?.let {
            settle = null
            it.end()
        }
        downX = ev.x
        downY = ev.y
        deciding = true
        stack.warmNeighbours(true)
        velocity = velocity.recycled() ?: VelocityTracker.obtain().also { it.addMovement(ev) }
        if (stack.horizontal) stack.parent?.requestDisallowInterceptTouchEvent(true)
    }

    private fun decide(ev: MotionEvent) {
        velocity?.addMovement(ev)
        val dx = ev.x - downX
        val dy = ev.y - downY
        val onAxis = if (stack.horizontal) dx else dy
        val across = if (stack.horizontal) dy else dx
        if (abs(onAxis) > touchSlop && abs(onAxis) > abs(across)) {
            // A finger towards the start (left, up) brings the next one.
            val direction = (if (onAxis < 0) 1 else -1) * stack.forward
            val view = stack.shownView
            val contentScrolls = view != null &&
                scrollsAt(view, downX - view.left, downY - view.top, stack.horizontal, direction)
            // Up and down, the home swipes were kept off the stream from the
            // down, so at an end the stack keeps it too, and stays put:
            // let go, the widget would take the lift as a tap.
            val next = stackNeighbour(stack.shown, stack.count, stack.loop, direction)
            val takes = next >= 0 || !stack.horizontal
            if (takes && !contentScrolls) start(ev) else handBack()
        } else if (abs(across) > touchSlop) {
            handBack()
        }
    }


    private fun start(ev: MotionEvent) {
        deciding = false
        swiping = true
        // Measured from the slop, so the widget doesn't jump by it.
        val start = if (stack.horizontal) downX else downY
        dragOrigin = start + if (ev.along < start) -touchSlop.toFloat() else touchSlop.toFloat()
        stack.parent?.requestDisallowInterceptTouchEvent(true)
        dragTo(ev.along - dragOrigin)
    }

    // The stack lets the stream go: the pager or the home swipes may have it.
    private fun handBack() {
        deciding = false
        stack.parent?.requestDisallowInterceptTouchEvent(false)
    }

    private fun dragTo(distance: Float) {
        val size = stack.extent.toFloat()
        if (size <= 0f) return
        val direction = (if (distance < 0) 1 else -1) * stack.forward
        val next = stackNeighbour(stack.shown, stack.count, stack.loop, direction)
        // No widget that way: the stack stays put, as at a list's end.
        offset = if (next < 0) 0f else distance.coerceIn(-size, size)
        target = if (offset == 0f) -1 else next
        stack.place(offset, target)
    }

    private fun finish(cancelled: Boolean) {
        val tracker = velocity
        tracker?.computeCurrentVelocity(VELOCITY_UNITS)
        val speed = tracker?.let { if (stack.horizontal) it.xVelocity else it.yVelocity } ?: 0f
        velocity = velocity.recycled()
        val size = stack.extent.toFloat()
        val goingTo = target
        val flung = abs(speed) > minFling * FLING_FACTOR && (speed < 0) == (offset < 0)
        val far = abs(offset) > size * COMMIT_FRACTION
        val commit = !cancelled && goingTo >= 0 && offset != 0f && (far || flung)
        val end = when {
            !commit -> 0f
            offset < 0 -> -size
            else -> size
        }
        settleTo(end) {
            swiping = false
            offset = 0f
            target = -1
            if (commit) stack.show(goingTo) else stack.place(0f, -1)
        }
    }

    private fun settleTo(end: Float, done: () -> Unit) {
        val distance = abs(end - offset)
        val extent = stack.extent
        if (!stack.animationsOn() || distance < 1f || extent <= 0) {
            done()
            return
        }
        val share = (distance / extent).coerceIn(MIN_SETTLE_SHARE, 1f)
        settle = ValueAnimator.ofFloat(offset, end).apply {
            duration = (SETTLE_MS * share).toLong()
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                offset = it.animatedValue as Float
                stack.place(offset, target)
            }
            addListener(object : AnimatorListenerAdapter() {
                private var ended = false
                override fun onAnimationEnd(animation: Animator) {
                    if (ended) return
                    ended = true
                    settle = null
                    done()
                }
            })
            start()
        }
    }


    private companion object {
        // Past this share of the stack's size, or flung, a swipe goes on to
        // the next widget; short of it the widget springs back.
        const val COMMIT_FRACTION = 0.3f
        const val FLING_FACTOR = 4
        const val VELOCITY_UNITS = 1000
        const val SETTLE_MS = 260L
        const val MIN_SETTLE_SHARE = 0.35f
    }
}

// The widget `direction` steps away from `shown` in a stack of `count` (1 the
// next, -1 the previous), or -1 for none. A looping stack goes round; one that
// doesn't ends, and across, its ends hand the swipe on to the page swipe.
internal fun stackNeighbour(shown: Int, count: Int, loop: Boolean, direction: Int): Int {
    val i = shown + direction
    return when {
        count < 2 -> -1
        i in 0 until count -> i
        loop -> (i + count) % count
        else -> -1
    }
}

private fun VelocityTracker?.recycled(): VelocityTracker? {
    this?.recycle()
    return null
}
