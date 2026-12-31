package app.boostz.ai

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import androidx.compose.runtime.Immutable
import app.boostz.audio.Analyzer
import app.boostz.audio.Devices
import app.boostz.audio.EqEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.lang.ref.SoftReference

enum class AiPhase { IDLE, LISTENING, HEARD, NO_SIGNAL, UNAVAILABLE }

@Immutable
data class AiState(val phase: AiPhase = AiPhase.IDLE, val content: SoundContent? = null)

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

    private class Heard(val weights: FloatArray?, val failed: Boolean)

    private suspend fun hear(context: Context): Heard {
        val b = brain(context)
        return withContext(Dispatchers.Default) {
            val r = Analyzer.record(WINDOW_MS)
            val wave = r.samples?.let { Signal.to16k(it, r.rate) }
            if (wave == null || wave.size < YamNet.INPUT) Heard(null, r.failed)
            else {
                val start = SystemClock.elapsedRealtime()
                val scores = b.net.classify(wave.copyOf(YamNet.INPUT))
                lastMs = SystemClock.elapsedRealtime() - start
                Heard(b.reader.weigh(scores), false)
            }
        }
    }

    private fun apply(content: SoundContent) {
        val goal = EqEngine.settings.value.aiGoal
        val headphones = Devices.current.value.isHeadphones
        EqEngine.applyAi { AiTuner.tune(content, goal, it, headphones) }
    }

    /** Analyse ponctuelle demandée par l'utilisateur : trois écoutes, puis réglage. */
    suspend fun analyzeOnce(context: Context) {
        val app = context.applicationContext
        if (!Analyzer.hold(app)) {
            _state.update { it.copy(phase = AiPhase.UNAVAILABLE) }
            return
        }
        try {
            _state.value = AiState(AiPhase.LISTENING)
            val sum = FloatArray(SoundType.entries.size)
            var n = 0
            var failures = 0
            repeat(3) {
                val h = hear(app)
                if (h.failed) { failures++; Analyzer.reopen(app) }
                h.weights?.let { w -> for (i in w.indices) sum[i] += w[i]; n++ }
            }
            if (n == 0) {
                _state.value = AiState(if (failures == 3) AiPhase.UNAVAILABLE else AiPhase.NO_SIGNAL)
                return
            }
            for (i in sum.indices) sum[i] /= n
            val content = ContentReader.content(sum)
            apply(content)
            _state.value = AiState(AiPhase.HEARD, content)
        } finally {
            Analyzer.unhold()
            _state.update { if (it.phase == AiPhase.LISTENING) it.copy(phase = AiPhase.IDLE) else it }
        }
    }

    /** Change la priorité et l'applique tout de suite si l'IA automatique a déjà reconnu le son. */
    fun setGoal(goal: SoundGoal) {
        EqEngine.setAiGoal(goal)
        if (EqEngine.settings.value.aiAuto) _state.value.content?.let { apply(it) }
    }

    /**
     * Mode automatique, lancé par le service tant que l'option est active. Une écoute d'une seconde
     * toutes les 12 secondes, uniquement quand de la musique ou une vidéo joue.
     *
     * Android contrôle l'autorisation à l'ouverture de l'analyseur : il doit donc être ouvert une
     * première fois avec BoostZ à l'écran, puis il est gardé ouvert.
     */
    suspend fun autoLoop(context: Context) {
        val app = context.applicationContext
        val audio = app.getSystemService(AudioManager::class.java) ?: return
        val smoother = ContentSmoother()
        var held = false
        var last: SoundType? = null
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
                val h = hear(app)
                if (h.failed && !Analyzer.reopen(app)) {
                    Analyzer.unhold()
                    held = false
                    continue
                }
                val weights = h.weights
                if (weights == null) {
                    _state.update { it.copy(phase = AiPhase.NO_SIGNAL) }
                    delay(IDLE_MS)
                    continue
                }
                val content = ContentReader.content(smoother.add(weights))
                apply(content)
                _state.value = AiState(AiPhase.HEARD, content)
                // Le contenu vient de changer : on confirme vite, puis on espace les écoutes.
                // Téléphone lent : l'IA n'occupe jamais plus d'environ 5 % du temps du processeur.
                delay(maxOf(if (content.main != last) CONFIRM_MS else EVERY_MS, lastMs * 20))
                last = content.main
            }
        } finally {
            if (held) Analyzer.unhold()
            _state.value = AiState()
        }
    }

    private const val WINDOW_MS = 1_000
    private const val EVERY_MS = 12_000L
    private const val CONFIRM_MS = 2_500L
    private const val IDLE_MS = 5_000L
    private const val RETRY_MS = 15_000L
}
