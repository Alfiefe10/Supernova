package com.supernova.launcher.ui

import android.content.Context
import android.view.inputmethod.InputMethodManager
import com.supernova.launcher.R
import com.supernova.launcher.data.StackOptions
import com.supernova.launcher.databinding.DialogWidgetStackEditorBinding
import com.supernova.launcher.databinding.ItemWidgetStackOptionBinding
import com.supernova.launcher.ui.settings.EnumLabels

// Edit stack's own settings for the stack: its name under it, its swipe, its
// loop and dots (each either its own or as in settings), auto-rotate and
// smart rotate. Staged like the rest of Edit stack: `options` is what Done
// saves.
internal class WidgetStackEditorOptions(
    private val binding: DialogWidgetStackEditorBinding,
    start: StackOptions,
    private val callbacks: WidgetStackEditor.Callbacks
) {
    var options: StackOptions = start
        private set

    private val context: Context get() = binding.root.context
    private val defaults = callbacks.options.defaults

    // Each value pill's refresh, for after any change.
    private val rebinds = mutableListOf<() -> Unit>()

    init {
        binding.stackOptionShowName.setOnClickListener {
            leaveName()
            options = options.copy(showName = !options.showName)
            bind()
        }
        binding.stackOptionFirst.setOnClickListener {
            leaveName()
            options = options.copy(returnToFirst = !options.returnToFirst)
            bind()
        }
        binding.stackOptionSmart.setOnClickListener {
            leaveName()
            val on = !options.smartRotate
            options = options.copy(smartRotate = on)
            if (on && !callbacks.options.canSmartRotate()) callbacks.options.askSmartRotate()
            bind()
        }
        binding.stackOptionSwipe.stackOptionTitle.setText(R.string.widget_stack_option_swipe)
        binding.stackOptionLoop.stackOptionTitle.setText(R.string.widget_stack_option_loop)
        binding.stackOptionDots.stackOptionTitle.setText(R.string.widget_stack_option_dots)
        binding.stackOptionRotate.stackOptionTitle.setText(R.string.widget_stack_option_rotate)
        choice(binding.stackOptionSwipe, {
            listOf(null) + WidgetStackSwipe.entries
        }, { it.swipe }, { value -> options.copy(swipe = value) }) { value ->
            value?.let { context.getString(EnumLabels.of(it)) }
                ?: asInSettings(context.getString(EnumLabels.of(defaults.swipe)))
        }
        choice(binding.stackOptionLoop, { listOf(null, true, false) },
            { it.loop }, { value -> options.copy(loop = value) }) { value -> onOff(value, defaults.loop) }
        choice(binding.stackOptionDots, { listOf(null, true, false) },
            { it.dots }, { value -> options.copy(dots = value) }) { value -> onOff(value, defaults.dots) }
        choice(binding.stackOptionRotate, { ROTATE_SECONDS },
            { it.rotateSeconds.takeIf(ROTATE_SECONDS::contains) ?: 0 }, { value -> options.copy(rotateSeconds = value) }
        ) { seconds -> rotateLabel(context, seconds) }
        bind()
    }

    private fun bind() {
        binding.stackOptionShowNameSwitch.isChecked = options.showName
        binding.stackOptionFirstSwitch.isChecked = options.returnToFirst
        binding.stackOptionSmartSwitch.isChecked = options.smartRotate
        binding.stackOptionSmartSummary.setText(
            if (options.smartRotate && !callbacks.options.canSmartRotate()) {
                R.string.widget_stack_option_smart_access
            } else {
                R.string.widget_stack_option_smart_summary
            }
        )
        rebinds.forEach { it() }
    }

    // One setting with a value pill that opens its choices.
    private fun <T> choice(
        row: ItemWidgetStackOptionBinding,
        values: () -> List<T>,
        current: (StackOptions) -> T,
        set: (T) -> StackOptions,
        label: (T) -> CharSequence
    ) {
        val refresh = { row.stackOptionValue.text = label(current(options)) }
        rebinds += refresh
        refresh()
        row.root.setOnClickListener {
            leaveName()
            val all = values()
            callbacks.options.choose(row.stackOptionValue, all.map(label), all.indexOf(current(options))) { picked ->
                // Not getOrNull: "As in settings" is the value null.
                if (picked in all.indices) options = set(all[picked])
                bind()
            }
        }
    }

    // An option touched while the name field has focus: the field lets go,
    // and its keyboard with it. Kept, the focus pulled the dialog's scroll
    // back up to the field each time a choice menu closed.
    private fun leaveName() {
        val name = binding.stackEditorName
        if (!name.hasFocus()) return
        name.clearFocus()
        context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(name.windowToken, 0)
    }

    private fun asInSettings(value: CharSequence): CharSequence =
        context.getString(R.string.widget_stack_option_default, value)

    private fun onOff(value: Boolean?, setting: Boolean): CharSequence {
        fun word(on: Boolean) =
            context.getString(if (on) R.string.widget_stack_option_on else R.string.widget_stack_option_off)
        return value?.let(::word) ?: asInSettings(word(setting))
    }

    companion object {
        // Auto-rotate's choices, in seconds; 0 is off.
        val ROTATE_SECONDS = listOf(0, 10, 30, 60, 300, 900)
        private const val MINUTE = 60

        fun rotateLabel(context: Context, seconds: Int): CharSequence = when {
            seconds <= 0 -> context.getString(R.string.widget_stack_option_off)
            seconds < MINUTE -> context.resources.getQuantityString(
                R.plurals.widget_stack_option_rotate_seconds, seconds, seconds
            )
            else -> context.resources.getQuantityString(
                R.plurals.widget_stack_option_rotate_minutes, seconds / MINUTE, seconds / MINUTE
            )
        }
    }
}
