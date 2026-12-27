package org.recordroom.data

import android.content.ContentValues
import android.util.Base64
import androidx.core.net.toUri
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.*
import javax.crypto.spec.*
import org.json.*
import org.recordroom.sources.*

const val MAX_BACKUP = 32 * 1024 * 1024
private val tables =
    mapOf(
        "tracks" to
            "uri title artist album folder duration added lyrics star played plays edited quality origin",
        "lists" to "name",
        "members" to "name uri",
        "prefs" to "key value",
    )

private fun ByteArray.b64() = Base64.encodeToString(this, Base64.NO_WRAP)

private fun String.bytes() = Base64.decode(this, Base64.NO_WRAP)

private fun digest(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b)

private fun random(n: Int) = ByteArray(n).also { SecureRandom().nextBytes(it) }

private fun crypt(
    data: ByteArray,
    password: String,
    salt: ByteArray,
    iv: ByteArray,
    mode: Int,
): ByteArray {
    require(salt.size == 16 && iv.size == 12)
    val spec = PBEKeySpec(password.toCharArray(), salt, 320000, 256)
    val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec)
    spec.clearPassword()
    return Cipher.getInstance("AES/GCM/NoPadding").run {
        init(mode, SecretKeySpec(key.encoded, "AES"), GCMParameterSpec(128, iv))
        updateAAD("RecordRoom-1".toByteArray())
        doFinal(data)
    }
}

fun LibraryDb.exportBackup(password: String): String {
    val data = JSONObject()
    transaction {
        for ((name, fields) in tables) {
            val rows = JSONArray()
            rawQuery("SELECT " + fields.replace(" ", ",") + " FROM $name ORDER BY rowid", null)
                .use { c ->
                    while (c.moveToNext()) {
                        if (name == "prefs" && c.getString(0) in listOf("alarm", "backgroundImage"))
                            continue
                        val row = JSONArray()
                        for (i in 0 until c.columnCount) row.put(c.getString(i))
                        rows.put(row)
                    }
                }
            data.put(name, rows)
        }
    }
    val bytes = data.toString().toByteArray()
    require(bytes.size <= 23 * 1024 * 1024)
    val envelope = JSONObject().put("format", "RecordRoom").put("version", 1)
    if (password.isEmpty()) envelope.put("payload", bytes.b64()).put("sha256", digest(bytes).b64())
    else {
        require(password.length >= 8)
        val salt = random(16)
        val iv = random(12)
        envelope
            .put("salt", salt.b64())
            .put("iv", iv.b64())
            .put("payload", crypt(bytes, password, salt, iv, Cipher.ENCRYPT_MODE).b64())
    }
    return envelope.toString()
}

enum class Part(val title: String) {
    LIBRARY("歌曲、收藏、歌单与历史"),
    SETTINGS("设置、主题和音效"),
    SOURCES("音源配置"),
    QUEUE("播放队列与进度"),
}

private fun part(k: String) =
    when (k) {
        "sources" -> Part.SOURCES
        "snapshot" -> Part.QUEUE
        else -> Part.SETTINGS
    }

private fun checkUri(id: String) {
    val u = id.toUri()
    require(id.length <= 4096)
    require(
        (u.scheme == "content" &&
            !u.authority.isNullOrBlank() &&
            u.query == null &&
            u.userInfo == null) ||
            id.matches(
                Regex("https://sources[.]invalid/[a-zA-Z0-9_-]+/(download|stream)/[a-zA-Z0-9_-]+")
            )
    )
}

fun LibraryDb.restoreBackup(text: String, password: String, parts: Set<Part>) {
    val file = JSONObject(text)
    require(
        text.length <= MAX_BACKUP &&
            file.getString("format") == "RecordRoom" &&
            file.getInt("version") == 1
    )
    val bytes = file.getString("payload").bytes()
    val data =
        if (file.has("salt"))
            crypt(
                bytes,
                password,
                file.getString("salt").bytes(),
                file.getString("iv").bytes(),
                Cipher.DECRYPT_MODE,
            )
        else {
            require(MessageDigest.isEqual(file.getString("sha256").bytes(), digest(bytes)))
            bytes
        }
    val root = JSONObject(data.toString(Charsets.UTF_8))
    require(parts.isNotEmpty())
    // A failed validation, FK violation or duplicate member rolls the entire selection back.
    transaction {
        if (Part.LIBRARY in parts) {
            delete("lists", null, null)
            delete("tracks", null, null)
        }
        val keys =
            rawQuery("SELECT key FROM prefs", null).use { c ->
                buildList { while (c.moveToNext()) add(c.getString(0)) }
            }
        for (k in keys) if (part(k) in parts) delete("prefs", "key=?", arrayOf(k))
        for ((table, fields) in tables) {
            val cols = fields.split(" ")
            if (table != "prefs" && Part.LIBRARY !in parts) continue
            val rows = root.getJSONArray(table)
            for (i in 0 until rows.length()) {
                val values = ContentValues()
                val row = rows.getJSONArray(i)
                require(row.length() == cols.size)
                cols.forEachIndexed { j, k -> values.put(k, row.getString(j)) }
                when (table) {
                    "tracks" -> {
                        checkUri(row.getString(0))
                        require(row.getString(1).isNotBlank() && row.getString(7).length <= 524288)
                        for (j in listOf(5, 6, 8, 9, 10, 11, 12)) require(
                            row.getString(j).toLong() >= 0
                        )
                    }
                    "prefs" -> {
                        val key = row.getString(0)
                        if (part(key) !in parts) continue
                        val value = row.getString(1)
                        validateSetting(key, value)
                        when (key) {
                            "sources" ->
                                values.put(
                                    "value",
                                    origins(value).map { it.copy(enabled = false) }.encoded(),
                                )
                            "snapshot" -> {
                                val ids = JSONObject(value).getJSONArray("items")
                                for (j in 0 until ids.length()) checkUri(ids.getString(j))
                            }
                            "plug",
                            "autoScan" -> values.put("value", "false")
                            "alarm",
                            "backgroundImage" -> continue
                        }
                    }
                }
                insertOrThrow(table, null, values)
            }
        }
    }
}
