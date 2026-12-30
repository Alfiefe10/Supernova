package com.supernova.launcher.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.core.graphics.withClip
import com.supernova.launcher.R

// What a widget shows while another widget held over it would make the two a
// stack on its drop: a light veil and outline over it, and a "Drop to stack"
// chip rising into its middle. Drawn in an overlay, so the page's layout
// never changes for it.
class WidgetStackDropHint(context: Context, private val cornerRadiusPx: Float) : Drawable() {

    private val density = context.resources.displayMetrics.density
    private val text = context.getString(R.string.widget_stack_drop_hint)

    private val veil = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = VEIL_COLOR }
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = OUTLINE_DP * density
        color = Color.WHITE
    }
    private val chip = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = CHIP_COLOR
        setShadowLayer(CHIP_SHADOW_DP * density, 0f, CHIP_SHADOW_DP * density / 2, SHADOW_COLOR)
    }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = TEXT_SP * context.resources.configuration.fontScale * density
        isFakeBoldText = true
    }
    private val box = RectF()

    // 0 hidden, 1 fully in; the chip rises into place as it goes.
    private var shown = 0f
    private var animator: ValueAnimator? = null
    private var host: View? = null

    // Over `view` but drawn in its window's top overlay: the dragged widget's
    // picture is in the window too, and as large as the target it covers it.
    fun attach(view: View, animate: Boolean) {
        val top = view.rootView
        host = top
        val at = IntArray(2).also(view::getLocationInWindow)
        val scaleX = view.width * view.scaleX
        val scaleY = view.height * view.scaleY
        setBounds(at[0], at[1], at[0] + scaleX.toInt(), at[1] + scaleY.toInt())
        top.overlay.add(this)
        animateTo(1f, animate) {}
    }

    fun detach(animate: Boolean) {
        val view = host ?: return
        animateTo(0f, animate) {
            view.overlay.remove(this)
            host = null
        }
    }

    private fun animateTo(value: Float, animate: Boolean, done: () -> Unit) {
        animator?.cancel()
        if (!animate) {
            shown = value
            invalidateSelf()
            done()
            return
        }
        animator = ValueAnimator.ofFloat(shown, value).apply {
            duration = FADE_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                shown = it.animatedValue as Float
                invalidateSelf()
            }
            doOnEnd(done)
            start()
        }
    }

    override fun draw(canvas: Canvas) {
        if (shown <= 0f) return
        val b = bounds
        val inset = outline.strokeWidth / 2
        box.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset)
        veil.alpha = (Color.alpha(VEIL_COLOR) * shown).toInt()
        outline.alpha = (OUTLINE_ALPHA * shown).toInt()
        canvas.drawRoundRect(box, cornerRadiusPx, cornerRadiusPx, veil)
        canvas.drawRoundRect(box, cornerRadiusPx, cornerRadiusPx, outline)

        val padH = CHIP_PAD_H_DP * density
        val padV = CHIP_PAD_V_DP * density
        val textWidth = label.measureText(text).coerceAtMost(b.width() - 2 * padH - 2 * inset)
        val metrics = label.fontMetrics
        val textHeight = metrics.descent - metrics.ascent
        val rise = (1f - shown) * CHIP_RISE_DP * density
        val cx = b.exactCenterX()
        val cy = b.exactCenterY() + rise
        val halfW = textWidth / 2 + padH
        val halfH = textHeight / 2 + padV
        box.set(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
        chip.alpha = (Color.alpha(CHIP_COLOR) * shown).toInt()
        label.alpha = (ALPHA_FULL * shown).toInt()
        val radius = box.height() / 2
        canvas.drawRoundRect(box, radius, radius, chip)
        canvas.withClip(box) {
            drawText(text, cx - textWidth / 2, cy - (metrics.ascent + metrics.descent) / 2, label)
        }
    }

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    private fun ValueAnimator.doOnEnd(action: () -> Unit) {
        addListener(object : android.animation.AnimatorListenerAdapter() {
            private var cancelled = false
            override fun onAnimationCancel(animation: android.animation.Animator) {
                cancelled = true
            }

            override fun onAnimationEnd(animation: android.animation.Animator) {
                if (!cancelled) action()
            }
        })
    }

    private companion object {
        const val VEIL_COLOR = 0x40FFFFFF
        const val OUTLINE_DP = 2f
        const val OUTLINE_ALPHA = 220
        const val CHIP_COLOR = 0xE0202124.toInt()
        const val SHADOW_COLOR = 0x55000000
        const val CHIP_SHADOW_DP = 4f
        const val CHIP_PAD_H_DP = 14f
        const val CHIP_PAD_V_DP = 8f
        const val CHIP_RISE_DP = 12f
        const val TEXT_SP = 14f
        const val ALPHA_FULL = 255
        const val FADE_MS = 180L
    }
}
