package app.boostz.hearing

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import androidx.compose.runtime.Immutable
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.boostz.I18n
import app.boostz.K
import app.boostz.MainActivity
import app.boostz.R
import app.boostz.audio.Analyzer
import app.boostz.audio.BASS_MAX_DB
import app.boostz.audio.Devices
import app.boostz.audio.Dsp
import app.boostz.audio.EqEngine
import app.boostz.compat.Notifs
import app.boostz.get
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

@Immutable
data class HearingStatus(
    val index: Int = 0,
    val level: Exposure.Level = Exposure.Level.NORMAL,
    val playing: Boolean = false,
    /** Niveaux numériques du signal analysé (dBFS), ou null si l'analyse ne tourne pas. */
    val rmsDbfs: Float? = null,
    val peakDbfs: Float? = null,
    val listenedMinutes: Int = 0,
    val volumePercent: Int = 0,
    val breakDue: Boolean = false
)

/**
 * Protection auditive (gratuite). Fonctionne aussi en Bluetooth, sans autorisation :
 * volume système + boost + durée d'écoute. Si l'analyseur tourne (écran ouvert), le niveau
 * numérique du signal est affiché et peut relever l'indice. Rien ici n'est une mesure en dB SPL.
 */
object HearingMonitor {
    private val _status = MutableStateFlow(HearingStatus())
    val status: StateFlow<HearingStatus> = _status.asStateFlow()

    private val tracker = BreakTracker()
    private var highSince = 0L
    private var lastLevelAlert = 0L
    private var breaksAlerted = 0

    private const val CHANNEL = "hearing"
    private const val NOTIF_LEVEL = 43
    private const val NOTIF_BREAK = 44
    private const val HIGH_DELAY_MS = 10_000L
    private const val ALERT_EVERY_MS = 10 * 60_000L

    fun tick(context: Context) {
        val app = context.applicationContext
        val am = app.getSystemService(AudioManager::class.java) ?: return
        val state = EqEngine.state.value
        val settings = EqEngine.settings.value
        val playing = am.isMusicActive
        val now = SystemClock.elapsedRealtime()

        val volume = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val volumeDb = volumeDb(am, volume, max)

        val frame = Analyzer.frame.value
        val signal = frame?.rmsDbfs?.takeIf { it > -90f }
        // Boost appliqué par le moteur, seulement s'il est attaché.
        val boost = if (state.enabled && EqEngine.status.value.attached) {
            Dsp.loudnessDb(state.loudness, settings.highBoost) + state.bass / 1000f * BASS_MAX_DB * 0.25f
        } else 0f

        val index = if (playing) Exposure.index(signal, volumeDb, boost) else 0
        val level = Exposure.level(index, settings.hearingThreshold)
        val minutes = (tracker.update(now, playing) / 60_000L).toInt()
        val breakDue = settings.breakMinutes > 0 && minutes >= settings.breakMinutes

        _status.value = HearingStatus(
            index, level, playing, signal, frame?.peakDbfs?.takeIf { it > -90f },
            minutes, (volume * 100f / max).roundToInt(), breakDue
        )

        if (level == Exposure.Level.NORMAL) highSince = 0L else if (highSince == 0L) highSince = now
        // Alertes réservées aux casques, écouteurs et sorties Bluetooth.
        if (!settings.hearingAlerts || !Devices.current.value.isHeadphones) return
        if (highSince != 0L && now - highSince >= HIGH_DELAY_MS &&
            (lastLevelAlert == 0L || now - lastLevelAlert >= ALERT_EVERY_MS)
        ) {
            lastLevelAlert = now
            val title = if (level == Exposure.Level.VERY_HIGH) K.HEAR_VERY_HIGH else K.HEAR_HIGH
            notify(app, NOTIF_LEVEL, I18n.get(title), I18n.get(K.HEAR_LOWER))
        }
        if (breakDue) {
            val count = minutes / settings.breakMinutes
            if (count > breaksAlerted) {
                breaksAlerted = count
                notify(app, NOTIF_BREAK, I18n.get(K.HEAR_BREAK_TITLE), I18n.get(K.HEAR_BREAK_TEXT))
            }
        } else if (minutes == 0) {
            breaksAlerted = 0
        }
    }

    private fun volumeDb(am: AudioManager, volume: Int, max: Int): Float {
        if (volume <= 0) return -100f
        if (Build.VERSION.SDK_INT >= 28) {
            val type = Devices.current.value.type
            val db = runCatching { am.getStreamVolumeDb(AudioManager.STREAM_MUSIC, volume, type) }
                .getOrDefault(Float.NaN)
            // Certains appareils Bluetooth (volume absolu) renvoient toujours 0 : repli ci-dessous.
            if (!db.isNaN() && !db.isInfinite() && (db < -0.5f || volume == max)) return db
        }
        return -45f * (1f - volume / max.toFloat())
    }

    /** Baisse le volume multimédia d'environ 20 %. */
    fun lowerVolume(context: Context) {
        val am = context.getSystemService(AudioManager::class.java) ?: return
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val current = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val target = (current - (max * 0.2f).roundToInt().coerceAtLeast(1)).coerceAtLeast(0)
        runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI) }
        tick(context)
    }

    private fun notify(context: Context, id: Int, title: String, text: String) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        Notifs.channel(context, CHANNEL, I18n.get(K.HEAR_TITLE), NotificationManagerCompat.IMPORTANCE_DEFAULT)
        val open = PendingIntent.getActivity(
            context, 2, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_eq)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        // Sans l'autorisation de notification, l'alerte reste visible dans l'application.
        if (NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            runCatching { manager.notify(id, n) }
        }
    }
}
