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

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun StorageSettings() {
    val m = vm
    val l = lib
    Fold("下载与播放缓存") {
        SwitchRow("允许边听边缓存", "cache")
        Text(
            "仅缓存自定义音源标明允许下载的音频。空间不足时淘汰最久未访问的缓存。永久下载由曲目菜单另存。",
            Modifier.pad(),
            fontSize = 13.sp,
            color = faint,
        )
        if (l.flag("cache")) Range("缓存容量", "cacheMB", 32, 2048, 256, " MB", 32)
        SwitchRow("仅在 Wi-Fi 下开始下载", "wifiOnly", true)
        Option("清空播放缓存", "保留手动下载的文件", Mark.Close) {
            m.app.writer.launch {
                val success = runCatching { m.app.streamStore.clear() }.getOrDefault(false)
                m.tell(if (success) "缓存已清空" else "请先停止在线播放再试")
            }
        }
    }
}
