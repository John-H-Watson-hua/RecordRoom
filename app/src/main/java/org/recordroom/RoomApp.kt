package org.recordroom

import android.app.Application
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableSharedFlow
import org.recordroom.data.*
import org.recordroom.playback.AudioService

class RoomApp : Application() {
    val ringing = kotlinx.coroutines.flow.MutableStateFlow(false)
    val db by lazy { LibraryDb(this) }
    val streamStore by lazy { org.recordroom.playback.StreamStore(this) }
    val catalog by lazy { org.recordroom.sources.Catalog(this) }
    val scanner by lazy { Scanner(this) }
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 12)
    var audio: AudioService? = null
    @OptIn(ExperimentalCoroutinesApi::class)
    val writer = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    override fun onCreate() {
        super.onCreate()
        write {}
    }

    fun tell(text: String) {
        messages.tryEmit(text)
    }

    fun write(refresh: Boolean = true, block: LibraryDb.() -> Unit) =
        writer.launch {
            try {
                db.block()
                if (refresh) db.refresh()
            } catch (e: Exception) {
                tell("本地数据操作失败，请检查文件或存储空间")
            }
        }
}
