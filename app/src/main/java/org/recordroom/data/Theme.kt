package org.recordroom.data

import org.json.*
import org.recordroom.sources.*

val components =
    listOf(
        "封面",
        "黑胶",
        "CD",
        "磁带",
        "歌名",
        "歌手",
        "专辑",
        "歌词",
        "时间",
        "播放",
        "上一首",
        "下一首",
        "进度",
        "音量",
        "频谱",
        "文字",
        "圆形",
    )
val motions = listOf("静止", "旋转", "呼吸", "平移", "淡入淡出", "变色")

data class Layer(
    val kind: String,
    val x: Float = .5f,
    val y: Float = .5f,
    val size: Float = .4f,
    val lock: Boolean = false,
    val text: String = "",
    val motion: String = "静止",
) {
    init {
        require(
            kind in components &&
                x in 0f..1f &&
                y in 0f..1f &&
                size in .1f..1f &&
                text.length <= 80 &&
                motion in motions
        )
    }

    fun json() =
        JSONObject()
            .put("kind", kind)
            .put("x", x)
            .put("y", y)
            .put("size", size)
            .put("lock", lock)
            .put("text", text)
            .put("motion", motion)
}

val initial =
    listOf(Layer("封面", .5f, .38f, .63f), Layer("歌名", .5f, .80f, .76f), Layer("歌手", .5f, .91f, .62f))

fun List<Layer>.layoutJson() = JSONArray(map { it.json() }).toString()

fun parseLayers(raw: String): List<Layer> {
    val a = JSONArray(raw)
    require(a.length() in 1..24)
    val items =
        List(a.length()) { i ->
            a.getJSONObject(i).run {
                Layer(
                    getString("kind"),
                    getDouble("x").toFloat(),
                    getDouble("y").toFloat(),
                    getDouble("size").toFloat(),
                    optBoolean("lock"),
                    optString("text"),
                    optString("motion", "静止"),
                )
            }
        }
    require(items.count { it.kind == "频谱" } <= 1)
    return items
}

val numericTheme =
    mapOf(
        "color" to Int.MIN_VALUE..Int.MAX_VALUE,
        "radius" to 0..48,
        "blur" to 0..64,
        "spin" to 25..200,
        "tint" to 0..60,
        "lyricSize" to 14..36,
        "offset" to -10000..10000,
        "gain" to 25..500,
        "coverSize" to 50..100,
        "controlSize" to 55..95,
        "fontSize" to 80..125,
        "skin" to Int.MIN_VALUE..Int.MAX_VALUE,
    )
val themeFlags = setOf("motion", "extract", "centerLyrics", "customLayout")
val styleNames = listOf("大封面", "黑胶唱片", "复古磁带", "CD 光盘", "随身听", "沉浸歌词", "音乐可视化", "极简")
val enumTheme =
    mapOf(
        "theme" to listOf("跟随系统", "浅色", "深色"),
        "style" to styleNames,
        "visual" to listOf("环形", "柱状", "波形"),
        "font" to listOf("系统", "衬线", "等宽"),
    )
val themeKeys = numericTheme.keys + themeFlags + enumTheme.keys + "layout"

fun validateSetting(k: String, v: String) {
    when (k) {
        in numericTheme -> {
            val i = v.toInt()
            require(i in numericTheme.getValue(k))
            if (k == "color" || k == "skin") require(i ushr 24 == 255)
        }
        in themeFlags -> require(v.toBooleanStrictOrNull() != null)
        in enumTheme -> require(v in enumTheme.getValue(k))
        "layout" -> parseLayers(v)
        "sources" -> origins(v)
    }
}

fun exportTheme(l: Library) =
    JSONObject()
        .put("version", 1)
        .put("theme", JSONObject(l.prefs.filterKeys { it in themeKeys }))
        .toString(2)

fun readTheme(data: String): Map<String, String> {
    val j = JSONObject(data)
    require(j.getInt("version") == 1 && j.length() == 2)
    val t = j.getJSONObject("theme")
    return t.keys().asSequence().associateWith { key ->
        require(key in themeKeys)
        t.getString(key).also { validateSetting(key, it) }
    }
}
