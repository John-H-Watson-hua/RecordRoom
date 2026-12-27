package org.recordroom.core

import org.junit.Assert.*
import org.junit.Test

class LibraryTest {
    private val sample = Song("a", "Blue Wind", "乐队", "城", duration = 120000)

    @Test
    fun unicodeSearch() {
        assertTrue(sample.matches("ＢＬＵＥ"))
        assertTrue(sample.matches("bw"))
        assertFalse(sample.matches("红"))
    }

    @Test
    fun preserveVersions() {
        val songs =
            listOf(
                sample,
                sample.copy(uri = "b", duration = 121000),
                sample.copy(uri = "c", title = "Blue Wind (Live)"),
                sample.copy(uri = "d", duration = 142000),
            )
        assertEquals(listOf(2, 1, 1), groupsOfSongs(songs).map { it.size })
    }

    @Test
    fun missingBeforeCurrent() {
        assertEquals(
            Snapshot(listOf("b", "b"), 0, 500, 3),
            Snapshot(listOf("a", "b", "b"), 1, 500, 3).available(setOf("b")),
        )
    }

    @Test
    fun missingCurrent() {
        assertEquals(
            Snapshot(listOf("a"), 0, 0, 0),
            Snapshot(listOf("a", "b"), 1, 500, 0).available(setOf("a")),
        )
    }

    @Test
    fun hours() {
        assertEquals("1:01:01", clockText(3661000))
    }
}
