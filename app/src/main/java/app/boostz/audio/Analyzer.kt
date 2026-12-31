package app.boostz.audio

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.audiofx.Visualizer
import android.os.SystemClock
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import app.boostz.ai.Signal
import app.boostz.ai.Stitcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@Immutable
class SpectrumFrame(val bands: FloatArray, val rmsDbfs: Float, val peakDbfs: Float)

/** Résultat d'une écoute. [samples] : signal continu, null si silence ; [failed] : capture impossible. */
class Recording(val samples: FloatArray?, val rate: Int, val failed: Boolean)

/**
 * Accès unique à android.media.audiofx.Visualizer, partagé par :
 *  - l'affichage (spectre, protection auditive) : [acquire] / [release], FFT 20 fois par seconde ;
 *  - l'IA : [hold] / [unhold] puis [record], activé seulement pendant l'écoute (environ 1 seconde).
 *
 * Android exige l'autorisation RECORD_AUDIO, même si le micro n'est jamais utilisé.
 * Certains appareils ou lecteurs (contenu protégé) ne fournissent aucun signal.
 */
object Analyzer {
    private val _frame = MutableStateFlow<SpectrumFrame?>(null)
    val frame: StateFlow<SpectrumFrame?> = _frame.asStateFlow()

    private val _available = MutableStateFlow(true)
    val available: StateFlow<Boolean> = _available.asStateFlow()

    private var visualizer: Visualizer? = null
    @Volatile
    private var displays = 0
    private var holders = 0
    private var recording = false

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    /** Affichage. Chaque acquire() réussi doit être suivi d'un release(). */
    @Synchronized
    fun acquire(context: Context): Boolean {
        if (!open(context)) return false
        displays++
        configure()
        return true
    }

    @Synchronized
    fun release() {
        if (displays == 0) return
        displays--
        if (displays == 0) _frame.value = null
        closeIfUnused()
    }

    /** Garde l'analyseur ouvert pour l'IA sans rien capturer. */
    @Synchronized
    fun hold(context: Context): Boolean {
        if (!open(context)) return false
        holders++
        return true
    }

    @Synchronized
    fun unhold() {
        if (holders == 0) return
        holders--
        closeIfUnused()
    }

    /** Recrée l'analyseur après une erreur (changement de sortie audio, redémarrage du serveur audio). */
    @Synchronized
    fun reopen(context: Context): Boolean {
        close()
        return open(context).also { configure() }
    }

    private fun open(context: Context): Boolean {
        if (!hasPermission(context)) return false
        if (visualizer == null) visualizer = create(0) ?: EqEngine.playerSession()?.let { create(it) }
        _available.value = visualizer != null
        return visualizer != null
    }

    private fun closeIfUnused() {
        if (displays == 0 && holders == 0) close() else configure()
    }

    private fun close() {
        visualizer?.let { v ->
            runCatching { v.enabled = false }
            runCatching { v.release() }
        }
        visualizer = null
    }

    /** L'effet ne tourne que si quelqu'un l'utilise vraiment. L'écouteur ne se change qu'à l'arrêt. */
    private fun configure() {
        val v = visualizer ?: return
        runCatching {
            v.enabled = false
            v.setDataCaptureListener(listener, minOf(Visualizer.getMaxCaptureRate(), 20_000), false, displays > 0)
            v.enabled = displays > 0 || recording
        }
    }

    private fun create(session: Int): Visualizer? {
        var created: Visualizer? = null
        return runCatching {
            val v = Visualizer(session)
            created = v
            v.enabled = false
            v.captureSize = Visualizer.getCaptureSizeRange()[1]
            v.scalingMode = Visualizer.SCALING_MODE_AS_PLAYED
            v.measurementMode = Visualizer.MEASUREMENT_MODE_PEAK_RMS
            v
        }.getOrElse {
            runCatching { created?.release() }
            null
        }
    }

    private val listener = object : Visualizer.OnDataCaptureListener {
        override fun onWaveFormDataCapture(vis: Visualizer?, waveform: ByteArray?, samplingRate: Int) = Unit
        override fun onFftDataCapture(vis: Visualizer?, fft: ByteArray?, samplingRate: Int) {
            // Une dernière mesure peut arriver après la fermeture de l'écran : elle resterait affichée.
            if (vis == null || fft == null || displays == 0) return
            val m = Visualizer.MeasurementPeakRms()
            val ok = runCatching { vis.getMeasurementPeakRms(m) == Visualizer.SUCCESS }.getOrDefault(false)
            _frame.value = SpectrumFrame(
                Spectrum.bands(fft, samplingRate / 1000),
                if (ok) m.mRms / 100f else -96f,
                if (ok) m.mPeak / 100f else -96f
            )
        }
    }

    // ------------------------------------------------------------ écoute continue pour l'IA

    /** Écoute [ms] millisecondes de son joué. Une seule écoute à la fois ; nécessite [hold] ou [acquire]. */
    suspend fun record(ms: Int): Recording {
        val v = synchronized(this) {
            if (recording) return Recording(null, 0, false)
            val current = visualizer ?: return Recording(null, 0, true)
            recording = true
            configure()
            current
        }
        try {
            delay(WARM_UP_MS)
            val rate = runCatching { v.samplingRate / 1000 }.getOrDefault(0)
            if (rate < 8000) return Recording(null, 0, true)
            var samples = capture(v, rate, ms) ?: return Recording(null, rate, true)
            val level = Signal.rms(samples)
            if (level > 0f && level < QUIET_RMS) {
                // Volume faible : 8 bits ne suffisent plus. Android sait amplifier avant la capture.
                runCatching { v.scalingMode = Visualizer.SCALING_MODE_NORMALIZED }
                delay(WARM_UP_MS)
                val louder = capture(v, rate, ms)
                runCatching { v.scalingMode = Visualizer.SCALING_MODE_AS_PLAYED }
                samples = louder ?: return Recording(null, rate, true)
            }
            return Recording(Signal.normalize(samples), rate, false)
        } finally {
            synchronized(this) {
                recording = false
                configure()
            }
        }
    }

    private suspend fun capture(v: Visualizer, rate: Int, ms: Int): FloatArray? {
        val buffer = runCatching { ByteArray(v.captureSize) }.getOrNull() ?: return null
        val stitcher = Stitcher(rate * ms / 1000)
        val start = SystemClock.elapsedRealtime()
        var last = start
        while (!stitcher.full) {
            val now = SystemClock.elapsedRealtime()
            if (now - start > ms * 3L) break
            val ok = runCatching { v.getWaveForm(buffer) == Visualizer.SUCCESS }.getOrDefault(false)
            if (!ok) return null
            stitcher.add(buffer, ((now - last) * rate / 1000).toInt())
            last = now
            delay(POLL_MS)
        }
        return stitcher.toFloats()
    }

    /** Moins d'une capture (21 ms à 48 kHz) : les captures successives se recouvrent. */
    private const val POLL_MS = 6L
    private const val WARM_UP_MS = 350L
    private const val QUIET_RMS = 0.03f
}
