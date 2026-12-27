package org.recordroom

import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.recordroom.core.*
import org.recordroom.data.*

class RecoveryTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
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
    fun themeLimits() {
        assertEquals(initial, parseLayers(initial.layoutJson()))
        assertTrue(runCatching { readTheme("""{"version":1,"theme":{"script":"x"}}""") }.isFailure)
        assertTrue(runCatching { readTheme("""{"version":1,"theme":{"spin":"9999"}}""") }.isFailure)
        assertTrue(runCatching { Layer("封面", x = 1.5f) }.isFailure)
    }

    @Test
    fun backupAndSelectiveRecovery() {
        db.add(listOf(audio))
        db.list("A", audio.uri)
        db.put("theme", "深色")
        val file = db.exportBackup("")
        db.remove(audio.uri)
        db.put("theme", "浅色")
        db.restoreBackup(file, "", setOf(Part.LIBRARY))
        db.refresh()
        assertEquals("浅色", db.state.value.pref("theme"))
        assertEquals(audio.uri, db.state.value.lists["A"]!!.single())
        val corrupted = JSONObject(file).put("sha256", "AAAA").toString()
        assertTrue(runCatching { db.restoreBackup(corrupted, "", Part.entries.toSet()) }.isFailure)
        db.refresh()
        assertEquals(audio, db.state.value.songs.single())
    }

    @Test
    fun encryptedRoundTrip() {
        db.add(listOf(audio))
        val backup = db.exportBackup("password1")
        db.remove(audio.uri)
        assertTrue(
            runCatching { db.restoreBackup(backup, "password2", Part.entries.toSet()) }.isFailure
        )
        db.restoreBackup(backup, "password1", Part.entries.toSet())
        db.refresh()
        assertEquals(audio, db.state.value.songs.single())
    }

    @Test
    fun rollbackOnBrokenMember() {
        db.add(listOf(audio))
        assertTrue(
            runCatching {
                    db.transaction {
                        delete("tracks", null, null)
                        execSQL("INSERT INTO members VALUES('none','invalid')")
                    }
                }
                .isFailure
        )
        db.refresh()
        assertEquals(audio, db.state.value.songs.single())
    }
}
