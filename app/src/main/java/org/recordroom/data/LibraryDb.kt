package org.recordroom.data

import android.content.Context
import android.database.DatabaseUtils
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.core.content.contentValuesOf
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import org.recordroom.core.*

data class Library(
    val songs: List<Song> = emptyList(),
    val lists: Map<String, List<String>> = emptyMap(),
    val prefs: Map<String, String> = emptyMap(),
    val ready: Boolean = false,
) {
    val byId by lazy { songs.associateBy { it.uri } }

    fun pref(key: String, default: String = "") = prefs[key] ?: default

    fun flag(key: String, default: Boolean = false) = prefs[key]?.toBooleanStrictOrNull() ?: default

    fun number(key: String, default: Int) = prefs[key]?.toIntOrNull() ?: default
}

class LibraryDb(context: Context, name: String = "room.db") :
    SQLiteOpenHelper(context, name, null, 1) {
    val state = MutableStateFlow(Library())

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE tracks(uri TEXT PRIMARY KEY NOT NULL,title TEXT NOT NULL,
            artist TEXT,album TEXT,folder TEXT,duration INTEGER,added INTEGER,lyrics TEXT,star INTEGER,
            played INTEGER,plays INTEGER,edited INTEGER,quality INTEGER,origin TEXT)"""
        )
        db.execSQL("CREATE INDEX added_idx ON tracks(added DESC)")
        db.execSQL("CREATE TABLE lists(name TEXT PRIMARY KEY NOT NULL)")
        db.execSQL(
            """CREATE TABLE members(name TEXT REFERENCES lists(name) ON DELETE CASCADE,
            uri TEXT REFERENCES tracks(uri) ON DELETE CASCADE, PRIMARY KEY(name,uri))"""
        )
        db.execSQL("CREATE TABLE prefs(key TEXT PRIMARY KEY,value TEXT NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) = error("未支持的数据库版本 $old")

    fun refresh() {
        val db = readableDatabase
        val songs =
            db.rawQuery("SELECT * FROM tracks ORDER BY added DESC,rowid DESC", null).use { c ->
                buildList {
                    while (c.moveToNext()) add(
                        Song(
                            c.getString(0),
                            c.getString(1),
                            c.getString(2),
                            c.getString(3),
                            c.getString(4),
                            c.getLong(5),
                            c.getLong(6),
                            c.getString(7),
                            c.getInt(8) != 0,
                            c.getLong(9),
                            c.getInt(10),
                            c.getInt(11) != 0,
                            c.getInt(12),
                            c.getString(13),
                        )
                    )
                }
            }
        val lists = linkedMapOf<String, MutableList<String>>()
        db.rawQuery(
                "SELECT l.name,m.uri FROM lists l LEFT JOIN members m ON l.name=m.name ORDER BY l.rowid,m.rowid",
                null,
            )
            .use {
                while (it.moveToNext()) {
                    val group = lists.getOrPut(it.getString(0)) { mutableListOf() }
                    if (!it.isNull(1)) group.add(it.getString(1))
                }
            }
        val prefs = mutableMapOf<String, String>()
        db.rawQuery("SELECT key,value FROM prefs WHERE key!='snapshot'", null).use {
            while (it.moveToNext()) prefs[it.getString(0)] = it.getString(1)
        }
        state.value = Library(songs, lists, prefs, true)
    }

    fun transaction(action: SQLiteDatabase.() -> Unit) {
        writableDatabase.run {
            beginTransaction()
            try {
                action()
                setTransactionSuccessful()
            } finally {
                endTransaction()
            }
        }
    }

    fun add(songs: List<Song>) = transaction {
        for (s in songs) {
            val values =
                contentValuesOf(
                    "uri" to s.uri,
                    "title" to s.title,
                    "artist" to s.artist,
                    "album" to s.album,
                    "folder" to s.folder,
                    "duration" to s.duration,
                    "added" to s.added,
                    "lyrics" to s.lyrics,
                    "star" to s.star,
                    "played" to s.played,
                    "plays" to s.plays,
                    "edited" to s.edited,
                    "quality" to s.quality,
                    "origin" to s.origin,
                )
            // REPLACE deletes the old row and cascades to playlists. Preserve all user columns on
            // rescan.
            if (
                insertWithOnConflict("tracks", null, values, SQLiteDatabase.CONFLICT_IGNORE) == -1L
            ) {
                listOf("added", "star", "played", "plays", "edited", "lyrics")
                    .forEach(values::remove)
                update("tracks", values, "uri=? AND edited=0", arrayOf(s.uri))
                if (s.lyrics.isNotBlank())
                    update(
                        "tracks",
                        contentValuesOf("lyrics" to s.lyrics),
                        "uri=? AND lyrics=''",
                        arrayOf(s.uri),
                    )
            }
        }
    }

    fun update(id: String, vararg changes: Pair<String, Any?>) {
        writableDatabase.update("tracks", contentValuesOf(*changes), "uri=?", arrayOf(id))
    }

    fun played(id: String) =
        writableDatabase.execSQL(
            "UPDATE tracks SET plays=plays+1,played=? WHERE uri=?",
            arrayOf<Any>(System.currentTimeMillis(), id),
        )

    fun remove(id: String) = writableDatabase.delete("tracks", "uri=?", arrayOf(id))

    fun list(name: String, id: String? = null, delete: Boolean = false) = transaction {
        require(name.isNotBlank() && name.length <= 80)
        if (!delete) {
            execSQL("INSERT OR IGNORE INTO lists VALUES(?)", arrayOf(name))
            if (id != null) execSQL("INSERT OR IGNORE INTO members VALUES(?,?)", arrayOf(name, id))
        } else if (id == null) delete("lists", "name=?", arrayOf(name))
        else delete("members", "name=? AND uri=?", arrayOf(name, id))
    }

    fun put(key: String, value: Any) {
        writableDatabase.insertWithOnConflict(
            "prefs",
            null,
            contentValuesOf("key" to key, "value" to value.toString()),
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    fun save(s: Snapshot) =
        put(
            "snapshot",
            JSONObject()
                .put("items", JSONArray(s.uris))
                .put("index", s.index)
                .put("position", s.position)
                .put("mode", s.mode),
        )

    fun snapshot(): Snapshot =
        runCatching {
                val json =
                    JSONObject(
                        DatabaseUtils.stringForQuery(
                            readableDatabase,
                            "SELECT value FROM prefs WHERE key='snapshot'",
                            null,
                        )
                    )
                val a = json.getJSONArray("items")
                Snapshot(
                    List(a.length()) { a.getString(it) },
                    json.getInt("index"),
                    json.getLong("position"),
                    json.getInt("mode"),
                )
            }
            .getOrDefault(Snapshot())
}
