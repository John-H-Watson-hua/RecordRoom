package org.recordroom.sources

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import java.io.IOException
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.crypto.*
import javax.crypto.spec.GCMParameterSpec
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.*
import org.recordroom.RoomApp
import org.recordroom.core.*
import org.recordroom.data.*

val kinds = listOf("自定义", "OpenSubsonic", "Jellyfin")
private val validId = Regex("[a-zA-Z0-9_-]{1,128}")

data class Origin(
    val id: String,
    val name: String,
    val type: String,
    val base: String,
    val enabled: Boolean = true,
) {
    init {
        val url = base.toHttpUrl()
        require(id.matches(validId) && type in kinds && name.isNotBlank() && name.length <= 60)
        require(
            url.isHttps &&
                url.username.isEmpty() &&
                url.password.isEmpty() &&
                url.query == null &&
                url.fragment == null &&
                url.encodedPath.matches(Regex("/[A-Za-z0-9_./-]*")) &&
                base.length <= 512
        )
    }

    fun json(): JSONObject =
        JSONObject()
            .put("id", id)
            .put("name", name)
            .put("type", type)
            .put("base", base)
            .put("enabled", enabled)

    val secretName
        get() = id + "@" + type + "@" + base
}

fun origins(value: String): List<Origin> {
    val a = JSONArray(value)
    require(a.length() <= 16)
    return List(a.length()) { i ->
            a.getJSONObject(i).run {
                Origin(
                    getString("id"),
                    getString("name"),
                    getString("type"),
                    getString("base"),
                    getBoolean("enabled"),
                )
            }
        }
        .also { require(it.distinctBy(Origin::id).size == it.size) }
}

fun List<Origin>.encoded() = JSONArray(map { it.json() }).toString()

fun Library.origins() = runCatching { origins(pref("sources", "[]")) }.getOrDefault(emptyList())

class Vault(context: Context) {
    private val prefs = context.getSharedPreferences("tokens", Context.MODE_PRIVATE)
    private val key: SecretKey by lazy {
        val alias = "recordroom.source"
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        store.getKey(alias, null) as? SecretKey
            ?: KeyGenerator.getInstance("AES", "AndroidKeyStore")
                .apply {
                    init(
                        KeyGenParameterSpec.Builder(
                                alias,
                                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                            )
                            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                            .build()
                    )
                }
                .generateKey()
    }

    fun save(source: Origin, value: String) {
        if (value.isBlank()) {
            prefs.edit { remove(source.secretName) }
            return
        }
        require(value.length <= 2048 && value.all { it.code in 33..126 && it != '"' && it != '\\' })
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(source.secretName.toByteArray())
        prefs.edit {
            putString(
                source.secretName,
                Base64.encodeToString(
                    cipher.iv + cipher.doFinal(value.toByteArray()),
                    Base64.NO_WRAP,
                ),
            )
        }
    }

    fun read(source: Origin): String {
        val value = prefs.getString(source.secretName, null) ?: return ""
        val bytes = Base64.decode(value, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes, 0, 12))
        cipher.updateAAD(source.secretName.toByteArray())
        return cipher.doFinal(bytes, 12, bytes.size - 12).toString(Charsets.UTF_8)
    }
}

class Catalog(private val app: RoomApp) {
    val vault = Vault(app)
    private val http =
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    // The player sees only stable logical URLs. Resolve credentials at request time, never in a
    // queue.
    val streams =
        http
            .newBuilder()
            .addInterceptor { chain ->
                val input = chain.request()
                val target =
                    try {
                        resolve(input.url, false)
                    } catch (e: Exception) {
                        throw IOException("音源已禁用或失效")
                    }
                val merged = target.newBuilder()
                for (key in listOf("Range", "If-Range", "User-Agent")) input.header(key)?.let {
                    merged.header(key, it)
                }
                chain.proceed(merged.build())
            }
            .build()

    private fun request(s: Origin, path: String, args: Map<String, String>): Request {
        val token = vault.read(s)
        val b = (s.base.trimEnd('/') + "/" + path).toHttpUrl().newBuilder()
        val req = Request.Builder().header("User-Agent", "RecordRoom/0.1")
        when (s.type) {
            "Jellyfin" ->
                req.header(
                    "Authorization",
                    "MediaBrowser Client=\"RecordRoom\", Device=\"Android\", DeviceId=\"${s.id}\", Version=\"0.1\", Token=\"$token\"",
                )
            "OpenSubsonic" ->
                b.addQueryParameter("apiKey", token)
                    .addQueryParameter("v", "1.16.1")
                    .addQueryParameter("c", "RecordRoom")
                    .addQueryParameter("f", "json")
            else -> if (token != "") req.header("Authorization", "Bearer $token")
        }
        for ((k, v) in args) b.addQueryParameter(k, v)
        return req.url(b.build()).build()
    }

