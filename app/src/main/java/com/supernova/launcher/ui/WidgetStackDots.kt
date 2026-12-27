package com.supernova.launcher.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import kotlin.math.abs

// A widget stack's dots, drawn over its widgets the way the page indicator is
// drawn under the pages: DOTS, the one in view half as big again and gliding
// with the swipe, or LINE, a short bar a 1/count share of the run long. Its
// color is the indicator's, and with auto-hide it is out of sight at rest,
// comes in under a finger or a swipe, and goes 300ms after the stack is
// still again. Along the bottom of a stack swiped across, down the end edge
// of one swiped up and down.
internal class WidgetStackDots(private val view: View) {

    private val density = view.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        // A soft shadow keeps them seen on a light widget.
        setShadowLayer(SHADOW_DP * density, 0f, 0f, SHADOW_COLOR)
    }
    private val rect = RectF()

    private var style = IndicatorStyle.DOTS
    private var autoHide = false
    private var color = Color.WHITE
    private var motion = 1f
    private var held = false

    // How far in they are faded, 0 to 1.
    private var shown = 1f
    private var shownTarget = 1f
    private var fade: ValueAnimator? = null
    private val hide = Runnable { fadeTo(0f, FADE_OUT_MS) }

    fun configure(style: IndicatorStyle, autoHide: Boolean, color: Int, motion: Float) {
        val wasHiding = this.autoHide
        this.style = style
        this.color = color
        this.motion = motion
        this.autoHide = autoHide
        when {
            autoHide && !wasHiding -> {
                fade?.cancel()
                shown = 0f
                shownTarget = 0f
            }
            !autoHide -> {
                view.removeCallbacks(hide)
                fade?.cancel()
                shown = 1f
                shownTarget = 1f
            }
        }
        view.invalidate()
    }

    // A finger on the stack, or a swipe or a glide under way: in sight, and
    // kept there until it lets go; then gone a moment later.
    fun hold(on: Boolean) {
        held = on
        if (!autoHide) return
        view.removeCallbacks(hide)
        if (on) fadeTo(1f, FADE_IN_MS) else view.postDelayed(hide, HIDE_DELAY_MS)
    }

    fun stop() {
        view.removeCallbacks(hide)
        fade?.cancel()
        fade = null
        if (autoHide && !held) {
            shown = 0f
            shownTarget = 0f
        }
    }

    // `count` widgets, `current` in view, `target` coming in `progress` of
    // the way (Step). `forward` is -1 for a stack mirrored right to left.
    fun draw(canvas: Canvas, step: Step, axis: Axis) {
        if (step.count < 2 || style == IndicatorStyle.NONE || shown <= 0f) return
        val layered = shown < 1f
        if (layered) {
            canvas.saveLayerAlpha(0f, 0f, view.width.toFloat(), view.height.toFloat(), (shown * FULL).toInt())
        }
        paint.color = color
        if (style == IndicatorStyle.LINE) drawLine(canvas, step, axis) else drawDots(canvas, step, axis)
        if (layered) canvas.restore()
    }

    private fun drawDots(canvas: Canvas, step: Step, axis: Axis) {
        val count = step.count
        val (_, current, target) = step
        val progress = step.progress
        val radius = DOT_RADIUS_DP * density
        val big = radius * CURRENT_SCALE
        // Many widgets in a small stack: the dots close up to fit its edge.
        val room = axis.length - 2 * (INSET_DP * density + big)
        val gap = minOf(radius * SPACING_RADII, room / (count - 1)).coerceAtLeast(0f)
        val base = Color.alpha(color)
        paint.alpha = (base * INACTIVE_ALPHA).toInt()
        for (i in 0 until count) axis.at(i, count, gap) { x, y -> canvas.drawCircle(x, y, radius, paint) }
        paint.alpha = base
        // The dot in view glides to the next one; round a loop's end, where
        // it would cross the whole row, it fades across instead.
        if (target >= 0 && abs(target - current) > 1) {
            paint.alpha = (base * (1f - progress)).toInt()
            axis.at(current.toFloat(), count, gap) { x, y -> canvas.drawCircle(x, y, big, paint) }
            paint.alpha = (base * progress).toInt()
            axis.at(target.toFloat(), count, gap) { x, y -> canvas.drawCircle(x, y, big, paint) }
        } else {
            val at = if (target >= 0) current + (target - current) * progress else current.toFloat()
            axis.at(at, count, gap) { x, y -> canvas.drawCircle(x, y, big, paint) }
        }
    }

    private fun drawLine(canvas: Canvas, step: Step, axis: Axis) {
        val count = step.count
        val (_, current, target) = step
        val progress = step.progress
        val run = minOf(axis.length * LINE_SHARE, count * LINE_STEP_DP * density)
        val segment = run / count
        val half = LINE_HEIGHT_DP * density / 2f
        val gliding = target >= 0 && abs(target - current) <= 1
        val at = if (gliding) current + (target - current) * progress else current.toFloat()
        paint.alpha = (Color.alpha(color) * LINE_ALPHA).toInt()
        // The segment's centre, as a dot's would be, `segment` apart.
        axis.at(at, count, segment) { x, y ->
            if (axis.horizontal) rect.set(x - segment / 2, y - half, x + segment / 2, y + half)
            else rect.set(x - half, y - segment / 2, x + half, y + segment / 2)
            canvas.drawRoundRect(rect, half, half, paint)
        }
    }

    private fun fadeTo(target: Float, durationMs: Long) {
        if (target == shownTarget && (fade != null || shown == target)) return
        shownTarget = target
        fade?.cancel()
        val duration = (durationMs * motion).toLong()
        if (duration <= 0L) {
            shown = target
            view.invalidate()
            return
        }
        fade = ValueAnimator.ofFloat(shown, target).apply {
            this.duration = duration
            addUpdateListener {
                shown = it.animatedValue as Float
                view.invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (fade === animation) fade = null
                }
            })
            start()
        }
    }

    // Where the marks run: along the bottom, or down the end edge.
    // Where the stack is: `count` widgets, `current` in view, `target`
    // (-1 for none) coming in `progress` of the way.
    data class Step(val count: Int, val current: Int, val target: Int, val progress: Float)

    class Axis(
        val horizontal: Boolean,
        val forward: Int,
        val width: Int,
        val height: Int,
        val inset: Float,
        val rtl: Boolean
    ) {
        val length: Float get() = (if (horizontal) width else height).toFloat()

        // The centre of mark `index` (a fraction glides between two) of
        // `count`, `gap` apart.
        inline fun at(index: Float, count: Int, gap: Float, draw: (Float, Float) -> Unit) {
            val step = index * gap - (count - 1) * gap / 2f
            when {
                horizontal -> draw(width / 2f + step * forward, height - inset)
                rtl -> draw(inset, height / 2f + step)
                else -> draw(width - inset, height / 2f + step)
            }
        }

        inline fun at(index: Int, count: Int, gap: Float, draw: (Float, Float) -> Unit) =
            at(index.toFloat(), count, gap, draw)
    }

    companion object {
        const val INSET_DP = 7f
        private const val DOT_RADIUS_DP = 2.5f
        private const val CURRENT_SCALE = 1.5f
        // The page indicator's: centres three radii apart.
        private const val SPACING_RADII = 3.4f
        private const val INACTIVE_ALPHA = 0.5f
        private const val LINE_ALPHA = 0.85f
        private const val LINE_HEIGHT_DP = 2f
        private const val LINE_STEP_DP = 14f
        private const val LINE_SHARE = 0.4f
        private const val SHADOW_DP = 2f
        private const val SHADOW_COLOR = 0x66000000
        private const val FULL = 255
        private const val FADE_IN_MS = 250L
        private const val FADE_OUT_MS = 250L
        private const val HIDE_DELAY_MS = 300L
    }
}
