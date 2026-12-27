package org.recordroom.ui

import android.content.pm.PackageManager
import android.os.Build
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
import androidx.core.view.WindowCompat
import androidx.lifecycle.*
import androidx.lifecycle.compose.*
import kotlinx.coroutines.*
import org.recordroom.*
import org.recordroom.core.*
import org.recordroom.data.*
import org.recordroom.playback.*

@Stable
class Navigation {
    var tab by mutableIntStateOf(0)
    var homeMode by mutableStateOf(false)
    var group by mutableStateOf("")
    var category by mutableStateOf("歌曲")
    var player by mutableStateOf(false)
    var sheet by mutableStateOf("")
    var song by mutableStateOf<Song?>(null)
    var query by mutableStateOf("")

    fun menu(s: Song) {
        song = s
        sheet = "曲目操作"
    }

    fun open(i: Int) {
        tab = i
        group = ""
        category = if (i == 0 && homeMode) "首页" else "歌曲"
    }
}

val LocalNav = staticCompositionLocalOf<Navigation> { error("navigation") }
val LocalLibrary = compositionLocalOf<Library> { error("library") }
val LocalVm = staticCompositionLocalOf<PlayerModel> { error("model") }
val nav
    @Composable get() = LocalNav.current
val lib
    @Composable get() = LocalLibrary.current
val vm
    @Composable get() = LocalVm.current