    fun resolve(uri: HttpUrl, permanent: Boolean): Request {
        require(uri.host == "sources.invalid" && uri.pathSegments.size == 3)
        val (key, access, id) = uri.pathSegments
        val s = app.db.state.value.origins().first { it.enabled && it.id == key }
        require(id.matches(validId))
        if (permanent) {
            require(access == "download" && s.type == "自定义")
            return request(s, "download/$id", emptyMap())
        }
        return when (s.type) {
            "Jellyfin" -> request(s, "Audio/$id/stream", mapOf("Static" to "true"))
            "OpenSubsonic" -> request(s, "rest/stream.view", mapOf("id" to id))
            else -> request(s, "stream/$id", emptyMap())
        }
    }

    fun download(song: Song, dest: android.net.Uri, progress: (Long, Long) -> Unit) {
        val request = resolve(song.uri.toHttpUrl(), true)
        http.newCall(request).execute().use { reply ->
            check(reply.isSuccessful)
            val body = requireNotNull(reply.body)
            val type = body.contentType()?.type
            require(type == "audio" || body.contentType()?.subtype == "octet-stream")
            requireNotNull(app.contentResolver.openOutputStream(dest, "wt")).use { output ->
                body.byteStream().use { src ->
                    val buf = ByteArray(65536)
                    var read = 0L
                    while (true) {
                        val n = src.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        read += n
                        progress(read, body.contentLength())
                    }
                    check(read > 0 && (body.contentLength() < 0 || read == body.contentLength()))
                }
            }
        }
    }

    fun search(s: Origin, q: String): List<Song> {
        val req =
            when (s.type) {
                "Jellyfin" ->
                    request(
                        s,
                        "Items",
                        mapOf(
                            "Recursive" to "true",
                            "IncludeItemTypes" to "Audio",
                            "SearchTerm" to q,
                            "Limit" to "100",
                            "Fields" to "MediaSources",
                        ),
                    )
                "OpenSubsonic" ->
                    request(s, "rest/search3.view", mapOf("query" to q, "songCount" to "100"))
                else -> request(s, "search", mapOf("q" to q))
            }
        val data =
            http.newBuilder().callTimeout(15, TimeUnit.SECONDS).build().newCall(req).execute().use {
                check(it.isSuccessful)
                JSONObject(
                    requireNotNull(it.body)
                        .byteStream()
                        .limited(2 * 1024 * 1024)
                        .toString(Charsets.UTF_8)
                )
            }
        return parse(s, data)
    }

    fun parse(s: Origin, data: JSONObject): List<Song> {
        val jelly = s.type == "Jellyfin"
        val songs =
            when (s.type) {
                "Jellyfin" -> data.getJSONArray("Items")
                "OpenSubsonic" ->
                    data.getJSONObject("subsonic-response").run {
                        require(getString("status") == "ok")
                        optJSONObject("searchResult3")?.optJSONArray("song") ?: JSONArray()
                    }
                else -> data.getJSONArray("songs")
            }
        return buildList {
            for (i in 0 until minOf(100, songs.length())) {
                val o = songs.optJSONObject(i) ?: continue
                val id = o.optString(if (jelly) "Id" else "id")
                val title = o.optString(if (jelly) "Name" else "title")
                if (!id.matches(validId) || title.isBlank()) continue
                val mode =
                    if (s.type == "自定义" && o.optBoolean("download", false)) "download" else "stream"
                val dur =
                    when (s.type) {
                        "Jellyfin" -> o.optLong("RunTimeTicks") / 10000
                        "OpenSubsonic" -> o.optLong("duration") * 1000
                        else -> o.optLong("durationMs")
                    }
                add(
                    Song(
                        "https://sources.invalid/${s.id}/$mode/$id",
                        title.take(300),
                        (if (jelly) o.optJSONArray("Artists")?.optString(0).orEmpty()
                            else o.optString("artist"))
                            .take(300),
                        o.optString(if (jelly) "Album" else "album").take(300),
                        s.name,
                        dur.coerceAtLeast(0),
                        lyrics = o.optString("lyrics").take(64000),
                        quality =
                            if (jelly)
                                (o.optJSONArray("MediaSources")?.optJSONObject(0)?.optInt("Bitrate")
                                    ?: 0) / 1000
                            else o.optInt("bitRate"),
                        origin = s.id,
                    )
                )
            }
        }
    }
}
