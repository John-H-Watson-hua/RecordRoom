@file:Suppress("DEPRECATION")

package org.recordroom.playback

import android.media.*
import android.media.audiofx.*
import android.os.Handler
import android.os.Looper
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import org.recordroom.RoomApp
import org.recordroom.data.Library

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class Effects(private val app: RoomApp, private val player: ExoPlayer) :
    AudioDeviceCallback(), Player.Listener {
    private val manager = app.getSystemService(AudioManager::class.java)
    private var eq: Equalizer? = null
    private var bass: BassBoost? = null
    private var virtual: Virtualizer? = null
    private var route = ""
    private var prefs = Library()
    private var session = 0
    private var initial = true
    var devices = ""
    var freq = emptyList<Int>()
    var levels = -1000..1000
    var unsupported = ""
    val format: String
        get() =
            player.audioFormat?.let {
                "${it.sampleMimeType ?: ""} · ${it.sampleRate} Hz · ${it.channelCount} 声道"
            } ?: "播放后显示输入格式"

    fun start() {
        player.addListener(this)
        manager.registerAudioDeviceCallback(this, Handler(Looper.getMainLooper()))
        probe()
        onAudioSessionIdChanged(player.audioSessionId)
    }

    private fun probe() {
        val outputs = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val wired =
            outputs.firstOrNull {
                it.type in
                    listOf(
                        AudioDeviceInfo.TYPE_WIRED_HEADSET,
                        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                    )
            }
        val usb =
            outputs.firstOrNull {
                it.type in
                    listOf(
                        AudioDeviceInfo.TYPE_USB_HEADSET,
                        AudioDeviceInfo.TYPE_USB_DEVICE,
                        AudioDeviceInfo.TYPE_USB_ACCESSORY,
                    )
            }
        val bt =
            outputs.firstOrNull { it.type in listOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, 26, 27) }
        val next =
            when {
                usb != null -> "USB"
                wired != null -> "有线"
                bt != null -> "蓝牙"
                else -> "内置"
            }
        val target = usb ?: wired ?: bt
        devices = next + " · " + (target?.productName ?: android.os.Build.MODEL)
        if (
            !initial &&
                route == "内置" &&
                next != "内置" &&
                prefs.flag("plug") &&
                player.mediaItemCount > 0 &&
                !player.playWhenReady &&
                player.playbackState == Player.STATE_READY
        )
            player.play()
        if (route != next) {
            route = next
            apply(prefs)
        }
        initial = false
    }

    override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = probe()

    override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = probe()

    override fun onAudioSessionIdChanged(audioSessionId: Int) {
        if (session == audioSessionId) return
        release()
        session = audioSessionId
        if (session <= 0) return
        eq = runCatching { Equalizer(0, session) }.getOrNull()
        eq?.let { e ->
            runCatching {
                freq = List(e.numberOfBands.toInt()) { e.getCenterFreq(it.toShort()) / 1000 }
                levels = e.bandLevelRange.first().toInt()..e.bandLevelRange.last().toInt()
            }
        }
        bass = runCatching { BassBoost(0, session) }.getOrNull()
        virtual = runCatching { Virtualizer(0, session) }.getOrNull()
        apply(prefs)
    }

    fun profile(l: Library = prefs) = if (l.flag("perRoute")) route else "通用"

    fun apply(l: Library) {
        prefs = l
        val p = profile()
        val errors = mutableListOf<String>()
        val on = l.flag("eq")
        runCatching {
                eq?.let { e ->
                    if (on)
                        freq.indices.forEach { i ->
                            e.setBandLevel(
                                i.toShort(),
                                l.number("band$p$i", 0).coerceIn(levels).toShort(),
                            )
                        }
                    e.enabled = on
                } ?: errors.add("均衡器")
            }
            .onFailure { errors.add("均衡器") }
        runCatching {
                bass?.let {
                    val v = l.number("bass$p", 0).coerceIn(0, 1000)
                    if (it.strengthSupported) it.setStrength(v.toShort())
                    it.enabled = on && v > 0
                } ?: errors.add("低音")
            }
            .onFailure { errors.add("低音") }
        runCatching {
                virtual?.let {
                    val v = l.number("space$p", 0).coerceIn(0, 1000)
                    if (it.strengthSupported) it.setStrength(v.toShort())
                    it.enabled = on && v > 0
                } ?: errors.add("虚拟环绕")
            }
            .onFailure { errors.add("虚拟环绕") }
        unsupported = errors.joinToString()
    }

    private fun release() {
        eq?.release()
        bass?.release()
        virtual?.release()
        eq = null
        bass = null
        virtual = null
        freq = emptyList()
    }

    fun close() {
        manager.unregisterAudioDeviceCallback(this)
        player.removeListener(this)
        release()
    }
}
