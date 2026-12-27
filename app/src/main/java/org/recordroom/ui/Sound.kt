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
fun Range(
    label: String,
    key: String,
    min: Int,
    max: Int,
    default: Int,
    unit: String = "",
    step: Int = 1,
) {
    val m = vm
    val l = lib
    var temp by remember(key, l.pref(key)) { mutableStateOf<Float?>(null) }
    val v = temp ?: l.number(key, default).coerceIn(min, max).toFloat()
    Column(Modifier.pad()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Line(label, Modifier.weight(1f))
            TextButton({
                temp = null
                m.pref(key, default)
            }) {
                Text("${v.toInt()}$unit · 复位")
            }
        }
        Slider(
            v,
            { temp = (it / step).toInt() * step.toFloat() },
            valueRange = min.toFloat()..max.toFloat(),
            onValueChangeFinished = {
                temp?.let { m.pref(key, it.toInt()) }
                temp = null
            },
            colors = SliderDefaults.colors(inactiveTrackColor = ink.copy(.12f)),
        )
    }
}

@Composable
fun Sound() {
    val l = lib
    val m = vm
    var expand by remember { mutableStateOf(false) }
    val fx = m.audio?.effects
    var info by rememberSaveableText()
    LaunchedEffect(m.audio) {
        while (isActive) {
            val e = m.audio?.effects
            info = (e?.devices ?: "") + "\n" + (e?.format ?: "") + "\n检测到的连接类型与输入格式，系统混音后的实际输出可能不同。"
            delay(1500)
        }
    }
    Text(info, Modifier.pad(), fontSize = 13.sp, color = faint)
    Range("播放速度", "speed", 50, 200, 100, "%", 5)
    Range("音调", "pitch", 50, 200, 100, "%", 5)
    Option("系统音效与均衡器", if (expand) "收起" else "按设备能力显示频段", Mark.Wave) { expand = !expand }
    if (expand && fx != null) {
        SwitchRow("启用音效", "eq")
        SwitchRow("按连接类型保存配置", "perRoute")
        val p = fx.profile(l)
        Line("$p · 音效预设", Modifier.pad(), bold = true)
        Choices(listOf("平直", "低频", "人声", "明亮"), "") { name ->
            m.app.write {
                transaction {
                    fx.freq.forEachIndexed { i, hz ->
                        val boost =
                            when (name) {
                                "低频" -> hz <= 200
                                "人声" -> hz in 300..3400
                                "明亮" -> hz > 4000
                                else -> false
                            }
                        put("band$p$i", if (boost) 350 else 0)
                    }
                    put("eq", true)
                    put("bass$p", 0)
                    put("space$p", 0)
                }
            }
        }
        val a = fx.levels
        fx.freq.forEachIndexed { i, hz ->
            Range("$hz Hz", "band$p$i", a.first, a.last, 0, " mB", 50)
        }
        if ("低音" !in fx.unsupported) Range("低音增强", "bass$p", 0, 1000, 0)
        if ("虚拟环绕" !in fx.unsupported) Range("虚拟环绕", "space$p", 0, 1000, 0)
        if (fx.unsupported.isNotEmpty())
            Text("当前不可用 · " + fx.unsupported, Modifier.pad(), color = faint)
        Text("增强幅度过高可能失真。切换输出设备后以系统音频路由为准。", Modifier.pad(), fontSize = 13.sp, color = faint)
    }
}

@Composable
fun Loop() {
    val m = vm
    val a = m.audio ?: return
    if (m.now.id == null) return
    var state by remember(m.now.id) { mutableStateOf(a.pointA to a.pointB) }
    fun label(v: Long) = if (v < 0) "未设置" else clockText(v)
    Option(
        "A–B 区间循环",
        "A " +
            label(state.first) +
            "    B " +
            label(state.second) +
            " · " +
            when {
                state.first < 0 -> "点击记录起点"
                state.second < 0 -> "点击记录终点"
                else -> "点击取消"
            },
    ) {
        when {
            a.pointA < 0 -> a.pointA = m.position
            a.pointB < 0 && m.position >= a.pointA + 500 -> a.pointB = m.position
            a.pointB < 0 -> {
                a.pointA = -1
                m.tell("区间至少 0.5 秒，请重新设置")
            }
            else -> {
                a.pointA = -1
                a.pointB = -1
            }
        }
        state = a.pointA to a.pointB
    }
}
