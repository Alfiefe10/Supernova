package com.supernova.launcher.ui

import com.supernova.launcher.data.SettingEnumSerializer

// Which way a swipe on a widget stack moves to its next widget: across, as
// One UI's stacks do (a swipe past either end goes on to the page swipe), or
// up and down, as Pixel's and iOS's do (the home swipes still work outside
// the stack).
@kotlinx.serialization.Serializable(with = WidgetStackSwipe.Names::class)
enum class WidgetStackSwipe {
    HORIZONTAL,
    VERTICAL;

    // Its name in the store and in a backup, read back leniently.
    object Names : SettingEnumSerializer<WidgetStackSwipe>("WidgetStackSwipe", entries, HORIZONTAL)

    companion object {
        fun fromName(name: String): WidgetStackSwipe = Names.parse(name)
    }
}
