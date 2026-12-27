package org.recordroom

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.*
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.*
import org.recordroom.core.*
import org.recordroom.data.*
import org.recordroom.playback.*

data class Now(
    val queue: List<String> = emptyList(),
    val index: Int = 0,
    val playing: Boolean = false,
    val mode: Int = 0,
    val buffering: Boolean = false,
) {
    val id
        get() = queue.getOrNull(index)
}

class PlayerModel(application: Application) : AndroidViewModel(application), Player.Listener {
    val app = application as RoomApp
    val library = app.db.state
    val audio
        get() = app.audio

    val lib
        get() = library.value

    var busy by mutableStateOf(false)
    var now by mutableStateOf(Now())
    var position by mutableLongStateOf(0)
    var duration by mutableLongStateOf(0)
    var remaining by mutableLongStateOf(0)
    private val future =
        MediaController.Builder(
                app,
                SessionToken(app, ComponentName(app, AudioService::class.java)),
            )
            .buildAsync()
    var controller: MediaController? = null

    init {
        future.addListener(
            {
                runCatching {
                        controller = future.get()
                        controller?.addListener(this)
                        sync()
                    }
                    .onFailure { tell("播放服务连接失败，请重启应用") }
            },
            androidx.core.content.ContextCompat.getMainExecutor(app),
        )
    }

    override fun onEvents(player: Player, events: Player.Events) = sync()

    private fun sync() {
        controller?.run {
            now =
                Now(
                    List(mediaItemCount) { getMediaItemAt(it).mediaId },
                    currentMediaItemIndex,
                    isPlaying,
                    order(),
                    playbackState == Player.STATE_BUFFERING && playWhenReady,
                )
            tick()
        }
    }

    fun tick() {
        controller?.run {
            position = currentPosition.coerceAtLeast(0)
            this@PlayerModel.duration = durationValue(this)
            remaining = ((audio?.deadline ?: 0) - System.currentTimeMillis()).coerceAtLeast(0)
        }
    }

    private fun durationValue(p: Player) =
        p.duration.takeIf { it > 0 } ?: lib.byId[now.id]?.duration ?: 0

    fun tell(text: String) = app.tell(text)

    fun pref(key: String, value: Any) {
        app.write { put(key, value) }
    }

    fun star(song: Song) {
        app.write { update(song.uri, "star" to !song.star) }
    }

    fun toggle() {
        controller?.run {
            if (isPlaying || (playWhenReady && playbackState == Player.STATE_BUFFERING)) pause()
            else {
                if (playbackState == Player.STATE_ENDED) seekToDefaultPosition(0)
                prepare()
                play()
            }
        }
    }

    fun play(songs: List<Song>, index: Int = 0, alternatives: List<Song> = emptyList()) {
        audio?.alternatives = alternatives
        if (songs.isEmpty()) return
        controller?.run {
            setMediaItems(songs.map { it.mediaItem() }, index.coerceIn(songs.indices), 0)
            prepare()
            play()
        } ?: tell("播放服务正在连接")
    }

    fun enqueue(song: Song, next: Boolean) {
        controller?.run {
            if (next && mediaItemCount > 0)
                addMediaItem(currentMediaItemIndex + 1, song.mediaItem())
            else addMediaItem(song.mediaItem())
            tell(if (next) "已设为下一首" else "已加入队列")
        }
    }

    fun step(delta: Int) {
        controller?.run {
            if (mediaItemCount == 0) return
            if (delta > 0 && hasNextMediaItem()) seekToNextMediaItem()
            else if (delta < 0 && hasPreviousMediaItem()) seekToPreviousMediaItem()
            else seekToDefaultPosition(if (delta > 0) 0 else mediaItemCount - 1)
            prepare()
            play()
        }
    }

    fun ingest(silent: Boolean = false, block: Scanner.() -> Pair<List<Song>, Int>) {
        if (busy) {
            tell("扫描仍在进行")
            return
        }
        busy = true
        viewModelScope.launch {
            try {
                val (songs, bad) = withContext(Dispatchers.IO) { app.scanner.block() }
                app.write { add(songs) }.join()
                if (!silent || bad > 0)
                    tell("读取 ${songs.size} 首" + if (bad > 0) "，跳过 $bad 个不可读文件" else "")
            } catch (e: Exception) {
                tell("读取失败，请检查文件或目录授权")
            } finally {
                busy = false
            }
        }
    }

    fun scan(silent: Boolean = false) = ingest(silent) { media() to 0 }

    fun files(uris: List<Uri>) = ingest {
        val items =
            uris.mapNotNull {
                remember(it)
                runCatching { file(it) }.getOrNull()
            }
        items to uris.size - items.size
    }

    fun tree(uri: Uri) = ingest {
        remember(uri)
        tree(uri)
    }

    override fun onCleared() {
        controller?.removeListener(this)
        MediaController.releaseFuture(future)
    }
}
