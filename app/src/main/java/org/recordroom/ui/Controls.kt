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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import org.recordroom.*
import org.recordroom.core.*
import org.recordroom.data.*
import org.recordroom.playback.*

@Composable
fun Controls(s: Song) {
    val m = vm
    val n = nav
    val playing = m.now.playing || m.now.buffering
    var seeking by remember(s.uri) { mutableStateOf<Float?>(null) }
    val d = m.duration
    val p = seeking?.let { (it * d).toLong() } ?: m.position
    Column(Modifier.fillMaxWidth().padding(horizontal = 26.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                val l = lib
                val kinds =
                    if (style(l) == "大封面" && l.flag("customLayout"))
                        parseLayers(l.pref("layout", initial.layoutJson())).map { it.kind }
                    else emptyList()
                if ("歌名" !in kinds) Line(s.title, size = 24, bold = true)
                if ("歌手" !in kinds || s.artist.isBlank()) Line(s.subtitle, size = 15, color = faint)
            }
            Action(Mark.Heart, if (s.star) accent else ink, 26, s.star) { m.star(s) }
            Action(Mark.More) { n.menu(s) }
        }
        Slider(
            seeking ?: if (d > 0) (p.toFloat() / d).coerceIn(0f, 1f) else 0f,
            { seeking = it },
            colors = SliderDefaults.colors(inactiveTrackColor = ink.copy(.12f)),
            enabled = d > 0,
            onValueChangeFinished = {
                seeking?.let { m.controller?.seekTo((it * d).toLong()) }
                seeking = null
            },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Line(clockText(p), size = 12, color = faint, family = mono)
            if (m.now.buffering) Line("缓冲中", size = 12, color = faint)
            Line(clockText(d), size = 12, color = faint, family = mono)
        }
        Row(
            Modifier.fillMaxWidth().padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Action(Mark.Prev, sz = 34) { m.step(-1) }
            Box(
                Modifier.size(lib.number("controlSize", 74).dp)
                    .clip(CircleShape)
                    .background(ink)
                    .clickable { m.toggle() },
                contentAlignment = Alignment.Center,
            ) {
                Glyph(if (playing) Mark.Pause else Mark.Play, 37, paper)
            }
            Action(Mark.Next, sz = 34) { m.step(1) }
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton({ m.controller?.setOrder((m.now.mode + 1) % 4) }) {
                Text(listOf("顺序", "列表循环", "单曲循环", "随机")[m.now.mode])
            }
            TextButton({ n.sheet = "定时关闭" }) {
                Glyph(Mark.Time, 18)
                Text(if (m.remaining > 0) " " + clockText(m.remaining) else " 定时")
            }
            Action(Mark.Queue) { n.sheet = "播放队列" }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheets(scan: () -> Unit, choose: () -> Unit, tree: () -> Unit) {
    val n = nav
    val m = vm
    val l = lib
    val s = n.song
    val title = n.sheet
    val close: () -> Unit = { n.sheet = "" }
    when (title) {
        "新建歌单" ->
            Prompt(title, label = "歌单名称", close = close) { name ->
                if (name.length > 80) m.tell("名称请限制在 80 字内") else m.app.write { list(name, s?.uri) }
            }
        "删除歌单",
        "从资料库移除" ->
            AlertDialog(
                onDismissRequest = close,
                title = { Text(title) },
                text = { Text("确认移除「${if(title=="删除歌单") n.group else s?.title}」？原始文件将保留。") },
                confirmButton = {
                    TextButton({
                        if (title == "删除歌单") {
                            val name = n.group
                            m.app.write { list(name, delete = true) }
                            n.group = ""
                        } else if (s != null) {
                            m.now.queue.indices
                                .reversed()
                                .filter { m.now.queue[it] == s.uri }
                                .forEach { m.controller?.removeMediaItem(it) }
                            m.app.write { remove(s.uri) }
                            if (m.now.queue.isEmpty()) n.player = false
                        }
                        close()
                    }) {
                        Text("确认移除")
                    }
                },
                dismissButton = { TextButton(close) { Text("取消") } },
            )
        "编辑资料" -> if (s != null) EditSong(s, close)
        else ->
            ModalBottomSheet(
                onDismissRequest = close,
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = paper,
            ) {
                Line(
                    if (title == "曲目操作") s?.title.orEmpty() else title,
                    Modifier.pad().padding(bottom = 14.dp),
                    22,
                    bold = true,
                )
                if (title == "播放队列") Queue(close)
                else
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 18.dp)) {
                        when (title) {
                            "添加音乐" -> {
                                Option("扫描本机音乐", mark = Mark.Wave) {
                                    close()
                                    scan()
                                }
                                Option("选择音频文件", mark = Mark.Browse) {
                                    close()
                                    choose()
                                }
                                Option("添加文件夹", mark = Mark.Folder) {
                                    close()
                                    tree()
                                }
                            }
                            "曲目操作" ->
                                if (s != null) {
                                    Option(if (s.star) "取消收藏" else "收藏", mark = Mark.Heart) {
                                        m.star(s)
                                        close()
                                    }
                                    Option("添加到歌单", mark = Mark.List) { n.sheet = "添加到歌单" }
                                    Option("下一首播放", mark = Mark.Next) {
                                        m.enqueue(s, true)
                                        close()
                                    }
                                    Option("加入队列", mark = Mark.Queue) {
                                        m.enqueue(s, false)
                                        close()
                                    }
                                    Option("歌词管理", mark = Mark.Browse) { n.sheet = "歌词管理" }
                                    if (s.origin.isNotEmpty() && "/download/" in s.uri)
                                        DownloadSong(s)
                                    Option("编辑资料", s.subtitle, Mark.Settings) { n.sheet = "编辑资料" }
                                    if (
                                        n.tab == 1 &&
                                            n.group != "" &&
                                            l.lists[n.group]?.contains(s.uri) == true
                                    )
                                        Option("移出当前歌单") {
                                            val name = n.group
                                            m.app.write { list(name, s.uri, true) }
                                            close()
                                        }
                                    Option("从资料库移除", mark = Mark.Close) { n.sheet = "从资料库移除" }
                                }
                            "添加到歌单" -> {
                                Option("新建歌单", mark = Mark.Plus) { n.sheet = "新建歌单" }
                                l.lists.keys.forEach { name ->
                                    Option(name, mark = Mark.List) {
                                        m.app.write { list(name, s?.uri) }
                                        close()
                                    }
                                }
                            }
                            "定时关闭" -> Timer(close)
                            "切换样式" ->
                                styles.forEach { name ->
                                    Option(
                                        name,
                                        mark = if (style(l) == name) Mark.Check else null,
                                    ) {
                                        m.pref("style", name)
                                        close()
                                    }
                                }
                            "歌词管理" -> if (s != null) LyricTools(s, close)
                        }
                    }
            }
    }
}

