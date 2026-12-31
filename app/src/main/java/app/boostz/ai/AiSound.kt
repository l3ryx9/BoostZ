package app.boostz.ai

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import androidx.compose.runtime.Immutable
import app.boostz.audio.Analyzer
import app.boostz.audio.Devices
import app.boostz.audio.EqEngine
import app.boostz.audio.NowPlaying
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.lang.ref.SoftReference

enum class AiPhase { IDLE, LISTENING, HEARD, NO_SIGNAL, UNAVAILABLE }

@Immutable
data class AiState(
    val phase: AiPhase = AiPhase.IDLE,
    val content: SoundContent? = null,
    /** Équilibre mesuré du morceau (voir [Tone]) et ce que l'IA en conclut. */
    val tone: FloatArray? = null,
    val verdict: ToneVerdict? = null
)

/**
 * BoostZ AI Sound : écoute environ une seconde du son joué, le fait reconnaître par un réseau de
 * neurones embarqué ([YamNet]) et adapte les réglages ([AiTuner]). Rien n'est enregistré ni envoyé.
 */
object AiSound {
    private class Brain(val net: YamNet) {
        val reader = ContentReader(net.labels)
    }

    private val _state = MutableStateFlow(AiState())
    val state: StateFlow<AiState> = _state.asStateFlow()

    /** Durée du dernier calcul du réseau (diagnostic). Sert aussi à ménager les téléphones lents. */
    @Volatile
    var lastMs = 0L
        private set

    private val mutex = Mutex()
    private var brain: SoftReference<Brain>? = null

    private suspend fun brain(context: Context): Brain = mutex.withLock {
        brain?.get() ?: withContext(Dispatchers.Default) {
            Brain(YamNet(context.assets.open("yamnet.bin").use { it.readBytes() }))
        }.also { brain = SoftReference(it) }
    }

    private class Heard(val weights: FloatArray?, val tone: FloatArray?, val failed: Boolean)

    private suspend fun hear(context: Context): Heard {
        val b = brain(context)
        return withContext(Dispatchers.Default) {
            val r = Analyzer.record(WINDOW_MS)
            val samples = r.samples ?: return@withContext Heard(null, null, r.failed)
            val wave = Signal.to16k(samples, r.rate)
            if (wave.size < YamNet.INPUT) return@withContext Heard(null, null, r.failed)
            val start = SystemClock.elapsedRealtime()
            val scores = b.net.classify(wave.copyOf(YamNet.INPUT))
            lastMs = SystemClock.elapsedRealtime() - start
            Heard(b.reader.weigh(scores), Tone.measure(samples, r.rate), false)
        }
    }

    private fun apply(content: SoundContent, tone: FloatArray?) {
        val settings = EqEngine.settings.value
        val headphones = Devices.current.value.isHeadphones
        EqEngine.applyAi {
            AiTuner.tune(content, settings.aiGoal, it, headphones, tone, settings.aiTaste)
        }
    }

    private fun heard(content: SoundContent, tone: FloatArray?) {
        apply(content, tone)
        _state.value = AiState(AiPhase.HEARD, content, tone, tone?.let { Tone.verdict(it, content) })
    }

    /** Analyse ponctuelle demandée par l'utilisateur : quatre écoutes, puis réglage. */
    suspend fun analyzeOnce(context: Context) {
        val app = context.applicationContext
        if (!Analyzer.hold(app)) {
            _state.update { it.copy(phase = AiPhase.UNAVAILABLE) }
            return
        }
        try {
            _state.value = AiState(AiPhase.LISTENING)
            val average = SongAverage()
            var failures = 0
            repeat(4) {
                val h = hear(app)
                if (h.failed) { failures++; Analyzer.reopen(app) }
                average.add(h.weights, h.tone)
            }
            val content = average.content
            if (content == null) {
                _state.value = AiState(if (failures == 4) AiPhase.UNAVAILABLE else AiPhase.NO_SIGNAL)
                return
            }
            heard(content, average.tone)
        } finally {
            Analyzer.unhold()
            _state.update { if (it.phase == AiPhase.LISTENING) it.copy(phase = AiPhase.IDLE) else it }
        }
    }

    /** Réapplique tout de suite après un changement de priorité ou de goûts. */
    private fun reapply() {
        val s = _state.value
        s.content?.let { apply(it, s.tone) }
    }

    fun setGoal(goal: SoundGoal) {
        EqEngine.setAiGoal(goal)
        if (EqEngine.settings.value.aiAuto) reapply()
    }

    fun setTaste(type: SoundType, taste: Taste) {
        EqEngine.setAiTaste(type, taste)
        reapply()
    }

    /**
     * Mode automatique, lancé par le service tant que l'option est active. Chaque morceau est écouté
     * plusieurs fois, d'abord souvent puis de moins en moins : l'IA affine sa moyenne au lieu de
     * changer d'avis. Un nouveau titre (si l'accès au titre est autorisé) relance l'analyse aussitôt.
     *
     * Android contrôle l'autorisation à l'ouverture de l'analyseur : il doit donc être ouvert une
     * première fois avec BoostZ à l'écran, puis il est gardé ouvert.
     */
    suspend fun autoLoop(context: Context) {
        val app = context.applicationContext
        val audio = app.getSystemService(AudioManager::class.java) ?: return
        val song = SongAverage()
        // Après un redémarrage du téléphone, l'application n'a pas encore été ouverte.
        NowPlaying.start(app)
        var title = NowPlaying.track.value?.title
        var held = false
        try {
            while (true) {
                if (!held) held = Analyzer.hold(app)
                if (!held) {
                    _state.value = AiState(AiPhase.UNAVAILABLE)
                    delay(RETRY_MS)
                    continue
                }
                if (!audio.isMusicActive) {
                    delay(IDLE_MS)
                    continue
                }
                val nowTitle = NowPlaying.track.value?.title
                if (nowTitle != title) {
                    title = nowTitle
                    song.reset()
                    delay(INTRO_MS) // les premières secondes d'un titre sont souvent trompeuses
                }
                val h = hear(app)
                if (h.failed && !Analyzer.reopen(app)) {
                    Analyzer.unhold()
                    held = false
                    continue
                }
                if (h.weights == null) {
                    _state.update { it.copy(phase = AiPhase.NO_SIGNAL) }
                    delay(IDLE_MS)
                    continue
                }
                // L'utilisateur vient de reprendre la main pendant l'écoute : son réglage reste.
                if (!EqEngine.settings.value.aiAuto) {
                    delay(IDLE_MS)
                    continue
                }
                song.add(h.weights, h.tone)
                song.content?.let { heard(it, song.tone) }
                // Téléphone lent : l'IA n'occupe jamais plus d'environ 5 % du temps du processeur.
                val pause = maxOf(if (song.count < 4) CONFIRM_MS else EVERY_MS, lastMs * 20)
                val before = title
                withTimeoutOrNull(pause) { NowPlaying.track.first { it != null && it.title != before } }
            }
        } finally {
            if (held) Analyzer.unhold()
            _state.value = AiState()
        }
    }

    private const val WINDOW_MS = 1_000
    private const val EVERY_MS = 12_000L
    private const val CONFIRM_MS = 2_500L
    private const val INTRO_MS = 1_500L
    private const val IDLE_MS = 5_000L
    private const val RETRY_MS = 15_000L
}
