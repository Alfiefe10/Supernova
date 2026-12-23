package com.supernova.launcher.ui

// The empty search's grid, folders first and then every app, cut into lines
// of `columns` tiles.
internal object SearchGridLines {
    class Line<F, A>(val folders: List<F>, val apps: List<A>)

    fun <F, A> cut(folders: List<F>, apps: List<A>, columns: Int): List<Line<F, A>> {
        val lead = folders.size
        val total = lead + apps.size
        val step = columns.coerceAtLeast(1)
        return (0 until total step step).map { start ->
            val end = minOf(start + step, total)
            Line(
                folders.subList(minOf(start, lead), minOf(end, lead)),
                apps.subList(maxOf(start - lead, 0), maxOf(end - lead, 0))
            )
        }
    }
}
