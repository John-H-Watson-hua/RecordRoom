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
fun SwitchRow(text: String, key: String, default: Boolean = false) {
    val m = vm
    val l = lib
    Row(
        Modifier.fillMaxWidth().pad().heightIn(min = 54.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Line(text, Modifier.weight(1f))
        Switch(l.flag(key, default), { m.pref(key, it) })
    }
}

@Composable
fun Settings() {
    val m = vm
    val l = lib
    val n = nav
    var query by rememberSaveableText()
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 40.dp)) {
        if (n.group.isEmpty())
            OutlinedTextField(
                query,
                { query = it },
                Modifier.pad().fillMaxWidth().padding(bottom = 12.dp),
                singleLine = true,
                placeholder = { Text("搜索设置") },
                leadingIcon = { Glyph(Mark.Search) },
            )
        @Composable
        fun section(name: String, keywords: String, content: @Composable () -> Unit) {
            when {
                n.group == name -> content()
                n.group == "" && (name + keywords).contains(query, true) -> {
                    Option(
                        name,
                        mark =
                            when (name) {
                                "播放设置" -> Mark.Play
                                "耳机与设备",
                                "音质与音效" -> Mark.Wave
                                "歌词设置",
                                "首页布局" -> Mark.List
                                "音源管理",
                                "本地音乐",
                                "下载与缓存" -> Mark.Folder
                                "数据备份与恢复",
                                "权限与隐私",
                                "关于应用" -> Mark.Browse
                                else -> Mark.Settings
                            },
                    ) {
                        n.group = name
                    }
                }
            }
        }
        section("外观与主题", "深色浅色系统 配色 字体 动画 自定义") {
            Choices(listOf("跟随系统", "浅色", "深色"), l.pref("theme", "跟随系统")) { m.pref("theme", it) }
            BackgroundChooser()
        }
        section("播放界面", "黑胶 磁带 可视化 动画 圆角") { Appearance() }
        section("主题编辑器", "图层 专业模式 导入 导出") { ThemeSettings() }
        section("歌词设置", "歌词字号 时间偏移") {
            Fold("调整歌词样式与时间") {
                Range("歌词字号", "lyricSize", 14, 36, 24)
                Range("时间偏移", "offset", -10000, 10000, 0, " ms", 100)
                SwitchRow("歌词居中", "centerLyrics")
            }
        }
        section("音源管理", "Jellyfin Navidrome OpenSubsonic HTTPS 网盘 接口") { SourceSettings() }
        section("下载与缓存", "清理 Wi-Fi 容量") { StorageSettings() }
        section("首页布局", "模块化 精选 推荐 沉浸 极简") { HomeSettings() }
        section("本地音乐", "扫描导入") {
            SwitchRow("每次启动扫描已授权的媒体库", "autoScan")
            Option("导入音乐", "从本机或文件选择器添加", Mark.Plus) { n.sheet = "添加音乐" }
        }
        section("音质与音效", "EQ 变速 音调 均衡器 环绕 USB DAC") { Sound() }
        section("耳机与设备", "拔出暂停") {
            SwitchRow("断开耳机时暂停", "unplug", true)
            SwitchRow("连接耳机时继续已暂停的播放", "plug")
        }
        section("播放设置", "定时关闭 音乐闹钟") {
            AlarmPanel()
            Loop()
            Range("曲首淡入与曲尾淡出", "fade", 0, 10, 0, " 秒")
            Option("定时关闭", "倒计时、指定时间或本曲结束", Mark.Time) { n.sheet = "定时关闭" }
        }
        section("数据备份与恢复", "隐私 清除 加密 导入 导出") { BackupScreen() }
        section("权限与隐私", "授权 本地 账号 音频 媒体") {
            Text(
                "扫描整个资料库需要媒体读取权限。只添加指定文件或目录时，应用使用系统授予的访问权。在线搜索会把查询发给已启用的服务。默认无广告、无统计、无麦克风访问。闹钟使用独立的通知与精确计时授权。",
                Modifier.pad(),
                color = faint,
            )
            Option("在系统中管理权限", mark = Mark.Settings) {
                m.app.startActivity(
                    android.content
                        .Intent(
                            android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            android.net.Uri.fromParts("package", m.app.packageName, null),
                        )
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
        section("高级设置", "无效文件 失效检查") { InvalidFiles() }
        section("关于应用", "音乐室许可版本隐私") {
            Text("音乐室  ·  0.1.0\n免费开源，无广告，无账号。音乐索引、播放历史和偏好仅保存在本机。", Modifier.pad(), color = faint)
            Licenses()
        }
    }
}
