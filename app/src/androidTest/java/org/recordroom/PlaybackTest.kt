package org.recordroom

import android.content.ComponentName
import androidx.media3.common.*
import androidx.media3.session.*
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.*
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.recordroom.playback.*

/** Run only on a disposable test device. Uses locally generated silence, no media permission. */
class PlaybackTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext as RoomApp

    private fun main(f: () -> Unit) = ins.runOnMainSync { f() }

    @Test
    fun playPauseSeekRepeatAndSkip() {
        val file = File(app.cacheDir, "session-test.wav")
        val n = 16000 * 20 * 2
        val buf = ByteBuffer.allocate(n + 44).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray())
            .putInt(36 + n)
            .put("WAVEfmt ".toByteArray())
            .putInt(16)
            .putShort(1)
            .putShort(1)
            .putInt(16000)
            .putInt(32000)
            .putShort(2)
            .putShort(16)
            .put("data".toByteArray())
            .putInt(n)
        file.writeBytes(buf.array())
        val ctl =
            MediaController.Builder(
                    app,
                    SessionToken(app, ComponentName(app, AudioService::class.java)),
                )
                .setApplicationLooper(android.os.Looper.getMainLooper())
                .buildAsync()
                .get(10, TimeUnit.SECONDS)
        fun await(predicate: () -> Boolean) {
            repeat(120) {
                var result = false
                main { result = predicate() }
                if (result) return
                Thread.sleep(60)
            }
            fail("media session timed out")
        }
        try {
            val items =
                List(2) {
                    MediaItem.Builder()
                        .setMediaId("test-$it")
                        .setUri(android.net.Uri.fromFile(file))
                        .build()
                }
            main {
                ctl.setMediaItems(items)
                ctl.prepare()
                ctl.play()
            }
            await { ctl.isPlaying && ctl.currentPosition > 350 }
            main {
                ctl.pause()
                ctl.setOrder(2)
                ctl.seekTo(5400L)
            }
            await { !ctl.isPlaying && ctl.order() == 2 && ctl.currentPosition in 5200L..5700L }
            main {
                ctl.setOrder(1)
                ctl.seekToNextMediaItem()
                ctl.play()
            }
            await { ctl.isPlaying && ctl.currentMediaItemIndex == 1 && ctl.mediaItemCount == 2 }
            main { ctl.moveMediaItem(1, 0) }
            await { ctl.currentMediaItem?.mediaId == "test-1" && ctl.currentMediaItemIndex == 0 }
        } finally {
            main {
                ctl.pause()
                ctl.clearMediaItems()
                ctl.release()
            }
            file.delete()
        }
    }
}
