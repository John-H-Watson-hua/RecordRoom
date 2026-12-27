package org.recordroom.core

import org.junit.Assert.*
import org.junit.Test

class TimedTextTest {
    @Test
    fun lrc() {
        val lines = lyricsOf("[offset:-30]\n[00:20.25][00:10.5]甲\n[00:10.500]A")
        assertEquals(10470L, lines.first().time)
        assertEquals("甲\nA", lines.first().value)
        assertEquals(20220L, lines.last().time)
    }

    @Test
    fun karaoke() {
        val l = lyricsOf("[00:00.0]<00:00.0>甲<00:01.123>乙").first()
        assertEquals("甲乙", l.value)
        assertEquals(1123L, l.words.last().time)
    }

    @Test
    fun plain() {
        assertEquals(-1L, lyricsOf("没有时间").single().time)
    }
}
