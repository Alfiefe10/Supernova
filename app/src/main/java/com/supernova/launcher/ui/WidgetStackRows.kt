package com.supernova.launcher.ui

import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.view.View
import androidx.core.graphics.drawable.toDrawable
import com.supernova.launcher.R
import com.supernova.launcher.ui.theme.ResolvedSurface
import com.supernova.launcher.ui.theme.Styles
import com.supernova.launcher.ui.theme.SurfaceId
import com.supernova.launcher.widget.SupernovaWidgetHostView
import java.util.concurrent.Executors
import kotlin.math.ceil

// What Edit stack shows about each widget besides its name: a picture of it,
// and whether the stack is too small for it.
internal object WidgetStackRows {

    // A width and height, in pixels or cells.
    data class Size(val width: Int, val height: Int) {
        val empty: Boolean get() = width <= 0 || height <= 0
    }

    // The smallest size a widget works at, in pixels: the size it can be
    // shrunk to where it resizes that way, else its minimum.
    fun smallest(info: AppWidgetProviderInfo): Size {
        val across = info.resizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL != 0
        val down = info.resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL != 0
        val width = if (across && info.minResizeWidth > 0) info.minResizeWidth else info.minWidth
        val height = if (down && info.minResizeHeight > 0) info.minResizeHeight else info.minHeight
        return Size(width, height)
    }

    // The cells a widget needs at least when the stack's `have` pixels are
    // short of its `need`; null when it fits. A pixel or two short is a
    // rounding, not a misfit.
    fun cellsNeeded(need: Size, have: Size, cell: Size): Size? {
        val short = need.width > have.width + SLACK_PX || need.height > have.height + SLACK_PX
        return if (have.empty || cell.empty || !short) {
            null
        } else {
            Size(
                ceil(maxOf(need.width, have.width).toDouble() / cell.width).toInt().coerceAtLeast(1),
                ceil(maxOf(need.height, have.height).toDouble() / cell.height).toInt().coerceAtLeast(1)
            )
        }
    }

    // The widget as it looks now, when it has drawn anything: a copy at
    // most PREVIEW_DP wide. Null while it hasn't (held since it was made).
    fun snapshot(view: View?, context: Context): Drawable? {
        val host = (view as? SupernovaWidgetHostView)
            ?.takeIf { it.updates.drawn && it.width > 0 && it.height > 0 } ?: return null
        val scale = minOf(1f, PREVIEW_DP * context.resources.displayMetrics.density / host.width)
        // Some widgets carry pictures a software canvas can't draw: they get
        // their preview instead.
        return runCatching {
            val bitmap = Bitmap.createBitmap(
                (host.width * scale).toInt().coerceAtLeast(1), (host.height * scale).toInt().coerceAtLeast(1),
                Bitmap.Config.ARGB_8888
            )
            val canvas = Canvas(bitmap)
            canvas.scale(scale, scale)
            host.draw(canvas)
            bitmap.toDrawable(context.resources)
        }.getOrNull()
    }

    // The provider's own preview, off the main thread; null for none.
    fun loadPreview(context: Context, info: AppWidgetProviderInfo, done: (Drawable?) -> Unit) {
        val app = context.applicationContext
        loader.execute {
            val preview = runCatching { info.loadPreviewImage(app, 0) }.getOrNull()
                ?.takeIf { it.intrinsicWidth > 0 && it.intrinsicHeight > 0 }
            main.post { done(preview) }
        }
    }

    // A setting's choices as the launcher's other menus show them, against
    // its value pill. Over a dialog the menu takes the raised surface, as
    // settings' menus do.
    fun choose(
        anchor: View,
        prefs: com.supernova.launcher.data.LauncherPrefs,
        labels: List<CharSequence>,
        selected: Int,
        onPick: (Int) -> Unit
    ) {
        val context = anchor.context
        val popup = Styles.resolve(context, prefs).of(SurfaceId.POPUP)
        val surface = if (popup.surface == context.getColor(R.color.surface)) {
            ResolvedSurface(context.getColor(R.color.raised), popup.text, popup.accent, popup.cornerRadiiDp)
        } else {
            popup
        }
        val at = IntArray(2).also(anchor::getLocationInWindow)
        ChoiceMenu.show(
            anchor = anchor,
            touchX = at[0] + anchor.width / 2f,
            surface = surface,
            labels = labels,
            selected = selected,
            speed = Animations.factor(prefs),
            alignToAnchorEnd = true,
            onPick = onPick
        )
    }

    private const val SLACK_PX = 2
    private const val PREVIEW_DP = 160f
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private val loader by lazy {
        Executors.newSingleThreadExecutor { task -> Thread(task, "stack-previews").apply { isDaemon = true } }
    }
}
