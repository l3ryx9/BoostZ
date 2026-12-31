package app.boostz.ai

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Reconstitue un signal continu à partir des petites captures (1024 octets) de Visualizer.
 *
 * Android garde le son joué dans une mémoire circulaire : deux captures rapprochées se recouvrent
 * et leurs octets communs sont identiques. On cherche ce recouvrement pour les mettre bout à bout.
 */
class Stitcher(private val capacity: Int) {
    private val data = ByteArray(capacity + 4096)
    var size = 0
        private set

    /** Nombre de raccords sans recouvrement (morceaux de son manquants). */
    var gaps = 0
        private set

    val full: Boolean get() = size >= capacity

    /** [expected] : avance probable depuis la capture précédente, en échantillons. */
    fun add(chunk: ByteArray, expected: Int) {
        if (full || chunk.size > 4096) return
        if (size == 0) {
            append(chunk, 0)
            return
        }
        val advance = findAdvance(chunk, expected)
        if (advance >= 0) {
            append(chunk, chunk.size - advance)
        } else {
            gaps++
            // Fondu de quelques échantillons : évite un « clic » artificiel au raccord.
            val fade = minOf(FADE, size, chunk.size)
            for (i in 0 until fade) {
                val old = sample(data[size - fade + i])
                val new = sample(chunk[i])
                data[size - fade + i] = (old + (new - old) * (i + 1) / (fade + 1) + 128).toByte()
            }
            append(chunk, fade)
        }
    }

    private fun append(chunk: ByteArray, from: Int) {
        chunk.copyInto(data, size, from, chunk.size)
        size += chunk.size - from
    }

    private fun findAdvance(chunk: ByteArray, expected: Int): Int {
        val n = minOf(chunk.size, size)
        var best = -1
        for (d in (chunk.size - n)..(chunk.size - MIN_OVERLAP)) {
            if (best >= 0 && abs(d - expected) >= abs(best - expected)) continue
            if (matches(chunk, d)) best = d
        }
        return best
    }

    private fun matches(chunk: ByteArray, advance: Int): Boolean {
        val overlap = chunk.size - advance
        val start = size - overlap
        for (i in 0 until overlap) if (data[start + i] != chunk[i]) return false
        return true
    }

    /** Signal entre -1 et 1. */
    fun toFloats(): FloatArray = FloatArray(minOf(size, capacity)) { sample(data[it]) / 128f }

    private fun sample(b: Byte): Int = (b.toInt() and 0xFF) - 128

    private companion object {
        const val MIN_OVERLAP = 48
        const val FADE = 32
    }
}

object Signal {
    /** Rééchantillonne vers 16 kHz avec filtre anti-repliement. */
    fun to16k(x: FloatArray, rate: Int): FloatArray {
        if (rate == YamNet.RATE) return x
        val ratio = rate.toDouble() / YamNet.RATE
        val cutoff = minOf(1.0, 1.0 / ratio) * 0.94
        val half = (12 / cutoff).toInt()
        val n = (x.size / ratio).toInt()
        return FloatArray(n) { i ->
            val center = i * ratio
            val from = center.toInt() - half
            var sum = 0.0
            var norm = 0.0
            for (k in from..from + 2 * half + 1) {
                val t = k - center
                if (abs(t) > half) continue
                val u = PI * t * cutoff
                val w = (if (abs(u) < 1e-9) 1.0 else sin(u) / u) * (0.5 + 0.5 * cos(PI * t / half))
                norm += w
                if (k in x.indices) sum += x[k] * w
            }
            (sum / norm).toFloat()
        }
    }

    /** Niveau efficace sans la composante continue. */
    fun rms(x: FloatArray): Float {
        if (x.isEmpty()) return 0f
        val mean = x.average().toFloat()
        var energy = 0.0
        for (v in x) energy += (v - mean) * (v - mean)
        return sqrt(energy / x.size).toFloat()
    }

    /** Retire la composante continue et remet le niveau à -20 dBFS. null si le signal est vide. */
    fun normalize(x: FloatArray): FloatArray? {
        val rms = rms(x)
        // Moins de deux pas de quantification sur 8 bits : silence ou volume quasi nul.
        if (rms < 0.012f) return null
        val gain = 0.1f / rms
        val mean = x.average().toFloat()
        return FloatArray(x.size) { ((x[it] - mean) * gain).coerceIn(-1f, 1f) }
    }
}
