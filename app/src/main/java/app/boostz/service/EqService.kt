package app.boostz.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.boostz.MainActivity
import app.boostz.R
import app.boostz.I18n
import app.boostz.K
import app.boostz.ai.AiSound
import app.boostz.audio.EqEngine
import app.boostz.compat.Notifs
import app.boostz.get
import app.boostz.hearing.HearingMonitor
import app.boostz.hearing.WarningKind
import app.boostz.edition.Edition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Garde le processus (et donc les effets audio) en vie tant que le moteur est allumé. */
class EqService : Service() {

    private val sessionReceiver = AudioSessionReceiver()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        // Reçoit les annonces de sessions audio tant que le moteur tourne (fiable sur toutes les versions).
        ContextCompat.registerReceiver(
            this, sessionReceiver, AudioSessionReceiver.filter(), ContextCompat.RECEIVER_EXPORTED
        )
        // IA automatique : seulement si l'option et le moteur sont actifs, et le module accessible.
        scope.launch {
            combine(EqEngine.settings, EqEngine.state, Edition.entitled) { settings, state, entitled ->
                settings.aiAuto && state.enabled && entitled
            }.distinctUntilChanged().collectLatest { on ->
                if (on) AiSound.autoLoop(applicationContext)
            }
        }
        // Rotation 3D : un petit pas toutes les 100 ms, seulement si l'option est active et du son joue.
        scope.launch {
            val audio = getSystemService(AudioManager::class.java)
            EqEngine.state.map { it.enabled && it.rotation }.distinctUntilChanged().collectLatest { on ->
                var last = SystemClock.elapsedRealtime()
                while (on) {
                    delay(ROTATION_STEP_MS)
                    val now = SystemClock.elapsedRealtime()
                    if (audio?.isMusicActive == true) {
                        withContext(Dispatchers.Default) { EqEngine.spin(now - last) }
                    } else {
                        delay(1_000)
                    }
                    last = now
                }
            }
        }
        // Avertissement « trop fort », même si le réglage change sans que BoostZ soit à l'écran.
        scope.launch {
            EqEngine.state.map { listOf(it.enabled, it.limiter, it.loudness, it.bass) }.distinctUntilChanged()
                .collect { HearingMonitor.onBoostChanged(applicationContext) }
        }
        // Toutes les 5 s : protection auditive (sans capture audio) et contrôle du moteur.
        EqEngine.init(applicationContext)
        scope.launch {
            while (isActive) {
                HearingMonitor.tick(applicationContext)
                EqEngine.checkHealth()
                delay(5_000)
            }
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(sessionReceiver) }
        running = false
        scope.cancel()
        EqEngine.flush()
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        EqEngine.init(applicationContext)

        if (intent?.action == ACTION_STOP) {
            EqEngine.setEnabled(false)
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        if (intent?.action == ACTION_LOWER) {
            val kind = WarningKind.entries.firstOrNull { it.name == intent.getStringExtra(EXTRA_KIND) }
            HearingMonitor.lower(this, kind)
            // Moteur arrêté : le service n'avait été réveillé que pour ce bouton.
            if (!EqEngine.state.value.enabled) {
                stopSelf()
                return START_NOT_STICKY
            }
        }

        val ok = runCatching { goForeground() }.isSuccess
        if (!ok) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun goForeground() {
        Notifs.channel(this, CHANNEL_ID, I18n.get(K.NOTIF_CHANNEL), NotificationManagerCompat.IMPORTANCE_LOW)

        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, EqService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val modeText = I18n.get(K.NOTIF_TEXT)

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_eq)
            .setContentTitle("BoostZ")
            .setContentText(modeText)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW) // Android 6 et 7, sans canaux
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(open)
            .addAction(0, I18n.get(K.NOTIF_STOP), stop)
            .build()

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        /** Vrai tant que le service tourne (évite de le redémarrer à chaque ouverture de l'appli). */
        @Volatile
        var running = false

        const val ACTION_STOP = "app.boostz.action.STOP"
        const val ACTION_LOWER = "app.boostz.action.LOWER"
        const val EXTRA_KIND = "kind"
        private const val CHANNEL_ID = "eq_engine"
        private const val NOTIFICATION_ID = 42
        private const val ROTATION_STEP_MS = 100L
    }
}
