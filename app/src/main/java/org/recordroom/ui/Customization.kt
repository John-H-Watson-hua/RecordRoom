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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import org.json.*
import org.recordroom.*
import org.recordroom.core.*
import org.recordroom.data.*
import org.recordroom.playback.*
import org.recordroom.sources.*

@Composable
fun Fold(label: String, children: @Composable () -> Unit) {
    var expand by rememberSaveable { mutableStateOf(false) }
    Option(label, mark = if (expand) Mark.Up else Mark.Down) { expand = !expand }
    if (expand) children()
}

@Composable
fun Appearance() {
    val m = vm
    val l = lib
    Choices(styles, style(l)) { m.pref("style", it) }
    Fold("封面、配色与动画") {
        SwitchRow("封面自动取色", "extract", true)
        SwitchRow("非必要动画", "motion", true)
        val colors = listOf(0xffc93f26, 0xffae3a63, 0xff1a796b, 0xff3861a8, 0xff805195, 0xff86551e)
        Row(Modifier.pad(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            colors.forEach { c ->
                Box(
                    Modifier.size(38.dp).clip(CircleShape).background(Color(c)).clickable {
                        m.pref("color", c.toInt())
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    if (l.number("color", colors[0].toInt()) == c.toInt())
                        Glyph(Mark.Check, 19, Color.White)
                }
            }
        }
        Choices(enumTheme.getValue("font"), l.pref("font", "系统")) { m.pref("font", it) }
        Range("界面字号", "fontSize", 80, 125, 100, "%")
        Range("背景色浓度", "tint", 0, 60, 26, "%")
        Range("封面圆角", "radius", 0, 48, 22)
        Range("封面大小", "coverSize", 50, 100, 85)
        Range("播放按钮", "controlSize", 55, 95, 74)
        Range("背景模糊 · Android 12 起", "blur", 0, 64, 32)
        Range("旋转速度", "spin", 25, 200, 100, "%")
        Choices(
            listOf("琥珀", "松绿", "银灰"),
            when (l.number("skin", 0)) {
                0xff538d79.toInt() -> "松绿"
                0xffbcbcbf.toInt() -> "银灰"
                else -> "琥珀"
            },
        ) {
            m.pref(
                "skin",
                when (it) {
                    "松绿" -> 0xff538d79
                    "银灰" -> 0xffbcbcbf
                    else -> 0xffd7ab51
                }.toInt(),
            )
        }
        Choices(enumTheme.getValue("visual"), l.pref("visual", "环形")) { m.pref("visual", it) }
        Range("可视化灵敏度", "gain", 25, 500, 150, "%")
    }
}

@Composable
fun ThemeSettings() {
    val m = vm
    val l = lib
    var editing by remember { mutableStateOf(false) }
    if (editing) Editor { editing = false }
    Option("编辑播放布局", "编辑大封面区域内的图层、位置和动画", Mark.Settings) { editing = true }
    if ("layout" in l.prefs) SwitchRow("使用自定义大封面布局", "customLayout")
    fun apply(data: Map<String, String>) {
        m.app.write {
            transaction {
                themeKeys.forEach { delete("prefs", "key=?", arrayOf(it)) }
                data.forEach { (k, v) -> put(k, v) }
            }
        }
    }
    JsonFiles("主题", { exportTheme(l) }) { value -> apply(readTheme(value)) }
    Option("恢复默认主题") { apply(emptyMap()) }
}

@Composable
fun JsonFiles(label: String, export: () -> String, import: (String) -> Unit) {
    val m = vm
    val scope = rememberCoroutineScope()
    val load =
        rememberLauncherForActivityResult(OpenDocument()) { uri ->
            if (uri != null)
                scope.launch {
                    runCatching {
                            import(
                                withContext(Dispatchers.IO) {
                                    m.app.scanner.readText(uri, 1024 * 1024)
                                }
                            )
                        }
                        .onSuccess { m.tell("已导入$label") }
                        .onFailure { m.tell("文件无效或版本不兼容") }
                }
        }
    val save =
        rememberLauncherForActivityResult(CreateDocument("application/json")) { uri ->
            if (uri != null)
                scope.launch {
                    runCatching {
                            val data = export()
                            withContext(Dispatchers.IO) {
                                requireNotNull(m.app.contentResolver.openOutputStream(uri, "wt"))
                                    .use { it.write(data.toByteArray()) }
                            }
                        }
                        .onSuccess { m.tell("已导出$label") }
                        .onFailure { m.tell("导出失败") }
                }
        }
    Row(Modifier.pad()) {
        TextButton({ load.launch(arrayOf("*/*")) }) { Text("导入$label") }
        TextButton({ save.launch("$label.json") }) { Text("导出$label") }
    }
}

@Composable
fun SourceFiles() {
    val m = vm
    val l = lib
    JsonFiles(
        "音源",
        {
            JSONObject()
                .put("version", 1)
                .put("sources", JSONArray(l.origins().encoded()))
                .toString(2)
        },
    ) { data ->
        val obj = JSONObject(data)
        require(obj.getInt("version") == 1)
        val fresh = origins(obj.getJSONArray("sources").toString()).map { it.copy(enabled = false) }
        val all = (l.origins() + fresh).distinctBy { it.id }
        require(all.size <= 16)
        m.pref("sources", all.encoded())
    }
}
