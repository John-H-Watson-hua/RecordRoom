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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.*
import java.util.UUID
import kotlinx.coroutines.*
import org.json.*
import org.recordroom.*
import org.recordroom.core.*
import org.recordroom.data.*
import org.recordroom.playback.*
import org.recordroom.sources.*

@Composable
fun SourceSettings() {
    val m = vm
    val l = lib
    val scope = rememberCoroutineScope()
    val all = remember(l) { l.origins() }
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Origin?>(null) }
    var status by rememberSaveableText()
    fun save(list: List<Origin>) = m.pref("sources", list.encoded())
    Option("添加个人音源", "自定义 HTTPS、Navidrome / OpenSubsonic 或 Jellyfin", Mark.Plus) {
        editing = null
        adding = true
    }
    all.forEachIndexed { index, s ->
        Row(Modifier.pad().fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.weight(1f).clickable {
                    editing = s
                    adding = true
                }
            ) {
                Line(s.name, bold = true)
                Line(s.type, color = faint, size = 12)
            }
            if (index > 0)
                Action(Mark.Up) {
                    save(
                        all.toMutableList().apply {
                            removeAt(index)
                            add(index - 1, s)
                        }
                    )
                }
            TextButton({
                scope.launch {
                    status = "正在连接…"
                    status =
                        s.name +
                            " · " +
                            if (
                                runCatching {
                                        withContext(Dispatchers.IO) { m.app.catalog.search(s, "") }
                                    }
                                    .isSuccess
                            )
                                "连接成功"
                            else "无法连接，请检查地址和授权"
                }
            }) {
                Text("测试")
            }
            Switch(
                s.enabled,
                { flag -> save(all.map { if (it.id == s.id) it.copy(enabled = flag) else it }) },
            )
        }
    }
    SourceFiles()
    if (status != "") Text(status, Modifier.pad(), color = faint)
    if (adding) {
        var name by rememberSaveableText(editing?.name ?: "")
        var base by rememberSaveableText(editing?.base ?: "")
        var type by rememberSaveableText(editing?.type ?: kinds.first())
        var token by remember { mutableStateOf("") }
        var error by rememberSaveableText()
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text("个人音源") },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    Choices(kinds, type) { type = it }
                    OutlinedTextField(
                        name,
                        { name = it },
                        label = { Text("名称") },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        base,
                        { base = it },
                        label = { Text("HTTPS 根地址") },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        token,
                        { token = it },
                        label = { Text("API Key 或令牌") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                    )
                    Text("根地址不得包含密码或令牌。令牌只保存在此设备。修改地址或协议时请重新填写。", fontSize = 13.sp)
                    if (error != "") Text(error, color = accent)
                }
            },
            confirmButton = {
                TextButton({
                    scope.launch {
                        runCatching {
                                val old = editing
                                val previous =
                                    old?.takeIf { it.base == base.trim() && it.type == type }
                                val source =
                                    Origin(
                                        previous?.id ?: UUID.randomUUID().toString(),
                                        name.trim(),
                                        type,
                                        base.trim(),
                                    )
                                require(all.size < 16 || old != null)
                                withContext(Dispatchers.IO) {
                                    if (token.isNotEmpty()) m.app.catalog.vault.save(source, token)
                                    if (previous == null && old != null)
                                        m.app.catalog.vault.save(old, "")
                                }
                                save(
                                    if (old == null) all + source
                                    else all.map { if (it.id == old.id) source else it }
                                )
                                adding = false
                            }
                            .onFailure { error = "请检查名称、HTTPS 根地址及令牌格式，最多 16 个音源。" }
                    }
                }) {
                    Text("保存")
                }
            },
            dismissButton = {
                editing?.let { old ->
                    TextButton({
                        m.app.catalog.vault.save(old, "")
                        save(all - old)
                        adding = false
                    }) {
                        Text("删除音源")
                    }
                }
            },
        )
    }
}

