package org.recordroom.playback

import android.app.*
import android.content.*
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.*
import androidx.core.app.NotificationCompat
import androidx.core.net.toUri
import java.time.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import org.recordroom.*

data class Alarm(
    val hour: Int,
    val minute: Int,
    val song: String,
    val playlist: String,
    val days: Set<Int>,
    val volume: Int,
) {
    init {
        require(hour in 0..23 && minute in 0..59 && volume in 1..100 && days.all { it in 1..7 })
    }

    fun next(now: ZonedDateTime = ZonedDateTime.now()): Long {
        var t = now.withHour(hour).withMinute(minute).withSecond(0).withNano(0)
        while (t <= now || (days.isNotEmpty() && t.dayOfWeek.value !in days)) t = t.plusDays(1)
        return t.toInstant().toEpochMilli()
    }

    fun json() =
        JSONObject()
            .put("hour", hour)
            .put("minute", minute)
            .put("song", song)
            .put("playlist", playlist)
            .put("week", days.joinToString(","))
            .put("volume", volume)
            .toString()
}

fun alarmOf(raw: String): Alarm? =
    runCatching {
            JSONObject(raw).run {
                Alarm(
                    getInt("hour"),
                    getInt("minute"),
                    getString("song"),
                    getString("playlist"),
                    getString("week").split(",").mapNotNull { it.toIntOrNull() }.toSet(),
                    getInt("volume"),
                )
            }
        }
        .getOrNull()

object AlarmPlan {
    private const val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

    fun allowed(c: Context) =
        Build.VERSION.SDK_INT < 31 ||
            c.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    fun open(c: Context): PendingIntent =
        PendingIntent.getActivity(c, 71, Intent(c, MainActivity::class.java), flags)

    private fun ring(c: Context, snooze: Boolean) =
        PendingIntent.getForegroundService(
            c,
            if (snooze) 73 else 72,
            Intent(c, RingService::class.java).setAction(if (snooze) "repeat" else "ring"),
            flags,
        )

    fun cancel(c: Context) {
        val manager = c.getSystemService(AlarmManager::class.java)
        manager.cancel(ring(c, false))
        manager.cancel(ring(c, true))
    }

    fun schedule(c: Context, a: Alarm, snooze: Boolean = false) {
        require(allowed(c))
        val whenMs = if (snooze) System.currentTimeMillis() + 5 * 60000 else a.next()
        c.getSystemService(AlarmManager::class.java)
            .setAlarmClock(AlarmManager.AlarmClockInfo(whenMs, open(c)), ring(c, snooze))
    }
}

class AlarmBoot : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (
            intent.action != Intent.ACTION_BOOT_COMPLETED &&
                intent.action != Intent.ACTION_TIMEZONE_CHANGED &&
                intent.action != Intent.ACTION_TIME_CHANGED
        )
            return
        val task = goAsync()
        val app = context.applicationContext as RoomApp
        app.writer.launch {
            try {
                val a = alarmOf(app.db.state.value.pref("alarm"))
                if (a != null && AlarmPlan.allowed(app)) AlarmPlan.schedule(app, a)
            } finally {
                task.finish()
            }
        }
    }
}

class RingService : Service() {
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val app
        get() = application as RoomApp

    private var sound: MediaPlayer? = null
    private var alarm: Alarm? = null
    private var list = emptyList<String>()
    private var index = 0

    override fun onBind(intent: Intent?) = null

    private fun command(action: String) =
        PendingIntent.getService(
            this,
            if (action == "stop") 74 else 75,
            Intent(this, RingService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE,
        )

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            "stop",
            "snooze" -> {
                if (intent.action == "snooze")
                    alarm?.let { runCatching { AlarmPlan.schedule(this, it, true) } }
                else finishAlarm()
                stopSelf()
                return START_NOT_STICKY
            }
        }
        val channel =
            NotificationChannel("alarm", "音乐闹钟", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
            }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        val note =
            NotificationCompat.Builder(this, "alarm")
                .setSmallIcon(R.drawable.record)
                .setContentTitle("音乐闹钟")
                .setContentText("点击停止或稍后再响")
                .setOngoing(true)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setContentIntent(AlarmPlan.open(this))
                .addAction(0, "贪睡 5 分钟", command("snooze"))
                .addAction(0, "停止", command("stop"))
                .build()
        startForeground(381, note)
        scope.launch {
            val l = app.db.state.first { it.ready }
            val a = alarmOf(l.pref("alarm"))
            if (a == null) {
                stopSelf()
                return@launch
            }
            app.ringing.value = true
            alarm = a
            if (a.days.isNotEmpty() && intent?.action != "repeat")
                runCatching { AlarmPlan.schedule(this@RingService, a) }
            list =
                (if (a.playlist.isNotEmpty()) l.lists[a.playlist].orEmpty() else listOf(a.song))
                    .filter { it.startsWith("content://") && it in l.byId }
            app.audio?.pauseForAlarm()
            play(false)
            delay(10 * 60000)
            finishAlarm()
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun finishAlarm() {
        if (alarm?.days?.isEmpty() == true) app.write { put("alarm", "") }
    }

    private fun play(fallback: Boolean) {
        sound?.release()
        val p = MediaPlayer()
        sound = p
        val uri =
            if (fallback || list.isEmpty())
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            else list[index % list.size].toUri()
        runCatching {
                p.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                p.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK)
                p.setDataSource(this, uri)
                val ratio = (alarm?.volume ?: 65) / 100f
                p.setVolume(ratio, ratio)
                p.isLooping = fallback || list.size <= 1
                p.setOnCompletionListener {
                    index++
                    play(false)
                }
                p.setOnErrorListener { _, _, _ ->
                    if (!fallback) play(true) else stopSelf()
                    true
                }
                p.setOnPreparedListener { it.start() }
                p.prepareAsync()
            }
            .onFailure { if (!fallback) play(true) else stopSelf() }
    }

    override fun onDestroy() {
        app.ringing.value = false
        scope.cancel()
        sound?.release()
        super.onDestroy()
    }
}
