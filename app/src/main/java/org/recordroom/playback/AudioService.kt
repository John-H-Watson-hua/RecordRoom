package org.recordroom.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.recordroom.*
import org.recordroom.core.*
import org.recordroom.data.Library

fun Song.mediaItem() =
    MediaItem.Builder()
        .setMediaId(uri)
        .setUri(uri)
        .setMediaMetadata(
            MediaMetadata.Builder().setTitle(title).setArtist(artist).setAlbumTitle(album).build()
        )
        .build()

fun Player.setOrder(mode: Int) {
    shuffleModeEnabled = mode == 3
    repeatMode =
        when (mode) {
            1,
            3 -> Player.REPEAT_MODE_ALL
            2 -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
}

fun Player.order() =
    if (shuffleModeEnabled) 3
    else
        when (repeatMode) {
            Player.REPEAT_MODE_ALL -> 1
            Player.REPEAT_MODE_ONE -> 2
            else -> 0
        }

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class AudioService : MediaSessionService(), Player.Listener {
    private val app
        get() = application as RoomApp

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val meter = Meter()
    lateinit var effects: Effects
    private lateinit var player: ExoPlayer
    private lateinit var session: MediaSession
    private var restored = false
    private var counted = false
    private var fadeMs = 0L
    var deadline = 0L
    var endOfTrack = false
        set(value) {
            field = value
            player.pauseAtEndOfMediaItems = value
        }

    var pointA = -1L
    var pointB = -1L
    var alternatives: List<Song> = emptyList()
    var lastError = ""

    override fun onCreate() {
        super.onCreate()
        player =
            ExoPlayer.Builder(this, MeterRenderers(this, meter))
                .setMediaSourceFactory(
                    androidx.media3.exoplayer.source.DefaultMediaSourceFactory(
                        androidx.media3.datasource.DefaultDataSource.Factory(
                            this,
                            app.streamStore.factory,
                        )
                    )
                )
                .setAudioAttributes(AudioAttributes.DEFAULT, true)
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_LOCAL)
                .build()
        player.addListener(this)
        val open =
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        session = MediaSession.Builder(this, player).setSessionActivity(open).build()
        effects = Effects(app, player)
        effects.start()
        app.audio = this
        scope.launch {
            val library = app.db.state.first { it.ready }
            val saved =
                withContext(Dispatchers.IO) { app.db.snapshot() }.available(library.byId.keys)
            if (player.mediaItemCount == 0) {
                player.setOrder(saved.mode)
                if (saved.uris.isNotEmpty())
                    player.setMediaItems(
                        saved.uris.map { library.byId.getValue(it).mediaItem() },
                        saved.index,
                        saved.position,
                    )
            }
            restored = true
            save()
            app.db.state.collect { applyOptions(it) }
        }
        scope.launch {
            var last = 0L
            while (isActive) {
                val now = System.currentTimeMillis()
                if (deadline > 0 && now >= deadline) {
                    player.pause()
                    deadline = 0
                }
                if (player.isPlaying) {
                    if (fadeMs > 0) applyFade()
                    if (pointB > pointA && pointA >= 0 && player.currentPosition >= pointB)
                        player.seekTo(pointA)
                    if (now - last > 5000) {
                        save()
                        last = now
                    }
                }
                delay(
                    when {
                        pointB >= 0 && player.isPlaying -> 70L
                        fadeMs > 0 && player.isPlaying -> 60L
                        else -> 1000L
                    }
                )
            }
        }
    }

    private fun applyFade() {
        val duration = player.duration
        val pos = player.currentPosition
        val value =
            if (fadeMs == 0L || duration <= 0 || pointB >= 0) 1f
            else (minOf(pos, duration - pos).coerceAtLeast(0).toFloat() / fadeMs).coerceIn(0f, 1f)
        if (
            kotlin.math.abs(player.volume - value) > .003f ||
                (player.volume != value && value == 1f)
        )
            player.volume = value
    }

    private fun applyOptions(l: Library) {
        fadeMs = l.number("fade", 0).coerceIn(0, 10) * 1000L
        applyFade()
        effects.apply(l)
        player.setHandleAudioBecomingNoisy(l.flag("unplug", true))
        player.playbackParameters =
            PlaybackParameters(
                l.number("speed", 100).coerceIn(50, 200) / 100f,
                l.number("pitch", 100).coerceIn(50, 200) / 100f,
            )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    fun pauseForAlarm() {
        player.pause()
    }

    fun save() {
        if (!restored) return
        val s =
            Snapshot(
                List(player.mediaItemCount) { player.getMediaItemAt(it).mediaId },
                player.currentMediaItemIndex,
                player.currentPosition,
                player.order(),
            )
        app.write(false) { save(s) }
    }

    override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
        counted = false
        pointA = -1
        pointB = -1
        lastError = ""
    }

    override fun onPlayWhenReadyChanged(ready: Boolean, reason: Int) {
        if (!ready && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM)
            endOfTrack = false
    }

    override fun onEvents(p: Player, events: Player.Events) {
        if (p.isPlaying && fadeMs > 0) applyFade()
        if (p.playbackState == Player.STATE_ENDED && endOfTrack) endOfTrack = false
        if (p.isPlaying && !counted) {
            counted = true
            p.currentMediaItem?.mediaId?.let { id -> app.write { played(id) } }
        }
        if (
            events.containsAny(
                Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_IS_PLAYING_CHANGED,
                Player.EVENT_POSITION_DISCONTINUITY,
                Player.EVENT_REPEAT_MODE_CHANGED,
                Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                Player.EVENT_TIMELINE_CHANGED,
            )
        )
            save()
    }

    override fun onPlayerError(error: PlaybackException) {
        if (alternatives.isNotEmpty() && player.mediaItemCount == 1) {
            val old = app.db.state.value.byId[player.currentMediaItem?.mediaId]
            val next = alternatives.first()
            alternatives = alternatives.drop(1)
            if (old?.key == next.key && old.uri != next.uri) {
                val resume = player.currentPosition
                scope.launch {
                    player.setMediaItem(next.mediaItem(), resume)
                    player.prepare()
                    player.play()
                }
                app.tell("正在切换至 " + next.folder)
                return
            }
        }
        lastError = "无法播放，请检查文件授权、格式或网络"
        app.tell(lastError)
    }

    override fun onDestroy() {
        save()
        scope.cancel()
        app.audio = null
        effects.close()
        player.removeListener(this)
        session.release()
        player.release()
        super.onDestroy()
    }
}
