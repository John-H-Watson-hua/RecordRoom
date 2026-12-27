package org.recordroom.data

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document as Doc
import android.provider.MediaStore.Audio.Media as Audio
import android.provider.OpenableColumns
import java.io.InputStream
import org.recordroom.core.Song

fun InputStream.limited(max: Int): ByteArray = use { source ->
    val buffer = ByteArray(16384)
    val bytes = java.io.ByteArrayOutputStream()
    while (true) {
        val size = source.read(buffer)
        if (size < 0) break
        require(bytes.size() + size <= max) { "文件过大" }
        bytes.write(buffer, 0, size)
    }
    bytes.toByteArray()
}

class Scanner(private val context: Context) {
    private val resolver = context.contentResolver

    fun remember(uri: Uri) =
        runCatching {
                resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            .isSuccess

    fun readText(uri: Uri, max: Int = 512 * 1024) =
        requireNotNull(resolver.openInputStream(uri))
            .limited(max)
            .toString(Charsets.UTF_8)
            .removePrefix("\uFEFF")

    fun media(): List<Song> = buildList {
        val path = if (android.os.Build.VERSION.SDK_INT >= 29) "relative_path" else Audio.DATA
        val cols =
            arrayOf(
                Audio._ID,
                Audio.TITLE,
                Audio.ARTIST,
                Audio.ALBUM,
                Audio.DURATION,
                path,
                Audio.DATE_ADDED,
            )
        resolver.query(Audio.EXTERNAL_CONTENT_URI, cols, "${Audio.IS_MUSIC}!=0", null, null)?.use {
            c ->
            fun text(i: Int) = (c.getString(i) ?: "").takeUnless { it == "<unknown>" }.orEmpty()
            while (c.moveToNext()) {
                val uri =
                    android.content.ContentUris.withAppendedId(
                        Audio.EXTERNAL_CONTENT_URI,
                        c.getLong(0),
                    )
                val folder = text(5).substringBeforeLast('/').substringAfterLast('/')
                add(
                    Song(
                        uri.toString(),
                        text(1).ifBlank { "音频 ${text(0)}" },
                        text(2),
                        text(3),
                        folder,
                        c.getLong(4),
                        c.getLong(6) * 1000,
                    )
                )
            }
        }
    }

    fun file(uri: Uri, name: String? = null, folder: String = "手动导入", lyrics: String = ""): Song {
        require(uri.scheme == "content")
        val label =
            name
                ?: resolver
                    .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { if (it.moveToFirst()) it.getString(0) else null }
                ?: "音频"
        val m = MediaMetadataRetriever()
        try {
            m.setDataSource(context, uri)
            fun meta(key: Int) = m.extractMetadata(key).orEmpty()
            require(meta(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes")
            return Song(
                uri.toString(),
                meta(7).ifBlank { label.substringBeforeLast('.') },
                meta(2),
                meta(1),
                folder,
                meta(9).toLongOrNull() ?: 0,
                lyrics = lyrics,
                quality = (meta(20).toIntOrNull() ?: 0) / 1000,
            )
        } finally {
            m.release()
        }
    }

    fun tree(uri: Uri): Pair<List<Song>, Int> {
        val result = mutableListOf<Song>()
        val visited = hashSetOf<String>()
        var bad = 0
        fun scan(id: String, folder: String, depth: Int) {
            if (depth > 32 || !visited.add(id)) return
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(uri, id)
            val files = mutableListOf<Triple<String, String, String>>()
            resolver
                .query(
                    children,
                    arrayOf(Doc.COLUMN_DOCUMENT_ID, Doc.COLUMN_DISPLAY_NAME, Doc.COLUMN_MIME_TYPE),
                    null,
                    null,
                    null,
                )
                ?.use { c ->
                    while (c.moveToNext()) files.add(
                        Triple(c.getString(0), c.getString(1).orEmpty(), c.getString(2).orEmpty())
                    )
                }
            fun item(key: String) = DocumentsContract.buildDocumentUriUsingTree(uri, key)
            val lrc =
                files
                    .filter { it.second.endsWith(".lrc", true) }
                    .associate { it.second.dropLast(4).lowercase() to it.first }
            for ((key, name, type) in files) {
                if (type == Doc.MIME_TYPE_DIR) scan(key, name, depth + 1)
                else if (
                    type.startsWith("audio/") ||
                        name.substringAfterLast('.').lowercase() in
                            setOf(
                                "mp3",
                                "aac",
                                "m4a",
                                "flac",
                                "wav",
                                "ogg",
                                "opus",
                                "ape",
                                "aiff",
                                "alac",
                            )
                ) {
                    val text =
                        lrc[name.substringBeforeLast('.').lowercase()]?.let {
                            runCatching { readText(item(it)) }.getOrNull()
                        }
                    runCatching { file(item(key), name, folder, text.orEmpty()) }
                        .onSuccess { result.add(it) }
                        .onFailure { bad++ }
                }
            }
        }
        val root = DocumentsContract.getTreeDocumentId(uri)
        scan(root, root.substringAfterLast(':').substringAfterLast('/'), 0)
        return result to bad
    }
}
