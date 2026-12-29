package com.supernova.launcher.ui

import android.content.Context
import android.view.MotionEvent
import android.view.ViewConfiguration
import kotlin.math.abs

// A quick flick down on the drawer's list closes the drawer (#810). The sheet
// settles by the last move alone, so a thumb that rolled back a few pixels on
// the lift sent it up again however fast it came down, and a flick that left
// a little sideways was taken for a tab swipe. Here its whole path decides.
internal class DrawerFlickClose(
    context: Context,
    // Whether a pull down from here moves the sheet, not the list.
    private val atTop: () -> Boolean,
    // Closes the drawer if the flick may: one from the top, or one that has
    // the sheet under the finger by now. False when it doesn't.
    private val close: (fromTop: Boolean) -> Boolean
) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val minSpeed = MIN_SPEED_DP * context.resources.displayMetrics.density

    private var downX = 0f
    private var downY = 0f
    private var fromTop = false
    // Past the slop before the lift, so the press it started is over.
    private var moved = false

    fun track(e: MotionEvent) {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.rawX
                downY = e.rawY
                moved = false
                fromTop = atTop()
            }
            MotionEvent.ACTION_MOVE -> if (maxOf(abs(e.rawX - downX), abs(e.rawY - downY)) > slop) moved = true
        }
    }

    // speed: down, in px/s, as the finger left. The pace of the whole gesture
    // counts as well: a roll back at the end reads as a stop.
    fun lift(e: MotionEvent, speed: Float): Boolean {
        val dy = e.rawY - downY
        val pace = dy * MS_PER_S / (e.eventTime - e.downTime).coerceAtLeast(1)
        return moved && isFlickDown(e.rawX - downX, dy, maxOf(speed, pace), slop, minSpeed) && close(fromTop)
    }

    companion object {
        // The fling that changes tab.
        private const val MIN_SPEED_DP = 500f
        private const val MS_PER_S = 1000

        // More down than sideways, and quick.
        fun isFlickDown(dx: Float, dy: Float, speed: Float, slop: Float, minSpeed: Float): Boolean =
            dy > slop && dy > abs(dx) && speed > minSpeed
    }
}