@Composable
fun RecordRoom(model: PlayerModel) {
    val l by model.library.collectAsStateWithLifecycle()
    val owner = LocalLifecycleOwner.current
    val n = remember { Navigation() }
    val snack = remember { SnackbarHostState() }
    val activity = requireNotNull(LocalActivity.current)
    val permission =
        if (Build.VERSION.SDK_INT >= 33) "android.permission.READ_MEDIA_AUDIO"
        else "android.permission.READ_EXTERNAL_STORAGE"
    val grant =
        rememberLauncherForActivityResult(RequestPermission()) {
            if (it) {
                model.pref("autoScan", true)
                model.scan()
            } else model.tell("未授权全库，可选择指定文件或目录")
        }
    val files =
        rememberLauncherForActivityResult(OpenMultipleDocuments()) {
            if (it.isNotEmpty()) model.files(it)
        }
    val folder =
        rememberLauncherForActivityResult(OpenDocumentTree()) { if (it != null) model.tree(it) }
    val scan: () -> Unit = {
        if (activity.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) {
            model.pref("autoScan", true)
            model.scan()
        } else grant.launch(permission)
    }
    val choose: () -> Unit = { files.launch(arrayOf("audio/*")) }
    val tree: () -> Unit = { folder.launch(null) }
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            launch {
                while (isActive) {
                    model.tick()
                    delay(if (model.now.playing) 250 else 800)
                }
            }
            launch {
                model.app.messages.collect {
                    snack.currentSnackbarData?.dismiss()
                    snack.showSnackbar(it)
                }
            }
        }
    }
    LaunchedEffect(l.ready) {
        if (l.ready) {
            n.homeMode = l.pref("home") in listOf("精选", "个性推荐", "极简", "模块化")
            if (n.homeMode) n.category = "首页"
            if (l.pref("home") == "沉浸") n.player = true
        }
        if (
            l.ready &&
                l.flag("autoScan") &&
                activity.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
        )
            model.scan(true)
    }
    val dark =
        when (l.pref("theme")) {
            "深色" -> true
            "浅色" -> false
            else -> isSystemInDarkTheme()
        }
    val primary = Color(l.number("color", if (dark) 0xffff896c.toInt() else 0xffc93f26.toInt()))
    val colors =
        if (dark)
            darkColorScheme(
                primary = primary,
                surface = Color(0xff181819),
                onSurface = Color(0xfffaf6ef),
                surfaceContainer = Color(0xff2b2a2b),
                background = Color(0xff181819),
                onPrimary = Color(0xff141415),
            )
        else
            lightColorScheme(
                primary = primary,
                surface = Color(0xfff8f6f1),
                onSurface = Color(0xff211f20),
                surfaceContainer = Color(0xffedeae3),
                background = Color(0xfff8f6f1),
                onPrimary = Color.White,
            )
    SideEffect {
        WindowCompat.getInsetsController(activity.window, activity.window.decorView).run {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    BackHandler(n.sheet.isEmpty() && (n.player || n.group != "" || n.tab != 0)) {
        when {
            n.player -> n.player = false
            n.group != "" -> n.group = ""
            else -> n.open(0)
        }
    }
    val font =
        when (l.pref("font")) {
            "衬线" -> FontFamily.Serif
            "等宽" -> mono
            else -> FontFamily.Default
        }
    val density = androidx.compose.ui.platform.LocalDensity.current
    MaterialTheme(colorScheme = colors) {
        CompositionLocalProvider(
            androidx.compose.ui.platform.LocalDensity provides
                Density(density.density, density.fontScale * l.number("fontSize", 100) / 100f),
            LocalTextStyle provides LocalTextStyle.current.copy(fontFamily = font),
        ) {
            CompositionLocalProvider(
                LocalNav provides n,
                LocalLibrary provides l,
                LocalVm provides model,
            ) {
                Surface(Modifier.fillMaxSize()) {
                    Box(
                        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        val current = l.byId[model.now.id]
                        Column(Modifier.widthIn(max = 760.dp).fillMaxSize()) {
                            Row(
                                Modifier.fillMaxWidth()
                                    .padding(
                                        start = 22.dp,
                                        end = 9.dp,
                                        top = 16.dp,
                                        bottom = 14.dp,
                                    ),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (n.group != "") Action(Mark.Back) { n.group = "" }
                                Line(
                                    n.group.ifBlank { listOf("资料库", "我的歌单", "搜索", "设置")[n.tab] },
                                    Modifier.weight(1f),
                                    32,
                                    bold = true,
                                )
                                if (n.tab == 0) Action(Mark.Plus) { n.sheet = "添加音乐" }
                                if (n.tab == 1)
                                    Action(Mark.Plus) {
                                        n.song = null
                                        n.sheet = "新建歌单"
                                    }
                                if (n.tab != 3) Action(Mark.Settings) { n.open(3) }
                            }
                            if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                            Box(Modifier.weight(1f).fillMaxWidth()) {
                                when (n.tab) {
                                    3 -> Settings()
                                    0 ->
                                        if (l.songs.isEmpty()) Welcome(scan, choose, tree)
                                        else if (n.category == "首页") Home() else Browser()
                                    else -> Browser()
                                }
                            }
                            if (current != null) Mini(current)
                            Row(
                                Modifier.fillMaxWidth()
                                    .padding(horizontal = 26.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceAround,
                            ) {
                                listOf(Mark.Home, Mark.List, Mark.Search).forEachIndexed { i, icon
                                    ->
                                    val tint = if (n.tab == i) accent else faint
                                    Column(
                                        Modifier.width(84.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { n.open(i) }
                                            .padding(vertical = 5.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Glyph(icon, 24, tint)
                                        Line(icon.label, size = 12, color = tint, bold = n.tab == i)
                                    }
                                }
                            }
                        }
                        AnimatedVisibility(
                            n.player && current != null,
                            enter =
                                if (l.flag("motion", true)) slideInVertically { it }
                                else EnterTransition.None,
                            exit =
                                if (l.flag("motion", true)) slideOutVertically { it }
                                else ExitTransition.None,
                        ) {
                            if (current != null) Playing(current)
                        }
                        if (n.sheet != "") Sheets(scan, choose, tree)
                        SnackbarHost(
                            snack,
                            Modifier.align(Alignment.BottomCenter).padding(bottom = 60.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun Welcome(scan: () -> Unit, choose: () -> Unit, tree: () -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Column(Modifier.pad()) {
            WelcomeArt()
            Spacer(Modifier.height(24.dp))
            Line("从第一首歌开始", size = 25, bold = true)
            Spacer(Modifier.height(7.dp))
            Text("把设备里的音乐放进资料库，离线也能听。", color = faint, fontSize = 15.sp)
            Spacer(Modifier.height(20.dp))
            Button(scan, Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(17.dp)) {
                Glyph(Mark.Wave, 22)
                Spacer(Modifier.width(9.dp))
                Text("扫描本机音乐", fontSize = 16.sp, fontWeight = Heavy)
            }
        }
        Spacer(Modifier.height(16.dp))
        Option("选择音频文件", "从设备或网盘导入", Mark.Browse, choose)
        HorizontalDivider(Modifier.pad(), color = ink.copy(.09f))
        Option("添加文件夹", "包含子目录和同名歌词", Mark.Folder, tree)
    }
}

@Composable
fun Mini(s: Song) {
    val m = vm
    val n = nav
    Row(
        Modifier.fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 5.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(panel)
            .clickable { n.player = true }
            .padding(9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(s, Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Line(s.title, bold = true)
            Line(s.artist.ifBlank { s.subtitle }, size = 12, color = faint)
        }
        Action(if (m.now.playing || m.now.buffering) Mark.Pause else Mark.Play) { m.toggle() }
        Action(Mark.Queue) { n.sheet = "播放队列" }
    }
}
