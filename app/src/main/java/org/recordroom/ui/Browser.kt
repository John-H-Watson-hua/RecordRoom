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
import kotlinx.coroutines.*
import org.recordroom.*
import org.recordroom.core.*
import org.recordroom.data.*
import org.recordroom.playback.*

@Composable
fun Browser() {
    val m = vm
    val l = lib
    val n = nav
    val categories = listOf("歌曲", "收藏", "最近播放", "专辑", "歌手", "文件夹", "重复项")
    val c = n.category
    val group = n.group
    val source = l.songs
    val tab = n.tab
    val q = n.query
    fun groupOf(s: Song) =
        when (c) {
            "歌手" -> s.artist
            "专辑" -> s.album
            "文件夹" -> s.folder
            else -> ""
        }.ifBlank { "未分类" }
    val inGroups = tab == 0 && c in listOf("专辑", "歌手", "文件夹")
    val listHome = tab == 1 && group == ""
    val found by
        produceState(emptyList<Song>(), source, q) {
            value =
                withContext(Dispatchers.Default) {
                    if (q.isBlank()) source else source.filter { it.matches(q) }
                }
        }
    val subset =
        remember(l, tab, c, group, found) {
            when {
                tab == 2 -> found
                tab == 1 -> l.lists[group].orEmpty().mapNotNull { l.byId[it] }
                c == "收藏" -> source.filter { it.star }
                c == "最近播放" -> source.filter { it.played > 0 }.sortedByDescending { it.played }
                c == "重复项" -> groupsOfSongs(source).filter { it.size > 1 }.flatten()
                inGroups -> source.filter { groupOf(it) == group }
                else -> source
            }
        }
    Column {
        if (tab == 2)
            OutlinedTextField(
                q,
                { n.query = it },
                Modifier.fillMaxWidth().pad().padding(bottom = 12.dp),
                placeholder = { Text("歌曲、歌手、专辑或歌词") },
                leadingIcon = { Glyph(Mark.Search) },
                singleLine = true,
                trailingIcon = { if (q != "") Action(Mark.Close) { n.query = "" } },
                shape = RoundedCornerShape(18.dp),
            )
        if (tab == 2) OnlineSearch(q, found)
        if (tab == 0 && group == "") Choices(categories, c) { n.category = it }
        key(c, group, tab) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                when {
                    listHome -> {
                        item {
                            Option("新建歌单", mark = Mark.Plus) {
                                n.song = null
                                n.sheet = "新建歌单"
                            }
                        }
                        items(l.lists.keys.toList()) { name ->
                            Option(name, "${l.lists[name]?.size} 首", Mark.List) { n.group = name }
                        }
                    }
                    inGroups && group == "" -> {
                        val groups = source.groupBy { groupOf(it) }
                        items(groups.keys.toList()) { name ->
                            Option(
                                name,
                                "${groups[name]?.size} 首",
                                if (c == "文件夹") Mark.Folder else Mark.List,
                            ) {
                                n.group = name
                            }
                        }
                    }
                    else -> {
                        if (tab == 0 && c == "歌曲") {
                            val last = source.maxByOrNull { it.played }
                            if (last != null) item { Featured(last, subset) }
                        }
                        item {
                            Row(
                                Modifier.pad().fillMaxWidth().heightIn(min = 60.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Line("共 ${subset.size} 首", Modifier.weight(1f), 14, faint)
                                if (tab == 1) TextButton({ n.sheet = "删除歌单" }) { Text("删除歌单") }
                                if (subset.isNotEmpty())
                                    TextButton({ m.play(subset) }) {
                                        Glyph(Mark.Play, 16)
                                        Text(" 播放全部")
                                    }
                            }
                        }
                        itemsIndexed(subset, key = { _, s -> s.uri }) { i, s ->
                            Track(s) {
                                m.play(subset, i)
                                n.player = true
                            }
                        }
                        if (subset.isEmpty())
                            item {
                                Text(
                                    if (tab == 1) "在曲目的更多菜单中添加歌曲" else "这里还没有歌曲",
                                    Modifier.pad(),
                                    color = faint,
                                )
                            }
                    }
                }
            }
        }
    }
}

@Composable
fun Track(s: Song, click: () -> Unit) {
    val n = nav
    val m = vm
    Row(
        Modifier.fillMaxWidth()
            .clickable(onClick = click)
            .padding(start = 21.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(s, Modifier.size(54.dp).clip(RoundedCornerShape(11.dp)))
        Column(
            Modifier.weight(1f).padding(horizontal = 13.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Line(s.title, size = 16, color = if (m.now.id == s.uri) accent else ink, bold = true)
            Line(s.subtitle, size = 13, color = faint)
        }
        if (s.star) Glyph(Mark.Heart, 16, accent, true)
        Action(Mark.More, faint) { n.menu(s) }
    }
}

@Composable
fun Featured(s: Song, songs: List<Song>) {
    val m = vm
    val n = nav
    Box(
        Modifier.fillMaxWidth()
            .pad()
            .padding(top = 18.dp)
            .height(190.dp)
            .clip(RoundedCornerShape(23.dp))
            .background(Color(0xff292528))
            .clickable {
                m.play(songs, songs.indexOf(s))
                n.player = true
            }
    ) {
        Cover(
            s,
            Modifier.align(Alignment.CenterEnd)
                .size(190.dp)
                .rotate(9f)
                .clip(RoundedCornerShape(8.dp)),
        )
        Box(
            Modifier.matchParentSize()
                .background(
                    Brush.horizontalGradient(
                        listOf(Color(0xff211f20), Color(0xeb211f20), Color.Transparent)
                    )
                )
        )
        Column(Modifier.padding(20.dp).fillMaxWidth(.67f)) {
            Line(
                if (s.played > 0) "上次播放" else "最近添加",
                size = 13,
                color = Color(0xffffb28a),
                bold = true,
            )
            Spacer(Modifier.weight(1f))
            Line(s.title, size = 23, color = Color.White, bold = true)
            Line(s.subtitle, size = 13, color = Color.White.copy(.7f))
            Spacer(Modifier.height(12.dp))
            Glyph(Mark.Play, 25, Color.White)
        }
    }
}
