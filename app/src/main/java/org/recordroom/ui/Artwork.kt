package org.recordroom.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.LruCache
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.palette.graphics.Palette
import kotlin.math.*
import kotlinx.coroutines.*
import org.recordroom.*
import org.recordroom.core.*
import org.recordroom.data.*
import org.recordroom.playback.*

private data class Art(val bitmap: Bitmap?, val tint: Color)

private val cache =
    object : LruCache<String, Art>(28 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Art) = value.bitmap?.allocationByteCount ?: 16384
    }
@OptIn(ExperimentalCoroutinesApi::class) private val decoder = Dispatchers.IO.limitedParallelism(2)

@Composable
private fun artwork(s: Song): Art {
    val context = LocalContext.current.applicationContext
    val fallback = accent
    val state by
        produceState(cache[s.uri], s.uri) {
            value =
                cache[s.uri]
                    ?: withContext(decoder) {
                        val bmp =
                            runCatching {
                                    if (!s.uri.startsWith("content://")) return@runCatching null
                                    val reader = MediaMetadataRetriever()
                                    val bytes =
                                        try {
                                            reader.setDataSource(context, s.uri.toUri())
                                            reader.embeddedPicture
                                        } finally {
                                            reader.release()
                                        }
                                    if (bytes == null) return@runCatching null
                                    val opts =
                                        BitmapFactory.Options().apply { inJustDecodeBounds = true }
                                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                                    opts.inJustDecodeBounds = false
                                    while (
                                        max(opts.outWidth, opts.outHeight) / opts.inSampleSize >
                                            1080
                                    ) opts.inSampleSize *= 2
                                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                                }
                                .getOrNull()
                        val tone =
                            bmp?.let {
                                Color(
                                    Palette.from(it)
                                        .maximumColorCount(12)
                                        .generate()
                                        .getDominantColor(fallback.toArgb())
                                )
                            } ?: fallback
                        Art(bmp, tone).also { cache.put(s.uri, it) }
                    }
        }
    return state ?: Art(null, fallback)
}

@Composable
fun Cover(s: Song, modifier: Modifier) {
    val bitmap = artwork(s).bitmap
    if (bitmap != null)
        Image(bitmap.asImageBitmap(), null, modifier, contentScale = ContentScale.Crop)
    else Sleeve(modifier, s.album.ifBlank { s.title }.hashCode())
}

val styles = styleNames

fun style(l: Library) = l.pref("style").takeIf { it in styles } ?: styles.first()

@Composable
fun Playing(s: Song) {
    val m = vm
    val l = lib
    val n = nav
    val view = style(l)
    val motion = l.flag("motion", true) && view != "极简"
    val art = artwork(s)
    val color by
        animateColorAsState(
            if (l.flag("extract", true)) art.tint else accent,
            tween(if (motion) 800 else 0),
        )
    val intensity = l.number("tint", 26) / 100f
    val base = paper
    BoxWithConstraints(
        Modifier.fillMaxSize().background(base),
        contentAlignment = Alignment.TopCenter,
    ) {
        if (view != "极简") {
            PictureBackground()
            if (
                art.bitmap != null &&
                    l.number("blur", 32) > 0 &&
                    android.os.Build.VERSION.SDK_INT >= 31
            )
                Image(
                    art.bitmap.asImageBitmap(),
                    null,
                    Modifier.matchParentSize().blur(l.number("blur", 32).dp).alpha(.15f),
                    contentScale = ContentScale.Crop,
                )
            val progress = if (motion && m.now.playing) rotation(true) else 0f
            Box(
                Modifier.matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(color.copy(alpha = intensity), base.copy(alpha = .16f), base)
                        )
                    )
                    .drawBehind {
                        if (motion)
                            drawRect(
                                Brush.radialGradient(
                                    listOf(color.copy(alpha = intensity * .32f), Color.Transparent),
                                    Offset(
                                        size.width *
                                            (.5f + .38f * cos(progress * PI / 180).toFloat()),
                                        size.height * .32f,
                                    ),
                                    size.width * .75f,
                                )
                            )
                    }
            )
        }
        val limit = if (view == "极简") 56.dp else (maxHeight - 374.dp).coerceIn(244.dp, 560.dp)
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceEvenly,
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Action(Mark.Down) { n.player = false }
                TextButton({ n.sheet = "切换样式" }) {
                    Line(view, bold = true)
                    Glyph(Mark.Down, 16, ink)
                }
                Action(Mark.List) {
                    n.song = s
                    n.sheet = "添加到歌单"
                }
            }
            Box(Modifier.height(limit).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (view == "大封面" && l.flag("customLayout"))
                    Stage(
                        remember(l.pref("layout")) {
                            parseLayers(l.pref("layout", initial.layoutJson()))
                        },
                        s,
                    )
                else if (view == "沉浸歌词") Lyrics(s)
                else if (view == "极简") Line("正在播放", size = 14, color = faint)
                else
                    Crossfade(
                        s to view,
                        animationSpec = tween(if (motion) 420 else 0),
                        label = "换碟",
                    ) { (song, which) ->
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            val square =
                                Modifier.padding(
                                        (if (which == "大封面") 12 + (100 - l.number("coverSize", 85))
                                            else 14)
                                            .dp
                                    )
                                    .aspectRatio(1f)
                            when (which) {
                                "大封面" ->
                                    Cover(
                                        song,
                                        square
                                            .shadow(
                                                16.dp,
                                                RoundedCornerShape(l.number("radius", 22).dp),
                                            )
                                            .clip(RoundedCornerShape(l.number("radius", 22).dp)),
                                    )
                                "黑胶唱片",
                                "CD 光盘" -> Disc(song, which == "CD 光盘", motion, square)
                                "复古磁带",
                                "随身听" -> Tape(song, which == "随身听", motion, square)
                                "音乐可视化" -> Visualizer(song, square)
                            }
                        }
                    }
            }
            Controls(s)
        }
    }
}

