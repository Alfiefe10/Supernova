package com.supernova.launcher.ui

import android.content.ComponentName
import android.content.Context
import android.graphics.Rect
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.supernova.launcher.data.StackOptions
import com.supernova.launcher.notification.SupernovaNotificationListener

// Auto-rotate and smart rotate (Edit stack): a stack with auto-rotate moves
// on to its next widget every so often, round its end whatever its loop; one
// with smart rotate brings up the widget of an app that starts playing music
// or video. Only while the home screen is started and the stack is on the
// page in view, never under a finger, and a touch on the stack starts its
// wait again. A widget a rotation brings up is shown, not saved: nothing is
// written every few seconds.
internal class WidgetStackRotation(
    private val context: Context,
    // The stacks with a view, by item id.
    private val stacks: () -> Map<String, WidgetStackView>,
    // A stack's options and its widgets' apps (package names, in order).
    private val options: (String) -> StackOptions?,
    private val apps: (String) -> List<String?>
) {
    private val handler = Handler(Looper.getMainLooper())
    private val due = HashMap<String, Long>()
    private val tick = Runnable(::onTick)
    private val media = PlayingMedia(context, ::onPlaying)
    private var started = false
    private val rect = Rect()

    fun start() {
        started = true
        due.clear()
        refresh()
    }

    fun stop() {
        started = false
        handler.removeCallbacks(tick)
        media.stop()
    }

    // The stacks or their options changed: the next rotation, and whether
    // to listen for media at all.
    fun refresh() {
        handler.removeCallbacks(tick)
        if (!started) return
        val now = SystemClock.uptimeMillis()
        val rotating = stacks().keys.filter { (options(it)?.rotateSeconds ?: 0) > 0 }
        due.keys.retainAll(rotating.toSet())
        rotating.forEach { id -> due.getOrPut(id) { now + intervalMs(id) } }
        due.values.minOrNull()?.let { handler.postAtTime(tick, it) }
        val smart = stacks().keys.any { options(it)?.smartRotate == true }
        if (smart && SupernovaNotificationListener.isEnabled(context)) media.start() else media.stop()
    }

    // A finger on the stack: its wait starts again.
    fun touched(itemId: String) {
        if (itemId in due) due[itemId] = SystemClock.uptimeMillis() + intervalMs(itemId)
    }

    private fun intervalMs(id: String): Long = (options(id)?.rotateSeconds ?: 0) * MS_PER_S

    private fun onTick() {
        val now = SystemClock.uptimeMillis()
        val views = stacks()
        due.entries.filter { it.value <= now }.forEach { entry ->
            val stack = views[entry.key]
            if (stack != null && inView(stack)) stack.step(1, wrap = true, remember = false)
            entry.setValue(now + intervalMs(entry.key))
        }
        refresh()
    }

    private fun onPlaying(packageName: String) {
        stacks().forEach { (id, stack) ->
            if (options(id)?.smartRotate != true || !inView(stack)) return@forEach
            val index = apps(id).indexOf(packageName)
            if (index >= 0 && index != stack.shown) {
                stack.step(if (index > stack.shown) 1 else -1, to = index, remember = false)
                touched(id)
            }
        }
    }

    // On the page in view, with nothing over it and no finger on it.
    private fun inView(stack: WidgetStackView): Boolean =
        stack.isShown && !stack.swiping && stack.count > 1 && stack.getGlobalVisibleRect(rect)

    private companion object {
        const val MS_PER_S = 1000L
    }
}

// Which app starts playing, from the media sessions the notification
// listener lets the launcher see. Listening only between start and stop.
private class PlayingMedia(private val context: Context, private val onPlaying: (String) -> Unit) {

    private val handler = Handler(Looper.getMainLooper())
    private val component by lazy { ComponentName(context, SupernovaNotificationListener::class.java) }
    private var manager: MediaSessionManager? = null
    private val watched = HashMap<MediaController, MediaController.Callback>()

    private val sessions = MediaSessionManager.OnActiveSessionsChangedListener { list -> watch(list.orEmpty()) }

    fun start() {
        if (manager != null) return
        val sessionManager = context.getSystemService(MediaSessionManager::class.java) ?: return
        runCatching {
            sessionManager.addOnActiveSessionsChangedListener(sessions, component, handler)
            manager = sessionManager
            watch(sessionManager.getActiveSessions(component))
        }
    }

    fun stop() {
        runCatching { manager?.removeOnActiveSessionsChangedListener(sessions) }
        manager = null
        watched.forEach { (controller, callback) -> controller.unregisterCallback(callback) }
        watched.clear()
    }

    private fun watch(controllers: List<MediaController?>) {
        val now = controllers.filterNotNull()
        watched.keys.filter { old -> now.none { it.sessionToken == old.sessionToken } }.forEach { gone ->
            watched.remove(gone)?.let(gone::unregisterCallback)
        }
        now.filter { c -> watched.keys.none { it.sessionToken == c.sessionToken } }.forEach { controller ->
            val callback = object : MediaController.Callback() {
                private var playing = controller.playbackState?.state == PlaybackState.STATE_PLAYING
                override fun onPlaybackStateChanged(state: PlaybackState?) {
                    val now = state?.state == PlaybackState.STATE_PLAYING
                    if (now && !playing) onPlaying(controller.packageName)
                    playing = now
                }
            }
            controller.registerCallback(callback, handler)
            watched[controller] = callback
        }
    }
}
