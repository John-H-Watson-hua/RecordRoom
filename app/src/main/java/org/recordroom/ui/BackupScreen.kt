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
import kotlinx.coroutines.*
import org.recordroom.*
import org.recordroom.core.*
import org.recordroom.data.*
import org.recordroom.playback.*

@Composable
fun BackupScreen() {
    val m = vm
    val n = nav
    var pass by remember { mutableStateOf("") }
    var message by rememberSaveableText()
    var parts by remember { mutableStateOf(Part.entries.toSet()) }
    var busy by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var clear by remember { mutableStateOf(false) }
    val create =
        rememberLauncherForActivityResult(CreateDocument("application/json")) { uri ->
            if (uri != null) {
                val password = pass
                m.audio?.save()
                busy = true
                m.app.writer.launch {
                    val result = runCatching {
                        val bytes = m.app.db.exportBackup(password).toByteArray()
                        requireNotNull(m.app.contentResolver.openOutputStream(uri, "wt")).use {
                            it.write(bytes)
                        }
                    }
                    withContext(Dispatchers.Main) {
                        message = if (result.isSuccess) "备份完成" else "备份失败，请确认容量、口令和文件权限"
                        pass = ""
                        busy = false
                    }
                }
            }
        }
    val load =
        rememberLauncherForActivityResult(OpenDocument()) { uri ->
            if (uri != null) {
                val password = pass
                val selected = parts
                busy = true
                m.controller?.pause()
                m.app.writer.launch {
                    val result = runCatching {
                        val file = m.app.scanner.readText(uri, MAX_BACKUP)
                        m.app.db.restoreBackup(file, password, selected)
                        m.app.db.refresh()
                        m.app.db.snapshot().available(m.lib.byId.keys)
                    }
                    withContext(Dispatchers.Main) {
                        result
                            .onSuccess { snap ->
                                m.controller?.run {
                                    setOrder(snap.mode)
                                    if (snap.uris.isEmpty()) clearMediaItems()
                                    else
                                        setMediaItems(
                                            snap.uris.map { m.lib.byId.getValue(it).mediaItem() },
                                            snap.index,
                                            snap.position,
                                        )
                                }
                                if (Part.SETTINGS in selected) AlarmPlan.cancel(m.app)
                                n.player = false
                                m.tell("数据已恢复")
                                message = "已恢复。请检查文件权限，重新启用个人音源。"
                            }
                            .onFailure { message = "恢复失败，请核对口令、文件完整性及版本。原数据保留。" }
                        busy = false
                        pass = ""
                    }
                }
            }
        }
    Fold("备份或选择性恢复") {
        Text(
            "包括本地路径和听歌记录，不含音频文件及音源令牌。口令留空会生成未加密文件。",
            Modifier.pad(),
            color = faint,
            fontSize = 13.sp,
        )
        OutlinedTextField(
            pass,
            { pass = it.take(128) },
            Modifier.fillMaxWidth().pad(),
            singleLine = true,
            label = { Text("可选加密口令（至少 8 字符）") },
            visualTransformation = PasswordVisualTransformation(),
        )
        TextButton(
            { create.launch("RecordRoom-backup.json") },
            Modifier.pad(),
            enabled = !busy && (pass.isEmpty() || pass.length >= 8),
        ) {
            Text("导出全部数据")
        }
        Line("恢复时覆盖以下内容", Modifier.pad(), bold = true)
        Part.entries.forEach { p ->
            Row(Modifier.pad(), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(p in parts, { parts = if (it) parts + p else parts - p })
                Line(p.title)
            }
        }
        TextButton({ confirm = true }, Modifier.pad(), enabled = !busy && parts.isNotEmpty()) {
            Text("选择备份并恢复")
        }
        Text(if (busy) "正在处理…" else message, Modifier.pad(), color = accent)
    }
    Option("清除本机应用数据", "移除索引、偏好、播放记录与令牌，保留原始音乐文件") { clear = true }
    if (clear || confirm)
        AlertDialog(
            onDismissRequest = {
                clear = false
                confirm = false
            },
            title = { Text(if (clear) "清除所有应用数据？" else "覆盖已选数据？") },
            text = { Text(if (clear) "应用会关闭，此操作无法撤销。" else "恢复时将暂停播放。请确认已备份当前数据。") },
            confirmButton = {
                TextButton({
                    if (clear)
                        m.app
                            .getSystemService(android.app.ActivityManager::class.java)
                            .clearApplicationUserData()
                    else {
                        confirm = false
                        load.launch(arrayOf("*/*"))
                    }
                }) {
                    Text("继续")
                }
            },
            dismissButton = {
                TextButton({
                    clear = false
                    confirm = false
                }) {
                    Text("取消")
                }
            },
        )
}