@Composable
fun OnlineSearch(q: String, local: List<Song>) {
    val m = vm
    val l = lib
    val n = nav
    val scope = rememberCoroutineScope()
    val sources = remember(l) { l.origins().filter { it.enabled } }
    val history =
        remember(l) {
            runCatching {
                    val a = JSONArray(l.pref("history", "[]"))
                    List(a.length()) { a.getString(it) }
                }
                .getOrDefault(emptyList())
        }
    var loading by remember(q) { mutableStateOf(false) }
    var groups by remember(q) { mutableStateOf<List<List<Song>>?>(null) }
    var failed by remember(q) { mutableStateOf("") }
    var options by remember { mutableStateOf<List<Song>?>(null) }
    fun play(items: List<Song>) {
        scope.launch {
            m.app.write { add(items.filter { it.origin != "" }) }.join()
            m.play(listOf(items.first()), 0, items.drop(1))
            n.player = true
            options = null
        }
    }
    if (q.isBlank() && history.isNotEmpty()) {
        Choices(history + "清除历史", "") {
            if (it == "清除历史") m.pref("history", "[]") else n.query = it
        }
    }
    if (q.isNotBlank()) {
        Row(Modifier.pad(), verticalAlignment = Alignment.CenterVertically) {
            if (sources.isEmpty()) {
                TextButton({
                    m.pref("history", JSONArray((listOf(q) + history).distinct().take(20)))
                }) {
                    Text("保存搜索词")
                }
            } else
                TextButton(
                    {
                        loading = true
                        m.pref("history", JSONArray((listOf(q) + history).distinct().take(20)))
                        scope.launch {
                            val results =
                                sources
                                    .map { s ->
                                        async(Dispatchers.IO) {
                                            runCatching { m.app.catalog.search(s, q) }.getOrNull()
                                        }
                                    }
                                    .awaitAll()
                            failed =
                                sources
                                    .filterIndexed { i, _ -> results[i] == null }
                                    .joinToString { it.name }
                            val merged = local + results.filterNotNull().flatten()
                            groups =
                                groupsOfSongs(merged).map {
                                    it.sortedByDescending { song ->
                                        if (song.origin == "") Int.MAX_VALUE else song.quality
                                    }
                                }
                            loading = false
                        }
                    },
                    enabled = !loading,
                ) {
                    Text(if (loading) "正在搜索…" else "搜索全部音源（${sources.size}）")
                }
            if (groups != null) TextButton({ groups = null }) { Text("仅本地") }
        }
    }
    if (groups != null) {
        LazyColumn(Modifier.fillMaxSize()) {
            if (failed != "") item { Text("连接失败 · $failed", Modifier.pad(), color = accent) }
            item {
                Line(
                    "合并后 ${groups?.size} 首",
                    Modifier.pad().padding(vertical = 8.dp),
                    color = faint,
                )
            }
            items(groups.orEmpty()) { g ->
                val top = g.first()
                Option(
                    top.title,
                    top.subtitle + " · " + (top.folder.ifEmpty { "本地" }) + " · ${g.size} 个来源",
                    Mark.Play,
                ) {
                    if (g.size == 1) play(g) else options = g
                }
            }
        }
    }
    options?.let { g ->
        AlertDialog(
            onDismissRequest = { options = null },
            title = { Text("选择播放来源") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Option("自动选择", "本地优先，其次按标注码率，失败切换") { play(g) }
                    g.forEach { s ->
                        Option(
                            s.folder.ifBlank { "本地" },
                            if (s.quality > 0) "${s.quality} kbps" else "码率未知",
                        ) {
                            play(listOf(s))
                        }
                    }
                }
            },
            confirmButton = { TextButton({ options = null }) { Text("取消") } },
        )
    }
}

@Composable
fun DownloadSong(s: Song) {
    val m = vm
    val scope = rememberCoroutineScope()
    var state by rememberSaveableText()
    var running by remember { mutableStateOf(false) }
    val save =
        rememberLauncherForActivityResult(CreateDocument("audio/*")) { dest ->
            if (dest != null)
                scope.launch {
                    running = true
                    state = "正在下载"
                    runCatching {
                            withContext(Dispatchers.IO) {
                                val job = currentCoroutineContext()
                                m.app.catalog.download(s, dest) { done, total ->
                                    job.ensureActive()
                                    state =
                                        if (total > 0) "${done*100/total}%" else "${done/1024} KB"
                                }
                            }
                        }
                        .onSuccess { state = "下载完成" }
                        .onFailure { state = "下载未完成，请清理不完整文件并重试" }
                    running = false
                }
        }
    Option("保存获授权的音频", state.ifEmpty { "下载期间请保持此窗口打开" }, Mark.Folder) {
        if (!running) {
            val manager = m.app.getSystemService(android.net.ConnectivityManager::class.java)
            val wifi =
                manager
                    .getNetworkCapabilities(manager.activeNetwork)
                    ?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) == true
            if (!wifi && m.lib.flag("wifiOnly", true)) state = "请连接 Wi-Fi 或调整下载设置"
            else save.launch(s.title)
        }
    }
}
