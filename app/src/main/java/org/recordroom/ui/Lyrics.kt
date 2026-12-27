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
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import org.recordroom.*
import org.recordroom.core.*
import org.recordroom.data.*
import org.recordroom.playback.*

@Composable
fun LyricTools(s: Song, close: () -> Unit) {
    val m = vm
    val scope = rememberCoroutineScope()
    var edit by remember { mutableStateOf(false) }
    fun save(value: String) {
        m.app.write { update(s.uri, "lyrics" to value) }
    }
    val load =
        rememberLauncherForActivityResult(OpenDocument()) { uri ->
            if (uri != null)
                scope.launch {
                    runCatching { withContext(Dispatchers.IO) { m.app.scanner.readText(uri) } }
                        .onSuccess {
                            save(it)
                            close()
                        }
                        .onFailure { m.tell("歌词读取失败，请选择 512 KB 内的 UTF-8 文本") }
                }
        }
    val export =
        rememberLauncherForActivityResult(CreateDocument("text/plain")) { uri ->
            if (uri != null)
                scope.launch {
                    runCatching {
                            withContext(Dispatchers.IO) {
                                requireNotNull(m.app.contentResolver.openOutputStream(uri)).use {
                                    it.write(s.lyrics.toByteArray())
                                }
                            }
                        }
                        .onSuccess { m.tell("歌词已导出") }
                        .onFailure { m.tell("导出失败") }
                    close()
                }
        }
    Option("导入 LRC 或文本", mark = Mark.Browse) { load.launch(arrayOf("*/*")) }
    Option("编辑歌词与时间轴", "支持 [分:秒.百分秒] 和逐字时间标签", Mark.Settings) { edit = true }
    if (s.lyrics.isNotBlank())
        Option("导出歌词", mark = Mark.Folder) { export.launch(s.title + ".lrc") }
    if (edit)
        Prompt("编辑歌词", s.lyrics, "UTF-8 / LRC", true, { edit = false }) {
            save(it)
            close()
        }
}

@Composable
fun Lyrics(s: Song) {
    val m = vm
    val n = nav
    val l = lib
    val lines = remember(s.lyrics) { lyricsOf(s.lyrics) }
    val time = m.position + l.number("offset", 0)
    val index = lines.indexOfLast { it.time >= 0 && it.time <= time }
    if (lines.isEmpty()) {
        TextButton({
            n.song = s
            n.sheet = "歌词管理"
        }) {
            Text("添加歌词")
        }
        return
    }
    val state = rememberLazyListState()
    val size = l.number("lyricSize", 24)
    LaunchedEffect(index) {
        if (index >= 0 && !state.isScrollInProgress) {
            val offset = -state.layoutInfo.viewportSize.height / 3
            if (l.flag("motion", true)) state.animateScrollToItem(index, offset)
            else state.scrollToItem(index, offset)
        }
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        state,
        contentPadding = PaddingValues(horizontal = 28.dp, vertical = 60.dp),
        verticalArrangement = Arrangement.spacedBy(21.dp),
    ) {
        itemsIndexed(lines) { i, line ->
            val focus = index == i
            val color = if (focus) ink else if (line.time < 0) ink else faint
            val high = accent
            val text = buildAnnotatedString {
                if (!focus || line.words.isEmpty()) append(line.value)
                else
                    line.words.forEach { word ->
                        withStyle(SpanStyle(color = if (time >= word.time) high else faint)) {
                            append(word.value)
                        }
                    }
            }
            Text(
                text,
                Modifier.fillMaxWidth().clickable(enabled = line.time >= 0) {
                    m.controller?.seekTo((line.time - l.number("offset", 0)).coerceAtLeast(0))
                },
                fontSize = (if (focus) size + 4 else size).sp,
                color = color,
                fontWeight = if (focus) Heavy else FontWeight.Medium,
                textAlign = if (l.flag("centerLyrics")) TextAlign.Center else TextAlign.Start,
            )
        }
    }
}
