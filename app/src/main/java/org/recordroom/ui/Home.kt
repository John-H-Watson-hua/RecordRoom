package org.recordroom.ui

import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import java.time.LocalDate
import kotlin.random.Random
import kotlinx.coroutines.*
import org.recordroom.*
import org.recordroom.core.*
import org.recordroom.data.*
import org.recordroom.playback.*

val homeTypes = listOf("资料库", "精选", "个性推荐", "沉浸", "极简", "模块化")
private val modules = listOf("最近播放", "我的收藏", "常听排行", "最近添加", "每日推荐", "相似歌手", "我的歌单")

private fun Library.blocks() =
    pref("blocks" + pref("plan", "布局一"), modules.joinToString(","))
        .split(",")
        .filter { it in modules }
        .distinct()

@Composable
fun HomeSettings() {
    val m = vm
    val l = lib
    Choices(homeTypes, l.pref("home", "资料库")) { m.pref("home", it) }
    if (l.pref("home") == "模块化") {
        val plan = l.pref("plan", "布局一")
        Choices(listOf("布局一", "布局二", "布局三"), plan) { m.pref("plan", it) }
        val enabled = l.blocks()
        fun save(items: List<String>) = m.pref("blocks$plan", items.joinToString(","))
        (enabled + (modules - enabled.toSet())).forEachIndexed { i, b ->
            Row(Modifier.pad().fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Line(b, Modifier.weight(1f))
                if (i in 1 until enabled.size)
                    Action(Mark.Up) {
                        save(enabled.toMutableList().apply { add(i - 1, removeAt(i)) })
                    }
                Switch(b in enabled, { save(if (it) enabled + b else enabled - b) })
            }
        }
        Range("每个模块的歌曲数", "rows$plan", 1, 12, 4)
        TextButton({ save(modules) }, Modifier.pad()) { Text("恢复默认顺序") }
    }
    Text("下次启动生效。推荐和排行仅使用本地播放记录。", Modifier.pad(), color = faint, fontSize = 13.sp)
}

@Composable
fun Home() {
    val m = vm
    val n = nav
    val l = lib
    val mode = l.pref("home")
    val songs = l.songs
    val recent = remember(songs) { songs.filter { it.played > 0 }.sortedByDescending { it.played } }
    val rows =
        when (mode) {
            "精选" -> listOf("我的歌单", "最近播放", "常听排行", "最近添加")
            "个性推荐" -> listOf("每日推荐", "相似歌手", "常听排行")
            "极简" -> listOf("最近播放", "我的歌单")
            else -> l.blocks()
        }
    val count =
        if (mode == "模块化") l.number("rows" + l.pref("plan", "布局一"), 4).coerceIn(1, 12) else 4
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 22.dp)) {
        item {
            Row(Modifier.fillMaxWidth().pad(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton({ n.open(2) }) {
                    Glyph(Mark.Search, 20)
                    Text(" 搜索音乐")
                }
                TextButton({ n.category = "歌曲" }) {
                    Text("全部歌曲")
                    Glyph(Mark.Forward, 16)
                }
            }
        }
        if (mode == "精选") item { Featured(recent.firstOrNull() ?: songs.first(), songs) }
        if (mode == "个性推荐")
            item {
                Option("私人电台", "按本地播放次数加权，随机选取 30 首", Mark.Wave) {
                    m.play(
                        songs
                            .sortedByDescending {
                                Random.nextDouble() * (1 + kotlin.math.ln(1.0 + it.plays))
                            }
                            .take(30)
                    )
                }
            }
        rows.forEach { row ->
            if (row == "我的歌单") item { Option(row, "${l.lists.size} 个歌单", Mark.List) { n.open(1) } }
            else {
                val subset =
                    when (row) {
                        "最近播放" -> recent
                        "我的收藏" -> songs.filter { it.star }
                        "常听排行" -> recent.sortedByDescending { it.plays }
                        "每日推荐" -> songs.shuffled(Random(LocalDate.now().toEpochDay()))
                        "相似歌手" ->
                            songs.filter {
                                it.artist.isNotBlank() &&
                                    it.artist == recent.firstOrNull()?.artist &&
                                    it != recent.firstOrNull()
                            }
                        else -> songs
                    }.take(count)
                if (subset.isNotEmpty()) {
                    item {
                        Line(
                            row,
                            Modifier.pad().padding(top = 19.dp, bottom = 8.dp),
                            20,
                            bold = true,
                        )
                    }
                    itemsIndexed(subset) { i, s ->
                        Track(s) {
                            m.play(subset, i)
                            n.player = true
                        }
                    }
                }
            }
        }
    }
}
