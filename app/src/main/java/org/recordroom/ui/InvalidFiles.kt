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
import androidx.core.net.toUri
import kotlinx.coroutines.*
import org.recordroom.*
import org.recordroom.core.*
import org.recordroom.data.*
import org.recordroom.playback.*

@Composable
fun InvalidFiles() {
    val m = vm
    val n = nav
    val l = lib
    var bad by remember { mutableStateOf<List<Song>?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Option("检查无效文件", "逐个检查本地文件能否打开。不会自动移除。网盘提供方可能联网。", Mark.Search) {
        if (!busy)
            scope.launch {
                busy = true
                bad =
                    withContext(Dispatchers.IO) {
                        l.songs.filter { s ->
                            ensureActive()
                            s.origin.isBlank() &&
                                !runCatching {
                                        m.app.contentResolver
                                            .openAssetFileDescriptor(s.uri.toUri(), "r")
                                            ?.use { true } == true
                                    }
                                    .getOrDefault(false)
                        }
                    }
                busy = false
            }
    }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    bad?.filter { it.uri in l.byId }
        ?.let { items ->
            Line("不可读文件 · ${items.size}", Modifier.pad())
            items.forEach { s ->
                Option(s.title, "从资料库移除", Mark.Close) {
                    n.song = s
                    n.sheet = "从资料库移除"
                }
            }
        }
}
