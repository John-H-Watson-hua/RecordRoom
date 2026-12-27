package org.recordroom.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import kotlin.math.*

val ink
    @Composable get() = MaterialTheme.colorScheme.onSurface
val faint
    @Composable get() = ink.copy(alpha = .64f)
val accent
    @Composable get() = MaterialTheme.colorScheme.primary
val paper
    @Composable get() = MaterialTheme.colorScheme.surface
val panel
    @Composable get() = MaterialTheme.colorScheme.surfaceContainer
val Heavy = FontWeight.Bold
val mono = FontFamily.Monospace

fun Modifier.pad() = padding(horizontal = 22.dp)

enum class Mark(val label: String, val path: String, val fill: Boolean = false) {
    Home("资料库", "M4 4V20M9 4V20M14 5L20 19"),
    List(
        "歌单",
        "M3 5H20M3 11H12M3 17H9M17 18V10L21 9M17 18A2.5 2.5 0 1 1 12 18A2.5 2.5 0 1 1 17 18",
    ),
    Search("搜索", "M16.5 9.8A6.8 6.8 0 1 1 2.9 9.8A6.8 6.8 0 1 1 16.5 9.8M15 15L21 21"),
    Plus("添加", "M12 4V20M4 12H20"),
    Settings(
        "设置",
        "M4 7H8M13 7H20M4 17H11M16 17H20M13 7A2.5 2.5 0 1 1 8 7A2.5 2.5 0 1 1 13 7M16 17A2.5 2.5 0 1 1 11 17A2.5 2.5 0 1 1 16 17",
    ),
    Play("播放", "M6 4Q6 2 8 3L21 11Q22.5 12 21 13L8 21Q6 22 6 20Z", true),
    Pause("暂停", "M5 4H10V20H5ZM14 4H19V20H14Z", true),
    Next("下一首", "M3 5Q3 3 5 4L16 11Q17 12 16 13L5 20Q3 21 3 19ZM17.5 4H21V20H17.5Z", true),
    Prev("上一首", "M21 5Q21 3 19 4L8 11Q7 12 8 13L19 20Q21 21 21 19ZM3 4H6.5V20H3Z", true),
    Down("收起", "M5 9L12 16L19 9"),
    Back("返回", "M15 5L8 12L15 19"),
    Forward("打开", "M9 5L16 12L9 19"),
    More("更多", "M6 12H6.2M12 12H12.2M18 12H18.2"),
    Heart("收藏", "M12 20L4 12C-2 5 7 0 12 7C17 0 26 5 20 12Z"),
    Queue("播放队列", "M3 5H21M3 11H12M3 17H12M16 11L21 15L16 19Z"),
    Folder("选择文件夹", "M3 5H10L12 8H21V19H3ZM3 10H21"),
    Browse("选择文件", "M14 3H5V21H19V8L14 3V8H19M9 13H15M9 17H13"),
    Close("移除", "M6 6L18 18M18 6L6 18"),
    Up("上移", "M5 15L12 8L19 15"),
    Check("已选择", "M4 12L10 18L20 6"),
    Wave("音频", "M3 10V14M7.5 6V18M12 3V21M16.5 7V17M21 10V14"),
    Time("定时关闭", "M21 12A9 9 0 1 0 3 12A9 9 0 1 0 21 12M12 7V13L16 15"),
}

@Composable
fun Glyph(
    mark: Mark,
    size: Int = 24,
    color: Color = LocalContentColor.current,
    solid: Boolean = false,
) {
    val line = remember(mark) { PathParser().parsePathString(mark.path).toPath() }
    Canvas(Modifier.size(size.dp).semantics { contentDescription = mark.label }) {
        scale(this.size.width / 24f, pivot = Offset.Zero) {
            drawPath(
                line,
                color,
                style =
                    if (mark.fill || solid) Fill
                    else
                        Stroke(
                            if (mark == Mark.More) 3.2f else 1.95f,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
            )
        }
    }
}

@Composable
fun Action(
    mark: Mark,
    color: Color = ink,
    sz: Int = 24,
    solid: Boolean = false,
    click: () -> Unit,
) {
    IconButton(click) { Glyph(mark, sz, color, solid) }
}

@Composable
fun Line(
    text: String,
    modifier: Modifier = Modifier,
    size: Int = 15,
    color: Color = ink,
    bold: Boolean = false,
    family: FontFamily? = null,
) {
    Text(
        text,
        modifier,
        color,
        size.sp,
        fontFamily = family,
        fontWeight = if (bold) Heavy else FontWeight.Normal,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun Option(title: String, description: String = "", mark: Mark? = null, click: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .clickable(onClick = click)
            .heightIn(min = 54.dp)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (mark != null) Glyph(mark, 22, accent)
        Column(Modifier.weight(1f)) {
            Line(title, size = 16, bold = true)
            if (description.isNotBlank()) Text(description, color = faint, fontSize = 13.sp)
        }
        Glyph(Mark.Forward, 16, faint)
    }
}

@Composable
fun Choices(options: List<String>, selected: String, change: (String) -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { item ->
            val on = item == selected
            Line(
                item,
                Modifier.clip(CircleShape)
                    .background(if (on) ink else panel)
                    .clickable { change(item) }
                    .padding(horizontal = 17.dp, vertical = 9.dp),
                14,
                if (on) paper else ink,
                on,
            )
        }
    }
}

@Composable
fun Prompt(
    title: String,
    initial: String = "",
    label: String = "",
    multi: Boolean = false,
    close: () -> Unit,
    confirm: (String) -> Unit,
) {
    var value by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value,
                { value = it.take(if (multi) 524288 else 512) },
                label = { Text(label) },
                singleLine = !multi,
                minLines = if (multi) 6 else 1,
            )
        },
        confirmButton = {
            TextButton(
                {
                    confirm(value.trim())
                    close()
                },
                enabled = value.isNotBlank() || multi,
            ) {
                Text("保存")
            }
        },
        dismissButton = { TextButton(close) { Text("取消") } },
    )
}

