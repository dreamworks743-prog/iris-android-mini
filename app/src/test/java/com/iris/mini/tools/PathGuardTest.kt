package com.iris.mini.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The workspace path rules are a security boundary: a model that can write `../../` can write
 * anywhere the SAF grant reaches. These cases pin the behaviour down.
 */
class PathGuardTest {

    @Test
    fun `plain relative paths split into segments`() {
        assertEquals(listOf("notes", "todo.md"), PathGuard.segments("notes/todo.md"))
        assertEquals(listOf("file.txt"), PathGuard.segments("file.txt"))
        assertEquals(emptyList<String>(), PathGuard.segments(""))
        assertEquals(emptyList<String>(), PathGuard.segments("/"))
    }

    @Test
    fun `parent traversal is refused`() {
        assertNull(PathGuard.segments("../secret"))
        assertNull(PathGuard.segments("notes/../../secret"))
        assertNull(PathGuard.segments(".."))
        assertNull(PathGuard.segments("a/b/../../../etc/passwd"))
    }

    @Test
    fun `absolute and scheme paths are refused`() {
        assertNull(PathGuard.segments("/etc/passwd"))
        assertNull(PathGuard.segments("content://com.android.externalstorage.documents/tree/x"))
        assertNull(PathGuard.segments("file:/data/data/com.iris.mini/x"))
    }

    @Test
    fun `current directory markers are refused`() {
        assertNull(PathGuard.segments("./notes"))
        assertNull(PathGuard.segments("notes/./a.md"))
    }

    @Test
    fun `backslashes are normalised, not trusted`() {
        assertEquals(listOf("notes", "a.md"), PathGuard.segments("notes\\a.md"))
        assertNull(PathGuard.segments("..\\secret"))
    }

    @Test
    fun `isSafe mirrors segments`() {
        assertTrue(PathGuard.isSafe("notes/todo.md"))
        assertFalse(PathGuard.isSafe("../todo.md"))
        assertFalse(PathGuard.isSafe("/todo.md"))
    }
}
