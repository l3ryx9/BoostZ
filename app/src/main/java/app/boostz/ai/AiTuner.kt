package app.boostz.ai

import app.boostz.audio.BAND_COUNT
import app.boostz.audio.BassMode
import app.boostz.audio.DynamicsMode
import app.boostz.audio.EqState
import app.boostz.audio.MAX_DB
import kotlin.math.abs
import kotlin.math.roundToInt

/** Ce que l'utilisateur veut privilégier. */
enum class SoundGoal { MUSIC, BASS, VOICE, CLARITY, DIALOG, HEADPHONES }

/**
 * Traduit ce que l'IA a reconnu en réglages. Le réseau de neurones décide de QUOI il s'agit ;
 * les réglages associés à chaque famille sont choisis à la main et mélangés selon les parts.
 * Le volume, l'équilibre et le limiteur ne sont jamais modifiés.
 */
object AiTuner {
    private class Target(
        val bands: FloatArray, val bass: Int, val mode: BassMode, val dynamics: DynamicsMode,
        val clarity: Boolean, val surround: Int
    )

    private fun t(
        bass: Int, mode: BassMode, dynamics: DynamicsMode, clarity: Boolean, surround: Int, vararg bands: Int
    ) = Target(FloatArray(BAND_COUNT) { bands[it].toFloat() }, bass, mode, dynamics, clarity, surround)

    private val TARGETS: Map<SoundType, Target> = mapOf(
        SoundType.VOICE to t(0, BassMode.ORIGINAL, DynamicsMode.MEDIUM, true, 0, -5, -4, -2, 0, 1, 2, 3, 2, 0, -1),
        SoundType.SINGING to t(60, BassMode.ORIGINAL, DynamicsMode.LIGHT, true, 150, -2, -1, 0, 1, 2, 2, 2, 1, 1, 1),
        SoundType.ACOUSTIC to t(80, BassMode.ORIGINAL, DynamicsMode.OFF, false, 250, 1, 1, 1, 0, 0, 0, 0, 1, 2, 2),
        SoundType.ROCK to t(230, BassMode.PUNCH, DynamicsMode.LIGHT, false, 200, 3, 3, 2, 0, -1, 0, 2, 3, 3, 2),
        SoundType.URBAN to t(480, BassMode.SUB, DynamicsMode.LIGHT, false, 200, 5, 4, 2, 0, -1, 0, 1, 1, 2, 2),
        SoundType.ELECTRONIC to t(460, BassMode.DEEP, DynamicsMode.LIGHT, false, 300, 4, 4, 2, 0, -1, 0, 1, 2, 3, 3),
        SoundType.POP to t(240, BassMode.PUNCH, DynamicsMode.LIGHT, false, 200, 1, 2, 2, 1, 0, 1, 2, 2, 2, 2),
        SoundType.MUSIC to t(180, BassMode.ORIGINAL, DynamicsMode.OFF, false, 200, 2, 2, 1, 0, 0, 0, 1, 1, 2, 2),
        SoundType.ACTION to t(320, BassMode.DEEP, DynamicsMode.MEDIUM, true, 550, 3, 3, 1, 0, 0, 1, 2, 2, 1, 1)
    )

    fun tune(content: SoundContent, goal: SoundGoal, current: EqState, headphones: Boolean): EqState {
        val bands = FloatArray(BAND_COUNT)
        var bass = 0f
        var surround = 0f
        for ((type, share) in content.shares) {
            val target = TARGETS.getValue(type)
            for (i in bands.indices) bands[i] += target.bands[i] * share
            bass += target.bass * share
            surround += target.surround * share
        }
        val main = TARGETS.getValue(content.main)
        var mode = main.mode
        var dynamics = main.dynamics
        var clarity = main.clarity
        val voice = content.share(SoundType.VOICE)

        when (goal) {
            SoundGoal.MUSIC -> Unit
            SoundGoal.BASS -> {
                // Renforcer les basses d'une voix la rendrait confuse : l'effet suit la part de musique.
                bass += 300f * (1f - voice)
                if (mode == BassMode.ORIGINAL) mode = BassMode.DEEP
            }
            SoundGoal.VOICE -> { lift(bands, 4..6, 1.5f); lift(bands, 0..1, -1.5f); bass *= 0.6f }
            SoundGoal.CLARITY -> { clarity = true; lift(bands, 6..8, 1f); bass *= 0.8f }
            SoundGoal.DIALOG -> {
                clarity = true
                lift(bands, 4..6, 1f + voice)
                lift(bands, 0..2, -1f)
                bass *= 0.5f
                dynamics = DynamicsMode.MEDIUM
            }
            SoundGoal.HEADPHONES -> surround = maxOf(surround * 1.6f, 200f * (1f - voice))
        }
        return current.copy(
            bands = bands.map { ((it * 2f).roundToInt() / 2f).coerceIn(-MAX_DB, MAX_DB) },
            presetName = null,
            smartId = null,
            eqOn = true,
            bass = bass.roundToInt().coerceIn(0, 800),
            bassMode = mode,
            clarity = clarity,
            dynamics = dynamics,
            // La spatialisation n'a d'intérêt qu'au casque.
            virtualizer = if (headphones) surround.roundToInt().coerceIn(0, 800) else 0
        )
    }

    /** Vrai si l'écart est audible : évite de retoucher le son pour rien. */
    fun differs(a: EqState, b: EqState): Boolean =
        a.bands.indices.any { abs(a.bands[it] - b.bands[it]) >= 1f } || abs(a.bass - b.bass) >= 60 ||
            abs(a.virtualizer - b.virtualizer) >= 100 || a.bassMode != b.bassMode ||
            a.dynamics != b.dynamics || a.clarity != b.clarity || a.eqOn != b.eqOn

    private fun lift(bands: FloatArray, range: IntRange, db: Float) {
        for (i in range) bands[i] += db
    }
}
