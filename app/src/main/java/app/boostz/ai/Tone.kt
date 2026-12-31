package app.boostz.ai

import app.boostz.audio.BAND_COUNT
import app.boostz.audio.BAND_EDGES
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sign

/** Ce que l'IA constate sur l'équilibre du morceau. */
enum class ToneVerdict { GOOD, DARK, BRIGHT, BOOMY, THIN }

/**
 * Mesure l'équilibre graves / médiums / aigus du morceau et propose une petite correction.
 *
 * Android place l'analyseur AVANT les effets : on mesure donc le morceau d'origine, pas le son
 * déjà corrigé. Par prudence (certains fabricants modifient cet ordre), la correction reste
 * limitée à 3 dB par bande : même mal placée, elle ne peut pas s'emballer.
 */
object Tone {
    private const val N = 4096
    private const val LOWEST_HZ = 20f
    private const val DEAD_ZONE = 3f
    private const val MAX_FIX = 3f

    /**
     * Équilibre type par octave, en dB par rapport à la moyenne 250 Hz - 4 kHz.
     * Médiane mesurée sur une petite sélection de musiques libres (voir la documentation).
     */
    val REFERENCE = floatArrayOf(-3f, 10f, 9.5f, 5f, 2.5f, 0.5f, -3f, -5.5f, -7.5f, -13f)

    /** Niveau de chaque octave (dB relatifs), ou null si le signal est trop court ou vide. */
    fun measure(x: FloatArray, rate: Int): FloatArray? {
        if (x.size < N || rate < 8000) return null
        val fft = Fft(N)
        val power = DoubleArray(BAND_COUNT)
        val re = FloatArray(N)
        val im = FloatArray(N)
        var start = 0
        while (start + N <= x.size) {
            for (i in 0 until N) {
                re[i] = x[start + i] * (0.5f - 0.5f * cos(2.0 * PI * i / N).toFloat())
                im[i] = 0f
            }
            fft.run(re, im)
            var band = 0
            for (k in 1 until N / 2) {
                val hz = k * rate.toFloat() / N
                if (hz < LOWEST_HZ) continue
                while (band < BAND_COUNT && hz >= BAND_EDGES[band]) band++
                if (band == BAND_COUNT) break
                power[band] += (re[k] * re[k] + im[k] * im[k]).toDouble()
            }
            start += N
        }
        if (power.sum() < 1e-6) return null
        val db = FloatArray(BAND_COUNT) { (10 * log10(power[it] + 1e-9)).toFloat() }
        val mid = (3..7).map { db[it] }.average().toFloat()
        return FloatArray(BAND_COUNT) { db[it] - mid }
    }

    /** Correction (dB par bande) selon l'écart au profil type et la famille reconnue. */
    fun correction(measured: FloatArray, content: SoundContent): FloatArray {
        val out = FloatArray(BAND_COUNT)
        for ((type, share) in content.shares) {
            val strength = strength(type) * share
            for (i in 1 until BAND_COUNT - 1) {
                // Bande presque vide (son filtré, instrument seul) : rien à relever.
                if (measured[i] < -35f) continue
                val gap = REFERENCE[i] - measured[i]
                if (abs(gap) <= DEAD_ZONE) continue
                val fix = (sign(gap) * (abs(gap) - DEAD_ZONE) * 0.35f).coerceIn(-MAX_FIX, MAX_FIX)
                if (fix > 0f && i < 4 && !(type.fullMix && hasBass(measured))) continue
                out[i] += fix * strength
            }
        }
        return out
    }

    /**
     * Le morceau contient-il une vraie partie grave ? Piano, flûte ou voix seuls n'en ont pas :
     * c'est l'arrangement, pas un défaut à corriger.
     */
    private fun hasBass(measured: FloatArray): Boolean = measured[1] > -6f && measured[2] > -6f

    /** Graves en trop (> 0) ou manquants (< 0), en dB. 0 si le morceau n'a pas de partie grave. */
    fun lowExcess(measured: FloatArray): Float =
        if (!hasBass(measured)) 0f else (measured[1] - REFERENCE[1] + measured[2] - REFERENCE[2]) / 2f

    fun verdict(measured: FloatArray, content: SoundContent): ToneVerdict {
        val low = lowExcess(measured)
        val high = (measured[7] - REFERENCE[7] + measured[8] - REFERENCE[8]) / 2f
        return when {
            high < -5f && -high >= abs(low) -> ToneVerdict.DARK
            high > 4f && high >= abs(low) -> ToneVerdict.BRIGHT
            low > 4f -> ToneVerdict.BOOMY
            low < -5f && content.main.fullMix -> ToneVerdict.THIN
            else -> ToneVerdict.GOOD
        }
    }

    private fun strength(t: SoundType): Float = when (t) {
        SoundType.VOICE, SoundType.ACTION -> 0.4f
        SoundType.SINGING, SoundType.ACOUSTIC, SoundType.JAZZ -> 0.5f
        SoundType.CLASSICAL, SoundType.AMBIENT -> 0.25f
        else -> 1f
    }
}
