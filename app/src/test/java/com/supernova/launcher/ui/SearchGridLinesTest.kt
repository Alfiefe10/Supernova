package com.supernova.launcher.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchGridLinesTest {

    private fun cut(folders: Int, apps: Int, columns: Int) =
        SearchGridLines.cut(List(folders) { "f$it" }, List(apps) { "a$it" }, columns)
            .map { it.folders + it.apps }

    @Test
    fun `folders lead and share their last line with the first apps`() {
        assertEquals(
            listOf(listOf("f0", "f1", "f2"), listOf("f3", "a0", "a1"), listOf("a2")),
            cut(folders = 4, apps = 3, columns = 3)
        )
    }

    @Test
    fun `every line but the last is full and nothing is lost`() {
        val lines = cut(folders = 7, apps = 740, columns = 5)
        assertEquals(List(7) { "f$it" } + List(740) { "a$it" }, lines.flatten())
        assertEquals(setOf(5), lines.dropLast(1).map { it.size }.toSet())
    }

    @Test
    fun `folders alone, apps alone and nothing`() {
        assertEquals(listOf(listOf("f0", "f1")), cut(folders = 2, apps = 0, columns = 4))
        assertEquals(listOf(listOf("a0", "a1"), listOf("a2")), cut(folders = 0, apps = 3, columns = 2))
        assertEquals(emptyList<List<String>>(), cut(folders = 0, apps = 0, columns = 4))
    }
}