@Composable
fun rotation(motion: Boolean): Float {
    val running = vm.now.playing && motion
    var angle by remember { mutableFloatStateOf(0f) }
    val speed = lib.number("spin", 100) / 100f
    LaunchedEffect(running, speed) {
        if (running) {
            var last = withFrameNanos { it }
            while (isActive) withFrameNanos { now ->
                angle = (angle + min(80f, (now - last) / 1e6f) * .058f * speed) % 360
                last = now
            }
        }
    }
    return angle
}

@Composable
fun Disc(s: Song, cd: Boolean, motion: Boolean, modifier: Modifier) {
    val angle = rotation(motion)
    val tilt by animateFloatAsState(if (vm.now.playing) 20f else 0f, tween(if (motion) 550 else 0))
    val label = accent
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.width * .475f
            if (!cd) record(center, r, label, angle)
            else
                rotate(angle) {
                    val colors =
                        listOf(
                                0xffb8bcca,
                                0xffffffff,
                                0xffaccde5,
                                0xffbaebc9,
                                0xffffde94,
                                0xffd9bee8,
                                0xff949cad,
                                0xffeff4f8,
                                0xffa4aaba,
                                0xfff4faff,
                                0xffbbe1f0,
                                0xffedc4e7,
                                0xfff4e39e,
                                0xffa9cdd0,
                                0xffb8bcca,
                            )
                            .map { Color(it) }
                    drawCircle(Brush.sweepGradient(colors), r)
                    for (i in 12..85) drawCircle(
                        Color.White.copy(.19f),
                        r * i / 87,
                        style = Stroke(.8f),
                    )
                    drawCircle(Color.White.copy(.6f), r, style = Stroke(3f))
                }
        }
        Cover(s, Modifier.fillMaxSize(if (cd) .48f else .336f).rotate(angle).clip(CircleShape))
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            drawCircle(Color(0xff252526), w * (if (cd) .066f else .018f))
            drawCircle(Color(0xffe9d6b6), w * (if (cd) .048f else .009f))
            if (!cd) {
                val pivot = Offset(.91f * w, .11f * w)
                rotate(tilt, pivot) {
                    val end = Offset(.914f * w, .58f * w)
                    val head = Offset(.852f * w, .66f * w)
                    listOf(
                            .032f to Color(0x55000000),
                            .019f to Color(0xff88898d),
                            .008f to Color.White,
                        )
                        .forEach { (sw, c) ->
                            drawLine(c, pivot, end, sw * w, StrokeCap.Round)
                            drawLine(c, end, head, sw * w, StrokeCap.Round)
                        }
                    rotate(36f, head) {
                        drawRoundRect(
                            Color(0xff37363a),
                            head - Offset(.027f * w, .039f * w),
                            Size(.054f * w, .093f * w),
                            CornerRadius(6f),
                        )
                        drawRect(
                            label,
                            head + Offset(-.024f * w, .025f * w),
                            Size(.048f * w, .026f * w),
                        )
                    }
                }
                drawCircle(Color(0xff29282b), w * .061f, pivot)
                drawCircle(
                    Brush.linearGradient(
                        listOf(Color.White, Color.Gray),
                        pivot - Offset(.04f * w, .04f * w),
                        pivot + Offset(.04f * w, .04f * w),
                    ),
                    w * .047f,
                    pivot,
                )
                drawCircle(Color.DarkGray, w * .012f, pivot)
            }
        }
    }
}

