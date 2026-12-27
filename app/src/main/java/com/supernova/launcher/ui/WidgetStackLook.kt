package com.supernova.launcher.ui

import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.data.StackOptions

// How one widget stack looks and behaves: its own options (Edit stack) over
// the settings. Its dots are drawn as the page indicator is - its style, its
// color, and gone at rest when the indicator auto-hides - so a stack reads as
// part of the same home screen.
internal data class WidgetStackLook(
    val swipe: WidgetStackSwipe,
    val loop: Boolean,
    // NONE, DOTS or LINE, as the page indicator's.
    val dots: IndicatorStyle,
    val dotsAutoHide: Boolean,
    val dotColor: Int,
    val haptics: Boolean,
    // The label under the widgets: on, and the stack's own name (blank: the
    // widget in view's name).
    val showName: Boolean,
    val name: String
) {
    companion object {
        fun of(prefs: LauncherPrefs, options: StackOptions, dotColor: Int): WidgetStackLook = WidgetStackLook(
            swipe = options.swipe ?: prefs.widgetStackSwipe,
            loop = options.loop ?: prefs.widgetStackLoop,
            dots = dotStyle(prefs.pageIndicatorStyle, prefs.widgetStackDots, options.dots),
            dotsAutoHide = prefs.pageIndicatorAutoHide,
            dotColor = dotColor,
            haptics = prefs.widgetStackHaptics,
            showName = options.showName,
            name = options.name.trim()
        )

        // The stack's dots: the page indicator's style, while dots are on for
        // the stack (its own choice, or the setting). With the page indicator
        // off, the stack still shows plain dots: it has nothing else that
        // says it holds more than one widget.
        fun dotStyle(indicator: IndicatorStyle, setting: Boolean, own: Boolean?): IndicatorStyle = when {
            !(own ?: setting) -> IndicatorStyle.NONE
            indicator == IndicatorStyle.LINE -> IndicatorStyle.LINE
            else -> IndicatorStyle.DOTS
        }
    }
}
