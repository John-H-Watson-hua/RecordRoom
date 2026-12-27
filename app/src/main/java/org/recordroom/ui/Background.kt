package org.recordroom.ui

import android.graphics.BitmapFactory
import android.util.AtomicFile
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
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import java.io.File
import kotlinx.coroutines.*
import org.recordroom.*
import org.recordroom.core.*
import org.recordroom.data.*
import org.recordroom.playback.*

@Composable
fun BackgroundChooser() {
    val m = vm
    val scope = rememberCoroutineScope()
    val picker =
        rememberLauncherForActivityResult(OpenDocument()) { uri ->
            if (uri != null)
                scope.launch {
                    runCatching {
                            withContext(Dispatchers.IO) {
                                val input =
                                    requireNotNull(m.app.contentResolver.openInputStream(uri))
                                        .limited(12 * 1024 * 1024)
                                val options =
                                    BitmapFactory.Options().apply { inJustDecodeBounds = true }
                                BitmapFactory.decodeByteArray(input, 0, input.size, options)
                                require(options.outWidth > 0 && options.outHeight > 0)
                                options.inJustDecodeBounds = false
                                while (
                                    maxOf(options.outWidth, options.outHeight) /
                                        options.inSampleSize > 1600
                                ) options.inSampleSize *= 2
                                val bmp =
                                    requireNotNull(
                                        BitmapFactory.decodeByteArray(input, 0, input.size, options)
                                    )
                                val file = AtomicFile(File(m.app.filesDir, "backdrop.jpg"))
                                val out = file.startWrite()
                                try {
                                    require(
                                        bmp.compress(
                                            android.graphics.Bitmap.CompressFormat.JPEG,
                                            86,
                                            out,
                                        )
                                    )
                                    file.finishWrite(out)
                                } catch (e: Exception) {
                                    file.failWrite(out)
                                    throw e
                                }
                            }
                        }
                        .onSuccess { m.pref("backgroundImage", System.currentTimeMillis()) }
                        .onFailure { m.tell("请选择 12 MB 内的有效图片") }
                }
        }
    Option("选择播放背景", "保存缩小后的本机副本，不随主题或备份导出", Mark.Browse) { picker.launch(arrayOf("image/*")) }
    if (lib.pref("backgroundImage") != "") {
        Option("清除背景图片", mark = Mark.Close) {
            m.app.writer.launch {
                AtomicFile(File(m.app.filesDir, "backdrop.jpg")).delete()
                m.pref("backgroundImage", "")
            }
        }
    }
}

@Composable
fun BoxScope.PictureBackground() {
    val m = vm
    val l = lib
    val key = l.pref("backgroundImage")
    if (key.isBlank()) return
    val img by
        produceState<ImageBitmap?>(null, key) {
            value =
                withContext(Dispatchers.IO) {
                    BitmapFactory.decodeFile(File(m.app.filesDir, "backdrop.jpg").path)
                        ?.asImageBitmap()
                }
        }
    img?.let {
        Image(it, null, Modifier.matchParentSize().alpha(.29f), contentScale = ContentScale.Crop)
    }
}

@Composable
fun Licenses() {
    val m = vm
    var which by rememberSaveableText()
    Option("Apache License 2.0", mark = Mark.Browse) { which = "LICENSE.txt" }
    Option("开源组件", mark = Mark.List) { which = "THIRD_PARTY.md" }
    if (which != "") {
        val lines =
            remember(which) { m.app.assets.open(which).bufferedReader().use { it.readLines() } }
        AlertDialog(
            onDismissRequest = { which = "" },
            title = { Text("开放源代码许可") },
            text = { LazyColumn { items(lines) { Text(it, fontSize = 12.sp) } } },
            confirmButton = { TextButton({ which = "" }) { Text("关闭") } },
        )
    }
}
