package app.boostz.audio

import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.pow

/** Transforme le FFT 8 bits d'Android (Visualizer) en bandes logarithmiques affichables. */
object Spectrum {
    const val BANDS = 32
    private const val LOW_HZ = 30f
    private const val HIGH_HZ = 18000f

    /**
     * [fft] au format Visualizer : [0]=continu, [1]=Nyquist, puis paires (réel, imaginaire).
     * Renvoie [BANDS] valeurs 0..1 (échelle visuelle, pas une mesure acoustique).
     */
    fun bands(fft: ByteArray, sampleRateHz: Int): FloatArray {
        val out = FloatArray(BANDS)
        val n = fft.size
        if (n < 8 || sampleRateHz <= 0) return out
        val binHz = sampleRateHz.toFloat() / n
        val lastBin = n / 2 - 1
        for (b in 0 until BANDS) {
            val lo = edge(b) / binHz
            val hi = edge(b + 1) / binHz
            var peak = 0f
            if (hi - lo < 1f) {
                // Bande plus étroite qu'une case FFT (graves) : interpolation entre deux cases.
                val center = ((lo + hi) / 2f).coerceIn(1f, lastBin.toFloat())
                val k = center.toInt().coerceAtMost(lastBin - 1)
                val t = center - k
                peak = magnitude(fft, k) * (1f - t) + magnitude(fft, k + 1) * t
            } else {
                for (k in lo.toInt().coerceIn(1, lastBin)..hi.toInt().coerceIn(1, lastBin)) {
                    peak = maxOf(peak, magnitude(fft, k))
                }
            }
            // 1..181 -> 0..1 sur une échelle logarithmique
            out[b] = if (peak < 1f) 0f else (20f * log10(peak) / 45f).coerceIn(0f, 1f)
        }
        return out
    }

    private fun magnitude(fft: ByteArray, k: Int): Float =
        hypot(fft[2 * k].toFloat(), fft[2 * k + 1].toFloat())

    /** Fréquence basse de la bande [i] (répartition logarithmique). */
    fun edge(i: Int): Float = LOW_HZ * (HIGH_HZ / LOW_HZ).pow(i / BANDS.toFloat())

    /** Moyennes graves (< 250 Hz), médiums (250 Hz à 4 kHz), aigus (> 4 kHz). */
    fun regions(bands: FloatArray): Triple<Float, Float, Float> {
        var low = 0f; var mid = 0f; var high = 0f
        var nl = 0; var nm = 0; var nh = 0
        for (i in bands.indices) {
            val f = edge(i)
            when {
                f < 250f -> { low += bands[i]; nl++ }
                f < 4000f -> { mid += bands[i]; nm++ }
                else -> { high += bands[i]; nh++ }
            }
        }
        return Triple(low / maxOf(nl, 1), mid / maxOf(nm, 1), high / maxOf(nh, 1))
    }
}
