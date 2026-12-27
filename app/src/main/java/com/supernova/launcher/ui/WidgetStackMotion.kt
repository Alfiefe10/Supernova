package com.supernova.launcher.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import kotlin.math.abs

// Where a widget stack's widgets are along its axis, and the animations that
// move them: a swipe's settle, a glide to the next widget (Next widget in its
// menu, a screen reader's scroll, auto-rotate) and the peek a new stack gives
// to show there is more than one widget in it.
internal class WidgetStackMotion(private val stack: WidgetStackView) {

    // How far the widget in view has moved along the axis, and the widget
    // coming in beside it (-1 none).
    var offset = 0f
    var target = -1

    private var animator: ValueAnimator? = null
    val running: Boolean get() = animator != null

    // A running animation lands where it was going, at once.
    fun end() {
        animator?.let {
            animator = null
            it.end()
        }
    }

    // The widget in view slides from `offset` to `end` with `target` beside
    // it; `done` once it is there (at once with animations off).
    fun settleTo(end: Float, done: () -> Unit) {
        val distance = abs(end - offset)
        val extent = stack.extent
        if (!stack.animationsOn() || distance < 1f || extent <= 0) {
            done()
            return
        }
        val share = (distance / extent).coerceIn(MIN_SETTLE_SHARE, 1f)
        run(ValueAnimator.ofFloat(offset, end), (SETTLE_MS * share).toLong(), DecelerateInterpolator(), done)
    }

    // Widget `next`, `direction` (1 the next, -1 the previous) away, slides
    // in as a swipe's would; false where it can't animate.
    fun glide(next: Int, direction: Int, done: () -> Unit): Boolean {
        val size = stack.extent.toFloat()
        if (!stack.animationsOn() || size <= 0f || !stack.isShown) return false
        end()
        target = next
        offset = 0f
        settleTo(-size * direction * stack.forward, done)
        return true
    }

    // Widget `next` comes a little way in and goes back.
    fun peek(next: Int, direction: Int, done: () -> Unit) {
        val size = stack.extent.toFloat()
        if (!stack.animationsOn() || size <= 0f) {
            done()
            return
        }
        end()
        target = next
        val far = -size * PEEK_SHARE * direction * stack.forward
        run(ValueAnimator.ofFloat(0f, far, 0f), PEEK_MS, AccelerateDecelerateInterpolator()) {
            offset = 0f
            target = -1
            done()
        }
    }

    private fun run(anim: ValueAnimator, duration: Long, curve: android.animation.TimeInterpolator, done: () -> Unit) {
        animator = anim.apply {
            this.duration = (duration * stack.motionFactor()).toLong().coerceAtLeast(1L)
            interpolator = curve
            addUpdateListener {
                offset = it.animatedValue as Float
                stack.place(offset, target)
            }
            addListener(object : AnimatorListenerAdapter() {
                private var ended = false
                override fun onAnimationEnd(animation: Animator) {
                    if (ended) return
                    ended = true
                    if (animator === animation) animator = null
                    done()
                }
            })
            start()
        }
    }

    private companion object {
        const val SETTLE_MS = 260L
        const val MIN_SETTLE_SHARE = 0.35f
        const val PEEK_MS = 720L
        // How far the next widget comes in on a peek: a fifth of the stack.
        const val PEEK_SHARE = 0.2f
    }
}
