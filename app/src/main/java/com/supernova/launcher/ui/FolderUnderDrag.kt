package com.supernova.launcher.ui

import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import com.supernova.launcher.R
import com.supernova.launcher.data.ItemType
import com.supernova.launcher.data.LauncherItem
import com.supernova.launcher.data.LauncherPrefs

// A drop on a folder in the card, both by their item ids.
class IntoFolder(
    val accepts: (itemId: String, folderId: String) -> Boolean,
    val onDropped: (itemId: String, folderId: String) -> Unit
)

// The folder in an open folder's card that a member held over it would go
// into (FolderReorderDrag): the one with the picture on the middle of its
// tile. Its icon grows a little meanwhile, as a dock icon about to take a drop.
internal class FolderUnderDrag(
    private val grid: RecyclerView,
    private val adapter: FolderMemberAdapter,
    private val prefs: () -> LauncherPrefs,
    private val into: IntoFolder
) {
    private var tile: View? = null

    // Where that folder's icon is on screen; null with none.
    val middle: PointF? get() = tile?.let(::iconMiddle)

    // Null for either: nothing held over the card.
    fun aim(itemId: String?, picture: RectF?) {
        val next = if (itemId == null || picture == null) null else folderAt(itemId, picture)
        if (next === tile) return
        tile?.let { scaleIcon(it, 1f) }
        tile = next
        next?.let { scaleIcon(it, SCALE) }
    }

    fun drop(itemId: String) {
        tile?.let(::memberAt)?.let { into.onDropped(itemId, it.id) }
    }

    private fun folderAt(itemId: String, picture: RectF): View? {
        val at = IntArray(2).also(grid::getLocationOnScreen)
        val x = picture.centerX() - at[0]
        val y = picture.centerY() - at[1]
        return (0 until grid.childCount).map(grid::getChildAt).firstOrNull { tile ->
            val position = grid.getChildAdapterPosition(tile)
            FolderReorderMath.onMiddle(slotOf(tile, position), x, y) && canTake(itemId, position)
        }
    }

    // Whether the member at a position is a folder the held one can go into.
    fun canTake(itemId: String, position: Int): Boolean {
        val member = adapter.members.getOrNull(position)
        return member?.itemType == ItemType.FOLDER && member.id != itemId && into.accepts(itemId, member.id)
    }

    private fun memberAt(tile: View): LauncherItem? = adapter.members.getOrNull(grid.getChildAdapterPosition(tile))

    // Where a tile's icon is laid out, however it is scaled or slid.
    private fun iconMiddle(tile: View): PointF {
        val at = IntArray(2).also(grid::getLocationOnScreen)
        val icon = tile.findViewById<View>(R.id.icon)
        val rect = Rect(0, 0, icon.width, icon.height)
        grid.offsetDescendantRectToMyCoords(icon, rect)
        return PointF(at[0] + rect.exactCenterX(), at[1] + rect.exactCenterY())
    }

    private fun scaleIcon(tile: View, scale: Float) {
        tile.findViewById<View>(R.id.icon).animate().scaleX(scale).scaleY(scale)
            .setDuration(Animations.duration(prefs(), SCALE_MS)).start()
    }

    private companion object {
        const val SCALE = 1.15f
        const val SCALE_MS = 120L
    }
}
