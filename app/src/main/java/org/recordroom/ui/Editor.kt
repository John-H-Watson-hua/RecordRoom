package org.recordroom.ui

import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.round
import kotlinx.coroutines.*
import org.json.*
import org.recordroom.*
import org.recordroom.core.*
import org.recordroom.data.*
import org.recordroom.playback.*

@Composable
fun Stage(
    items: List<Layer>,
    s: Song?,
    selected: Int = -1,
    grid: Boolean = false,
    pick: (Int) -> Unit = {},
    onStart: () -> Unit = {},
    drag: (Int, Layer) -> Unit = { _, _ -> },
) {
    val m = vm
    val edit = selected >= 0
    val motion = lib.flag("motion", true)
    val current by rememberUpdatedState(items)
    val high = accent
    BoxWithConstraints(Modifier.aspectRatio(1f).clipToBounds()) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val length = minOf(maxWidth, maxHeight)
        if (edit && grid)
            Canvas(Modifier.fillMaxSize()) {
                for (i in 1..19) {
                    val tint = high.copy(if (i == 10) .5f else .095f)
                    drawLine(tint, Offset(w * i / 20, 0f), Offset(w * i / 20, h))
                    drawLine(tint, Offset(0f, h * i / 20), Offset(w, h * i / 20))
                }
            }
        items.forEachIndexed { i, a ->
            key(i, a.kind) {
                val d = length * a.size
                val tall =
                    when (a.kind) {
                        "歌名",
                        "歌手",
                        "专辑",
                        "时间",
                        "歌词",
                        "文字",
                        "进度",
                        "音量" -> 48.dp
                        else -> d
                    }
                val angle = if (a.motion != "静止" && motion) rotation(true) else 0f
                val phase = kotlin.math.sin(angle * Math.PI / 180).toFloat()
                val color =
                    if (a.motion == "变色")
                        androidx.compose.ui.graphics.lerp(ink, accent, (phase + 1) / 2)
                    else ink
                val editModifier =
                    if (!edit) Modifier
                    else
                        Modifier.border(
                                if (i == selected) 2.dp else 1.dp,
                                if (i == selected) accent else ink.copy(.25f),
                            )
                            .clickable { pick(i) }
                            .pointerInput(i, grid, w, h, a.lock) {
                                var pos = Offset.Zero
                                detectDragGestures(
                                    onDragStart = {
                                        pick(i)
                                        if (!a.lock) {
                                            onStart()
                                            val e = current[i]
                                            pos = Offset(e.x, e.y)
                                        }
                                    }
                                ) { change, delta ->
                                    change.consume()
                                    if (!a.lock) {
                                        pos += Offset(delta.x / w, delta.y / h)
                                        fun snap(v: Float) =
                                            (if (grid) round(v * 20) / 20 else v).coerceIn(0f, 1f)
                                        drag(i, current[i].copy(x = snap(pos.x), y = snap(pos.y)))
                                    }
                                }
                            }
                Box(
                    Modifier.offset(maxWidth * a.x - d / 2, maxHeight * a.y - tall / 2)
                        .size(d, tall)
                        .then(editModifier)
                        .graphicsLayer {
                            when (a.motion) {
                                "旋转" -> rotationZ = angle
                                "呼吸" -> {
                                    scaleX = 1 + .09f * phase
                                    scaleY = scaleX
                                }
                                "平移" -> translationX = phase * 20.dp.toPx()
                                "淡入淡出" -> alpha = .65f + phase * .35f
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    when (a.kind) {
                        "封面" ->
                            if (s != null)
                                Cover(s, Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)))
                            else Sleeve(Modifier.fillMaxSize())
                        "黑胶",
                        "CD" ->
                            if (s != null) Disc(s, a.kind == "CD", motion, Modifier.fillMaxSize())
                            else
                                Canvas(Modifier.fillMaxSize()) {
                                    record(center, size.width / 2, high)
                                }
                        "磁带" ->
                            if (s != null) Tape(s, false, motion, Modifier.fillMaxSize())
                            else Line("磁带")
                        "频谱" ->
                            if (s != null && !edit) Visualizer(s, Modifier.fillMaxSize())
                            else Glyph(Mark.Wave, 30, color)
                        "圆形" -> Box(Modifier.fillMaxSize().background(high.copy(.45f), CircleShape))
                        "播放",
                        "上一首",
                        "下一首" -> {
                            val icon =
                                when (a.kind) {
                                    "播放" -> if (m.now.playing) Mark.Pause else Mark.Play
                                    "上一首" -> Mark.Prev
                                    else -> Mark.Next
                                }
                            Box(
                                Modifier.fillMaxSize().clickable(enabled = !edit) {
                                    if (a.kind == "播放") m.toggle()
                                    else m.step(if (a.kind == "上一首") -1 else 1)
                                },
                                contentAlignment = Alignment.Center,
                            ) {
                                Glyph(icon, d.value.toInt().coerceIn(18, 86), color)
                            }
                        }
                        "音量" -> {
                            val audio =
                                m.app.getSystemService(android.media.AudioManager::class.java)
                            var volume by remember {
                                mutableFloatStateOf(audio.getStreamVolume(3).toFloat())
                            }
                            Slider(
                                volume,
                                {
                                    volume = it
                                    audio.setStreamVolume(3, it.toInt(), 0)
                                },
                                enabled = !edit,
                                valueRange = 0f..audio.getStreamMaxVolume(3).toFloat(),
                            )
                        }
                        "进度" ->
                            Slider(
                                if (m.duration > 0)
                                    (m.position.toFloat() / m.duration).coerceIn(0f, 1f)
                                else 0f,
                                { m.controller?.seekTo((it * m.duration).toLong()) },
                                enabled = !edit && m.duration > 0,
                            )
                        else -> {
                            val value =
                                when (a.kind) {
                                    "文字" -> a.text
                                    "歌名" -> s?.title
                                    "歌手" -> s?.artist
                                    "专辑" -> s?.album
                                    "时间" -> clockText(m.position)
                                    "歌词" ->
                                        remember(s?.lyrics) { lyricsOf(s?.lyrics.orEmpty()) }
                                            .lastOrNull { it.time <= m.position }
                                            ?.value
                                    else -> null
                                }.orEmpty()
                            Line(
                                value.ifBlank { if (edit) a.kind else "" },
                                size = (11 + a.size * 16).toInt(),
                                color = color,
                                bold = a.kind == "歌名",
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun Editor(close: () -> Unit) {
    val m = vm
    val l = lib
    val past = remember {
        runCatching {
                val a = JSONArray(l.pref("layoutHistory", "[]"))
                List(a.length()) { parseLayers(a.getJSONArray(it).toString()) }
            }
            .getOrDefault(emptyList())
    }
    var items by remember { mutableStateOf(parseLayers(l.pref("layout", initial.layoutJson()))) }
    val undo = remember { mutableStateListOf<List<Layer>>() }
    val redo = remember { mutableStateListOf<List<Layer>>() }
    var index by remember { mutableIntStateOf(0) }
    var grid by remember { mutableStateOf(true) }
    var adding by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf(false) }
    val selected = items[index.coerceIn(items.indices)]
    fun before() {
        if (undo.size > 50) undo.removeAt(0)
        undo.add(items)
        redo.clear()
    }
    fun change(v: List<Layer>, i: Int = index) {
        items = v
        index = i.coerceIn(items.indices)
    }
    fun update(i: Int, a: Layer) {
        change(items.toMutableList().apply { set(i, a) }, i)
    }
    fun add(a: Layer) {
        if (items.size >= 24 || (a.kind == "频谱" && items.any { it.kind == "频谱" })) return
        before()
        change(items + a, items.size)
    }
    Dialog(close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    TextButton(close) { Text("取消") }
                    TextButton(
                        {
                            redo.add(items)
                            change(undo.removeAt(undo.lastIndex))
                        },
                        enabled = undo.isNotEmpty(),
                    ) {
                        Text("撤销")
                    }
                    TextButton(
                        {
                            undo.add(items)
                            change(redo.removeAt(redo.lastIndex))
                        },
                        enabled = redo.isNotEmpty(),
                    ) {
                        Text("重做")
                    }
                    Button({
                        val history =
                            (listOf(parseLayers(l.pref("layout", initial.layoutJson()))) + past)
                                .distinct()
                                .take(8)
                        val saved = items.layoutJson()
                        m.app.write {
                            transaction {
                                put(
                                    "layoutHistory",
                                    JSONArray(history.map { JSONArray(it.layoutJson()) }),
                                )
                                put("layout", saved)
                                put("customLayout", true)
                                put("style", "大封面")
                            }
                        }
                        close()
                    }) {
                        Text("应用")
                    }
                }
                Box(
                    Modifier.weight(1f).fillMaxWidth().background(panel),
                    contentAlignment = Alignment.Center,
                ) {
                    Stage(
                        items,
                        l.byId[m.now.id] ?: l.songs.firstOrNull(),
                        index,
                        grid,
                        { index = it },
                        { before() },
                        { i, a -> update(i, a) },
                    )
                }
                Column(Modifier.heightIn(max = 294.dp).verticalScroll(rememberScrollState())) {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp)
                    ) {
                        TextButton({ adding = true }, enabled = items.size < 24) { Text("＋ 添加") }
                        items.forEachIndexed { i, a ->
                            TextButton({ index = i }) {
                                Line(
                                    "${i+1} ${a.kind}",
                                    color = if (i == index) accent else faint,
                                    bold = i == index,
                                )
                            }
                        }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        TextButton({ grid = !grid }) { Text(if (grid) "吸附开" else "吸附关") }
                        TextButton({
                            before()
                            update(index, selected.copy(lock = !selected.lock))
                        }) {
                            Text(if (selected.lock) "解锁" else "锁定")
                        }
                        TextButton(
                            {
                                before()
                                change(
                                    items.toMutableList().apply { add(removeAt(index)) },
                                    items.lastIndex,
                                )
                            },
                            enabled = !selected.lock,
                        ) {
                            Text("置顶")
                        }
                        TextButton(
                            { add(selected.copy(lock = false)) },
                            enabled = items.size < 24 && selected.kind != "频谱",
                        ) {
                            Text("复制")
                        }
                        TextButton(
                            {
                                before()
                                change(items.toMutableList().apply { removeAt(index) })
                            },
                            enabled = !selected.lock && items.size > 1,
                        ) {
                            Text("删除")
                        }
                        if (selected.kind == "文字")
                            TextButton({ text = true }, enabled = !selected.lock) { Text("改文字") }
                    }
                    var size by remember(index, items) { mutableFloatStateOf(selected.size) }
                    Row(Modifier.pad(), verticalAlignment = Alignment.CenterVertically) {
                        Line("尺寸")
                        Slider(
                            size,
                            { size = it },
                            Modifier.weight(1f),
                            enabled = !selected.lock,
                            valueRange = .1f..1f,
                            onValueChangeFinished = {
                                before()
                                update(index, selected.copy(size = size))
                            },
                        )
                    }
                    if (!selected.lock)
                        Choices(motions, selected.motion) {
                            before()
                            update(index, selected.copy(motion = it))
                        }
                    if (past.isNotEmpty())
                        Choices(past.indices.map { "历史 ${it+1}" }, "") {
                            before()
                            change(past[it.substringAfter(" ").toInt() - 1])
                        }
                }
            }
        }
    }
    if (adding)
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text("添加图层") },
            text = {
                LazyColumn {
                    items(components.filter { k -> k != "频谱" || items.none { it.kind == "频谱" } }) {
                        kind ->
                        Option(kind) {
                            add(
                                Layer(
                                    kind,
                                    size = if (kind == "磁带") .9f else .45f,
                                    text = if (kind == "文字") "文字" else "",
                                )
                            )
                            adding = false
                        }
                    }
                }
            },
            confirmButton = { TextButton({ adding = false }) { Text("关闭") } },
        )
    if (text)
        Prompt("文字", selected.text, "最多 80 字", close = { text = false }) {
            before()
            update(index, selected.copy(text = it.take(80)))
        }
}