@Composable
fun EditSong(s: Song, close: () -> Unit) {
    val m = vm
    var name by rememberSaveableText(s.title)
    var artist by rememberSaveableText(s.artist)
    var album by rememberSaveableText(s.album)
    AlertDialog(
        onDismissRequest = close,
        title = { Text("编辑资料") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("仅修改资料库，保留原文件。")
                OutlinedTextField(name, { name = it }, label = { Text("歌名") }, singleLine = true)
                OutlinedTextField(
                    artist,
                    { artist = it },
                    label = { Text("歌手") },
                    singleLine = true,
                )
                OutlinedTextField(album, { album = it }, label = { Text("专辑") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(
                {
                    m.app.write {
                        update(
                            s.uri,
                            "title" to name.trim(),
                            "artist" to artist,
                            "album" to album,
                            "edited" to true,
                        )
                    }
                    close()
                },
                enabled = name.isNotBlank(),
            ) {
                Text("保存")
            }
        },
    )
}

@Composable
fun Queue(close: () -> Unit) {
    val m = vm
    val l = lib
    val n = nav
    Row(
        Modifier.pad().fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Line("共 ${m.now.queue.size} 首")
        TextButton({
            m.controller?.clearMediaItems()
            n.player = false
            close()
        }) {
            Text("清空队列")
        }
    }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp)) {
        itemsIndexed(m.now.queue) { i, id ->
            Row(
                Modifier.fillMaxWidth()
                    .clickable {
                        m.controller?.run {
                            seekToDefaultPosition(i)
                            prepare()
                            play()
                        }
                        close()
                    }
                    .pad(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Line(
                    l.byId[id]?.title ?: "已失效",
                    Modifier.weight(1f),
                    16,
                    if (i == m.now.index) accent else ink,
                )
                if (i > 0) Action(Mark.Up) { m.controller?.moveMediaItem(i, i - 1) }
                Action(Mark.Close) {
                    if (m.now.queue.size == 1) {
                        n.player = false
                        close()
                    }
                    m.controller?.removeMediaItem(i)
                }
            }
        }
    }
}

@Composable
fun Timer(close: () -> Unit) {
    val m = vm
    val context = LocalContext.current
    var mins by rememberSaveableText("30")
    fun set(time: Long, end: Boolean = false) {
        m.audio?.run {
            deadline = time
            endOfTrack = end
        }
        m.tick()
        close()
    }
    Row(Modifier.pad(), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            mins,
            { mins = it.filter(Char::isDigit).take(4) },
            Modifier.weight(1f),
            label = { Text("分钟") },
            singleLine = true,
        )
        TextButton(
            { set(System.currentTimeMillis() + mins.toLong() * 60000) },
            enabled = (mins.toIntOrNull() ?: 0) > 0,
        ) {
            Text("开始倒计时")
        }
    }
    Option("在指定时间停止", mark = Mark.Time) {
        val now = java.util.Calendar.getInstance()
        android.app
            .TimePickerDialog(
                context,
                { _, h, min ->
                    now.set(java.util.Calendar.HOUR_OF_DAY, h)
                    now.set(java.util.Calendar.MINUTE, min)
                    now.set(java.util.Calendar.SECOND, 0)
                    if (now.timeInMillis <= System.currentTimeMillis())
                        now.add(java.util.Calendar.DATE, 1)
                    set(now.timeInMillis)
                },
                now.get(java.util.Calendar.HOUR_OF_DAY),
                now.get(java.util.Calendar.MINUTE),
                true,
            )
            .show()
    }
    Option("本曲结束时停止", mark = Mark.Pause) { set(0, true) }
    Option(
        "取消定时",
        if (m.remaining > 0) clockText(m.remaining)
        else if (m.audio?.endOfTrack == true) "本曲结束时停止" else "",
        Mark.Close,
    ) {
        set(0)
    }
}