@Composable
fun Tape(s: Song, walk: Boolean, motion: Boolean, modifier: Modifier) {
    val m = vm
    val angle = rotation(motion)
    val dark = Color(0xff222225)
    val progress = if (m.duration > 0) (m.position.toFloat() / m.duration).coerceIn(0f, 1f) else 0f
    val shell = if (walk) Color(lib.number("skin", 0xffd7ab51.toInt())) else Color(0xff343337)
    Box(modifier, contentAlignment = Alignment.Center) {
        Column(
            Modifier.fillMaxWidth()
                .shadow(11.dp, RoundedCornerShape(22.dp))
                .background(shell)
                .padding(14.dp)
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (walk) Color(0xffb3b99a) else Color(0xfff4e4bd))
                    .padding(14.dp)
            ) {
                Line(
                    if (walk) "STEREO   ·   " + clockText(m.position)
                    else "A    /    NORMAL POSITION",
                    size = 12,
                    color = dark,
                    bold = true,
                    family = mono,
                )
                Line(
                    s.title,
                    size = 19,
                    color = dark,
                    bold = true,
                    family = if (walk) mono else FontFamily.Serif,
                )
                Spacer(Modifier.height(9.dp))
                Canvas(
                    Modifier.fillMaxWidth()
                        .aspectRatio(3.15f)
                        .clip(RoundedCornerShape(13.dp))
                        .background(Color(0xff161618))
                ) {
                    val w = size.width
                    val h = size.height
                    drawRoundRect(
                        Color(0xffa49482),
                        Offset(w * .31f, h * .25f),
                        Size(w * .38f, h * .5f),
                        CornerRadius(h * .13f),
                    )
                    for (i in 0..14) drawLine(
                        dark,
                        Offset(w * (.36f + i * .02f), h * .38f),
                        Offset(w * (.36f + i * .02f), h * (if (i % 3 == 1) .64f else .5f)),
                        2f,
                    )
                    for (j in 0..1) {
                        val c = Offset(w * (.22f + j * .56f), h * .5f)
                        val r = h * sqrt(.073f + (if (j == 0) 1 - progress else progress) * .42f)
                        drawCircle(Color(0xff3b2821), r, c)
                        for (i in 1..14) drawCircle(
                            Color.Black.copy(.35f),
                            r * i / 14,
                            c,
                            style = Stroke(1f),
                        )
                        drawCircle(Color(0xffe8e4d9), h * .258f, c)
                        drawCircle(dark, h * .20f, c)
                        for (i in 0..5) rotate(angle * 1.6f + 60 * i, c) {
                            drawLine(
                                Color(0xffe8e4d9),
                                c + Offset(h * .14f, 0f),
                                c + Offset(h * .226f, 0f),
                                h * .054f,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth().height(6.dp).background(Color(0xffdb502b)))
                Line(s.artist.ifBlank { "STEREO     90" }, size = 13, color = dark, family = mono)
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                listOf(-1, 0, 1).forEach { step ->
                    Box(
                        Modifier.weight(1f)
                            .height(46.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Brush.verticalGradient(listOf(Color(0xff5f5d59), dark)))
                            .clickable {
                                if (step == 0) m.toggle()
                                else
                                    m.controller?.seekTo(
                                        (m.position + step * 10000L).coerceIn(0, m.duration)
                                    )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (step == 0)
                            Glyph(if (m.now.playing) Mark.Pause else Mark.Play, 20, Color.White)
                        else
                            Line(
                                if (step < 0) "−10 s" else "+10 s",
                                color = Color.White,
                                family = mono,
                            )
                    }
                }
            }
        }
    }
}

@Composable
fun Visualizer(s: Song, modifier: Modifier) {
    val m = vm
    val l = lib
    val meter = m.audio?.meter
    val running = m.now.playing
    LifecycleResumeEffect(meter, running) {
        meter?.active = running
        onPauseOrDispose { meter?.active = false }
    }
    var wave by remember { mutableStateOf(FloatArray(512)) }
    var bins by remember { mutableStateOf(FloatArray(48)) }
    LaunchedEffect(meter, running) {
        while (running && meter != null && isActive) {
            if (meter.active && wave !== meter.samples) {
                wave = meter.samples
                bins = withContext(Dispatchers.Default) { spectrum(wave) }
            }
            delay(48)
        }
    }
    val c = accent
    val gain = l.number("gain", 150) / 100f
    val mode = l.pref("visual", "环形")
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            if (mode == "波形") {
                val path = Path()
                wave.forEachIndexed { i, v ->
                    val y = w * (.5f + .46f * (v * gain).coerceIn(-1f, 1f))
                    if (i == 0) path.moveTo(0f, y) else path.lineTo(i * w / wave.size, y)
                }
                drawPath(path, c, style = Stroke(4f))
            } else
                bins.forEachIndexed { i, v ->
                    val a = (gain * v).coerceIn(.02f, 1f)
                    if (mode == "柱状") {
                        val x = (i + .5f) * w / bins.size
                        drawLine(
                            c,
                            Offset(x, w * (.5f - a * .42f)),
                            Offset(x, w * (.5f + a * .42f)),
                            w * .013f,
                            StrokeCap.Round,
                        )
                    } else
                        rotate(i * 360f / bins.size) {
                            drawLine(
                                c,
                                center + Offset(.292f * w, 0f),
                                center + Offset(w * (.30f + a * .18f), 0f),
                                w * .014f,
                                StrokeCap.Round,
                            )
                            drawCircle(
                                c.copy(.5f),
                                w * .005f,
                                center + Offset(w * (.322f + a * .18f), 0f),
                            )
                        }
                }
        }
        if (mode == "环形") Cover(s, Modifier.fillMaxSize(.52f).clip(CircleShape))
    }
}
