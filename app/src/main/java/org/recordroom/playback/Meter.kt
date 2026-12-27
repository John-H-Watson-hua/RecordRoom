package org.recordroom.playback

import android.content.Context
import androidx.media3.common.C
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.*
import java.nio.*
import kotlin.math.*

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class MeterRenderers(context: Context, private val meter: Meter) :
    DefaultRenderersFactory(context) {
    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean,
    ): AudioSink =
        DefaultAudioSink.Builder(context)
            .setAudioProcessors(arrayOf(TeeAudioProcessor(meter)))
            .build()
}

// Tap only our own decoded audio. Never request microphone or global audio capture.
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class Meter : TeeAudioProcessor.AudioBufferSink {
    @Volatile var active = false
    @Volatile var samples = FloatArray(512)
    private var channels = 0
    private var next = 0L

    override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
        channels = if (encoding == C.ENCODING_PCM_16BIT) channelCount else 0
        samples = FloatArray(512)
    }

    override fun handleBuffer(buffer: ByteBuffer) {
        if (!active || channels <= 0 || System.nanoTime() < next) return
        val n = min(512, buffer.remaining() / (2 * channels))
        if (n < 64) return
        next = System.nanoTime() + 32_000_000L
        val pcm = buffer.order(ByteOrder.nativeOrder())
        val a = FloatArray(512)
        for (i in 0 until n) a[i] = pcm.getShort(buffer.position() + i * channels * 2) / 32768f
        samples = a
    }
}

// Hann-windowed, logarithmically spaced frequency bins. Runs off the audio thread.
fun spectrum(a: FloatArray): FloatArray =
    FloatArray(48) { bin ->
        val k = 1.0 * 240.0.pow(bin / 47.0)
        val factor = 2 * cos(2 * PI * k / a.size)
        var last = 0.0
        var prev = 0.0
        for (i in a.indices) {
            val v = a[i] * (.5 - .5 * cos(2 * PI * i / a.size)) + factor * last - prev
            prev = last
            last = v
        }
        (ln(1 + sqrt(max(0.0, last * last + prev * prev - factor * last * prev))) * .24).toFloat()
    }
