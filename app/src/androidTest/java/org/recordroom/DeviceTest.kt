package org.recordroom

import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.recordroom.core.*
import org.recordroom.data.*
import org.recordroom.sources.*

class DeviceTest {
    private val app =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as RoomApp
    private val name = UUID.randomUUID().toString() + ".db"
    private val db = LibraryDb(app, name)
    private val audio =
        Song("content://media/external/audio/media/1", "测试", "本机", duration = 120000)

    @After
    fun cleanup() {
        db.close()
        app.deleteDatabase(name)
    }

    @Test
    fun updatePreservesUserData() {
        db.add(listOf(audio))
        db.list("测试歌单", audio.uri)
        db.update(audio.uri, "star" to true, "lyrics" to "歌词")
        db.played(audio.uri)
        db.add(listOf(audio))
        db.refresh()
        val state = db.state.value
        assertEquals(1, state.songs.single().plays)
        assertTrue(state.songs.single().star)
        assertEquals("歌词", state.songs.single().lyrics)
        assertEquals(listOf(audio.uri), state.lists["测试歌单"])
        db.remove(audio.uri)
        db.refresh()
        assertTrue(db.state.value.lists["测试歌单"]!!.isEmpty())
    }

    @Test
    fun alarmRepeats() {
        val alarm = org.recordroom.playback.Alarm(7, 30, "", "", setOf(1, 3), 65)
        val now = java.time.ZonedDateTime.parse("2025-01-06T07:40:00+08:00")
        assertEquals(
            java.time.ZonedDateTime.parse("2025-01-08T07:30:00+08:00").toInstant().toEpochMilli(),
            alarm.next(now),
        )
        assertEquals(alarm, org.recordroom.playback.alarmOf(alarm.json()))
    }

    @Test
    fun queueSnapshot() {
        val snap = Snapshot(listOf(audio.uri, audio.uri), 1, 12345, 3)
        db.save(snap)
        assertEquals(snap, db.snapshot())
    }

    @Test
    fun originsValidateAndDoNotExportSecrets() {
        val src = Origin(UUID.randomUUID().toString(), "测试", "自定义", "https://example.invalid")
        val temp = UUID.randomUUID().toString()
        try {
            app.catalog.vault.save(src, temp)
            assertEquals(temp, app.catalog.vault.read(src))
            assertFalse(listOf(src).encoded().contains(temp))
            assertEquals("", app.catalog.vault.read(src.copy(base = "https://other.invalid")))
        } finally {
            app.catalog.vault.save(src, "")
        }
        for (bad in
            listOf(
                "file:///a",
                "http://localhost",
                "https://a:b@example.org",
                "https://example.org?t=1",
            )) assertTrue(runCatching { src.copy(base = bad) }.isFailure)
    }

    @Test
    fun sourceParsers() {
        val custom = Origin("a", "源", "自定义", "https://example.invalid")
        val entries =
            listOf(
                """{"songs":[{"id":"1","title":"A","durationMs":12000}]}""",
                """{"subsonic-response":{"status":"ok","searchResult3":{"song":[{"id":"1","title":"A","duration":12}]}}}""",
                """{"Items":[{"Id":"1","Name":"A","RunTimeTicks":120000000}]}""",
            )
        for (i in kinds.indices) {
            val item =
                app.catalog.parse(custom.copy(type = kinds[i]), JSONObject(entries[i])).single()
            assertEquals("A", item.title)
            assertEquals(12000L, item.duration)
            assertFalse(item.uri.contains("/download/"))
        }
    }
}