@Composable
fun rememberSaveableText(text: String = "") =
    androidx.compose.runtime.saveable.rememberSaveable(text) { mutableStateOf(text) }

fun DrawScope.record(center: Offset, r: Float, label: Color, angle: Float = 0f) {
    val black = Color(0xff101014)
    drawCircle(black, r, center)
    drawCircle(Color(0xff535155), r * .984f, center, style = Stroke(r * .008f))
    drawCircle(
        Brush.sweepGradient(
            listOf(
                black,
                Color(0xff434347),
                black,
                Color(0xff1d1c20),
                black,
                Color(0xff515156),
                black,
                Color(0xff242428),
                black,
            ),
            center,
        ),
        r * .96f,
        center,
    )
    for (i in 0..72) drawCircle(
        if (i % 13 == 0) Color.Black.copy(.7f) else Color.White.copy(.087f),
        r * (.42f + i * .0074f),
        center,
        style = Stroke(r * if (i % 13 == 0) .008f else .0022f),
    )
    drawCircle(label, r * .368f, center)
    rotate(angle, center) {
        drawArc(
            Color(0xfffee1a8),
            180f,
            180f,
            true,
            center - Offset(r * .36f, r * .36f),
            Size(r * .72f, r * .72f),
        )
        for (i in 0..3) drawLine(
            black,
            center + Offset(-r * .16f, r * (.125f + i * .026f)),
            center + Offset(r * .16f, r * (.125f + i * .026f)),
            r * .009f,
        )
    }
    drawCircle(black, r * .042f, center)
}

@Composable
fun Sleeve(modifier: Modifier, seed: Int = 0) {
    val palette =
        listOf(
            Color(0xffda492d),
            Color(0xff397269),
            Color(0xff425987),
            Color(0xffb45b39),
            Color(0xff503357),
        )
    val base = palette[Math.floorMod(seed, palette.size)]
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val sand = Color(0xfff9e3bc)
        drawRect(base)
        drawCircle(sand, w * .22f, Offset(w * .69f, h * .34f))
        for (i in 0..12) {
            val path =
                Path().apply {
                    moveTo(-.1f * w, (.24f + i * .047f) * h)
                    cubicTo(
                        w * .52f,
                        h * (.18f + i * .047f),
                        w * .49f,
                        h * (1.13f + i * .04f),
                        w * 1.12f,
                        h * (.45f + i * .046f),
                    )
                }
            drawPath(path, Color(0xff211e21), style = Stroke(w * .032f))
        }
        for (i in 0..5) drawRect(
            sand,
            Offset(.075f * w + i * .019f * w, h * .085f),
            Size(w * .009f, h * .051f),
        )
    }
}

@Composable
fun WelcomeArt() {
    BoxWithConstraints(
        Modifier.fillMaxWidth()
            .aspectRatio(1.5f)
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(Color(0xffecdcc4), Color(0xffccb599))))
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            for (i in 0..95) drawLine(
                Color.White.copy(.09f),
                Offset(w * i / 90, 0f),
                Offset(w * (i - 30) / 90, h),
                w * .004f,
            )
            val c = Offset(w * .65f, h * .51f)
            drawCircle(Color.Black.copy(.15f), h * .421f, c + Offset(4f, h * .022f))
            record(c, h * .42f, Color(0xffdf472b), -25f)
        }
        Sleeve(
            Modifier.offset(maxWidth * .078f, maxHeight * .1f).size(maxHeight * .8f).graphicsLayer {
                rotationZ = -7f
                shadowElevation = 12.dp.toPx()
                clip = true
                shape = RoundedCornerShape(2.dp)
            }
        )
    }
}
