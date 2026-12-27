package org.recordroom.core

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

data class Song(
    val uri: String,
    val title: String,
    val artist: String = "",
    val album: String = "",
    val folder: String = "",
    val duration: Long = 0,
    val added: Long = System.currentTimeMillis(),
    val lyrics: String = "",
    val star: Boolean = false,
    val played: Long = 0,
    val plays: Int = 0,
    val edited: Boolean = false,
    val quality: Int = 0,
    val origin: String = "",
) {
    val subtitle
        get() =
            listOf(artist, album)
                .filter { it.isNotBlank() }
                .joinToString(" · ")
                .ifEmpty { folder.ifBlank { "未知歌手" } }

    val key
        get() = normalize(title) + "|" + normalize(artist)

    fun matches(text: String): Boolean {
        val fields = normalize(listOf(title, artist, album, folder, lyrics).joinToString(" "))
        val q = normalize(text)
        if (fields.contains(q)) return true
        var i = 0
        for (c in normalize(title + artist)) {
            if (q[i] == c && ++i == q.length) return true
        }
        return false
    }
}

fun normalize(s: String) =
    Normalizer.normalize(s, Normalizer.Form.NFKC)
        .lowercase(Locale.ROOT)
        .filter(Char::isLetterOrDigit)

fun groupsOfSongs(songs: List<Song>): List<List<Song>> {
    val out = mutableListOf<MutableList<Song>>()
    val index = mutableMapOf<String, MutableList<MutableList<Song>>>()
    for (song in songs.distinctBy { it.uri }) {
        val groups = index.getOrPut(song.key) { mutableListOf() }
        val group =
            groups.find {
                val first = it.first()
                song.artist.isNotBlank() &&
                    song.duration > 0 &&
                    first.duration > 0 &&
                    abs(first.duration - song.duration) <= 2000
            }
        if (group != null) group.add(song)
        else
            mutableListOf(song).also {
                groups.add(it)
                out.add(it)
            }
    }
    return out
}

fun clockText(ms: Long): String {
    val t = ms.coerceAtLeast(0) / 1000
    return if (t < 3600) "%d:%02d".format(Locale.ROOT, t / 60, t % 60)
    else "%d:%02d:%02d".format(Locale.ROOT, t / 3600, t / 60 % 60, t % 60)
}

data class Snapshot(
    val uris: List<String> = emptyList(),
    val index: Int = 0,
    val position: Long = 0,
    val mode: Int = 0,
) {
    fun available(ids: Set<String>): Snapshot {
        val filtered = uris.filter { it in ids }
        val offset = uris.take(index.coerceIn(0, uris.size)).count { it in ids }
        val currentValid = uris.getOrNull(index) in ids
        return Snapshot(
            filtered,
            offset.coerceAtMost((filtered.size - 1).coerceAtLeast(0)),
            if (currentValid) position.coerceAtLeast(0) else 0,
            mode.coerceIn(0, 3),
        )
    }
}
