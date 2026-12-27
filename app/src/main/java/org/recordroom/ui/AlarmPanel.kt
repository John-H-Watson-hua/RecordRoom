package org.recordroom.ui

import android.content.Intent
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.*
import org.recordroom.*
import org.recordroom.core.*
import org.recordroom.data.*
import org.recordroom.playback.*

@Composable
fun AlarmPanel() {
    val m = vm
    val l = lib
    val c = LocalContext.current
    val old = alarmOf(l.pref("alarm"))
    val current = l.byId[m.now.id]?.takeIf { it.origin.isEmpty() }
    val ringing by m.app.ringing.collectAsStateWithLifecycle()
    val permission =
        rememberLauncherForActivityResult(RequestPermission()) {
            m.tell(if (it) "请再次保存闹钟" else "请允许闹钟通知，以便停止或贪睡")
        }
    if (ringing)
        Row(Modifier.pad()) {
            TextButton({ c.startService(Intent(c, RingService::class.java).setAction("stop")) }) {
                Text("停止闹钟")
            }
            TextButton({ c.startService(Intent(c, RingService::class.java).setAction("snooze")) }) {
                Text("贪睡 5 分钟")
            }
        }
    Fold(if (old == null) "音乐闹钟" else "闹钟已设置 · %02d:%02d".format(old.hour, old.minute)) {
        var h by remember { mutableIntStateOf(old?.hour ?: 7) }
        var min by remember { mutableIntStateOf(old?.minute ?: 0) }
        var days by remember { mutableStateOf(old?.days ?: emptySet()) }
        var volume by remember { mutableFloatStateOf(old?.volume?.toFloat() ?: 65f) }
        var song by remember { mutableStateOf(old?.song ?: current?.uri.orEmpty()) }
        var group by remember { mutableStateOf(old?.playlist.orEmpty()) }
        Option(
            "响铃时间 · %02d:%02d".format(h, min),
            if (days.isEmpty()) "仅下一次" else "每周重复",
            Mark.Time,
        ) {
            android.app
                .TimePickerDialog(
                    c,
                    { _, hour, minute ->
                        h = hour
                        min = minute
                    },
                    h,
                    min,
                    true,
                )
                .show()
        }
        Row(Modifier.fillMaxWidth().pad(), horizontalArrangement = Arrangement.SpaceBetween) {
            "一二三四五六日"
                .forEachIndexed { i, day ->
                    val k = i + 1
                    Box(
                        Modifier.size(37.dp)
                            .clip(CircleShape)
                            .background(if (k in days) accent else panel)
                            .clickable { days = if (k in days) days - k else days + k },
                        contentAlignment = Alignment.Center,
                    ) {
                        Line(day.toString(), color = if (k in days) Color.White else ink)
                    }
                }
        }
        Option("铃声 · 点击恢复系统闹铃", group.ifBlank { l.byId[song]?.title ?: "系统闹铃" }, Mark.List) {
            song = ""
            group = ""
        }
        if (current != null)
            TextButton(
                {
                    song = current.uri
                    group = ""
                },
                Modifier.pad(),
            ) {
                Text("使用当前歌曲 · " + current.title)
            }
        if (l.lists.isNotEmpty())
            Choices(l.lists.keys.toList(), group) {
                group = it
                song = ""
            }
        Line("响铃音量 · ${volume.toInt()}%", Modifier.pad())
        Slider(volume, { volume = it }, Modifier.pad(), valueRange = 1f..100f)
        Text(
            "只播放本地曲目，失效时尝试系统闹铃。受系统闹钟音量和勿扰设置影响，10 分钟后自动停止。",
            Modifier.pad(),
            fontSize = 13.sp,
            color = faint,
        )
        Row(Modifier.pad()) {
            Button({
                when {
                    Build.VERSION.SDK_INT >= 33 &&
                        c.checkSelfPermission("android.permission.POST_NOTIFICATIONS") !=
                            android.content.pm.PackageManager.PERMISSION_GRANTED ->
                        permission.launch("android.permission.POST_NOTIFICATIONS")
                    Build.VERSION.SDK_INT >= 31 && !AlarmPlan.allowed(c) ->
                        runCatching {
                                c.startActivity(
                                    Intent(
                                        android.provider.Settings
                                            .ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                        ("package:" + c.packageName).toUri(),
                                    )
                                )
                                m.tell("授权后请再次保存闹钟")
                            }
                            .onFailure { m.tell("请在系统设置中允许精确闹钟") }
                    else ->
                        runCatching {
                                val a = Alarm(h, min, song, group, days, volume.toInt())
                                AlarmPlan.cancel(c)
                                AlarmPlan.schedule(c, a)
                                m.pref("alarm", a.json())
                                m.tell("已设置音乐闹钟")
                            }
                            .onFailure { m.tell("设置失败，请检查系统权限") }
                }
            }) {
                Text("保存闹钟")
            }
            if (old != null)
                TextButton({
                    AlarmPlan.cancel(c)
                    m.pref("alarm", "")
                    if (ringing)
                        c.startService(Intent(c, RingService::class.java).setAction("stop"))
                }) {
                    Text("取消闹钟")
                }
        }
    }
}
