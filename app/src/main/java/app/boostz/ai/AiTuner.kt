package app.boostz.ai

import app.boostz.audio.BAND_COUNT
import app.boostz.audio.BassMode.DEEP
import app.boostz.audio.BassMode.ORIGINAL
import app.boostz.audio.BassMode.PUNCH
import app.boostz.audio.BassMode.SUB
import app.boostz.audio.BassMode
import app.boostz.audio.DynamicsMode
import app.boostz.audio.DynamicsMode.LIGHT
import app.boostz.audio.DynamicsMode.MEDIUM
import app.boostz.audio.DynamicsMode.OFF
import app.boostz.audio.EqState
import app.boostz.audio.MAX_DB
import app.boostz.audio.SpatialMode
import app.boostz.audio.SpatialMode.CONCERT
import app.boostz.audio.SpatialMode.GAME
import app.boostz.audio.SpatialMode.MUSIC
import kotlin.math.abs
import kotlin.math.roundToInt

/** Ce que l'utilisateur veut privilégier. */
enum class SoundGoal { MUSIC, BASS, VOICE, CLARITY, DIALOG, HEADPHONES }

/**
 * Traduit ce que l'IA a reconnu en réglages. Le réseau de neurones décide de QUOI il s'agit ;
 * les réglages associés à chaque famille sont choisis à la main et mélangés selon les parts, puis
 * ajustés à l'équilibre mesuré du morceau et aux goûts de l'utilisateur.
 * Le volume, l'équilibre et le limiteur ne sont jamais modifiés.
 */
object AiTuner {
    private class Target(
        val bands: FloatArray, val bass: Int, val mode: BassMode, val dynamics: DynamicsMode,
        val clarity: Boolean, val space: Int, val spatial: SpatialMode
    )

    private fun t(
        bass: Int, mode: BassMode, dynamics: DynamicsMode, clarity: Boolean, space: Int, spatial: SpatialMode,
        vararg bands: Int
    ) = Target(FloatArray(BAND_COUNT) { bands[it].toFloat() }, bass, mode, dynamics, clarity, space, spatial)

    /** Basses sur l'échelle 0..1000 = 0..30 dB : 100 = +3 dB. */
    private val TARGETS: Map<SoundType, Target> = mapOf(
        SoundType.VOICE to t(0, ORIGINAL, MEDIUM, true, 0, MUSIC, -5, -4, -2, 0, 1, 2, 3, 2, 0, -1),
        SoundType.SINGING to t(30, ORIGINAL, LIGHT, true, 200, MUSIC, -2, -1, 0, 1, 2, 2, 2, 1, 1, 1),
        SoundType.CLASSICAL to t(30, ORIGINAL, OFF, false, 450, CONCERT, 1, 1, 0, 0, 0, 0, 0, 1, 2, 2),
        SoundType.JAZZ to t(70, ORIGINAL, OFF, false, 350, CONCERT, 1, 2, 1, 0, 0, 0, 1, 1, 2, 2),
        SoundType.ACOUSTIC to t(40, ORIGINAL, OFF, false, 250, MUSIC, 0, 1, 1, 0, 0, 0, 1, 2, 2, 2),
        SoundType.ROCK to t(120, PUNCH, LIGHT, false, 250, MUSIC, 3, 3, 2, 0, -1, 0, 2, 3, 3, 2),
        SoundType.METAL to t(130, PUNCH, OFF, false, 200, MUSIC, 2, 3, 2, -1, -2, -1, 2, 3, 2, 1),
        SoundType.POP to t(120, PUNCH, LIGHT, false, 250, MUSIC, 1, 2, 2, 1, 0, 1, 2, 2, 2, 2),
        SoundType.HIPHOP to t(240, SUB, LIGHT, false, 200, MUSIC, 5, 4, 2, 0, -1, 0, 1, 1, 2, 2),
        SoundType.RNB to t(180, DEEP, LIGHT, false, 250, MUSIC, 3, 3, 2, 1, 0, 1, 1, 1, 2, 2),
        SoundType.REGGAE to t(200, DEEP, OFF, false, 200, MUSIC, 4, 4, 2, 0, -1, 0, 1, 1, 2, 1),
        SoundType.LATIN to t(130, PUNCH, LIGHT, false, 250, MUSIC, 1, 2, 2, 0, 0, 1, 2, 2, 3, 2),
        SoundType.ELECTRONIC to t(230, DEEP, LIGHT, false, 350, MUSIC, 4, 4, 2, 0, -1, 0, 1, 2, 3, 3),
        SoundType.AMBIENT to t(60, DEEP, OFF, false, 550, CONCERT, 1, 1, 1, 0, 0, -1, 0, 0, 1, 2),
        SoundType.MUSIC to t(90, ORIGINAL, OFF, false, 200, MUSIC, 2, 2, 1, 0, 0, 0, 1, 1, 2, 2),
        SoundType.ACTION to t(160, DEEP, MEDIUM, true, 600, GAME, 3, 3, 1, 0, 0, 1, 2, 2, 1, 1)
    )

    /**
     * [tone] : équilibre mesuré du morceau (voir [Tone]), ou null s'il n'est pas connu.
     * [tastes] : préférences retenues par famille.
     */
    fun tune(
        content: SoundContent,
        goal: SoundGoal,
        current: EqState,
        headphones: Boolean,
        tone: FloatArray? = null,
        tastes: Map<SoundType, Taste> = emptyMap()
    ): EqState {
        val bands = FloatArray(BAND_COUNT)
        var bass = 0f
        var space = 0f
        for ((type, share) in content.shares) {
            val target = TARGETS.getValue(type)
            for (i in bands.indices) bands[i] += target.bands[i] * share
            bass += target.bass * share
            space += target.space * share
        }
        val main = TARGETS.getValue(content.main)
        var mode = main.mode
        var dynamics = main.dynamics
        var clarity = main.clarity
        val voice = content.share(SoundType.VOICE)

        // Le morceau lui-même : on corrige ses défauts, et on renforce moins un grave déjà fort.
        if (tone != null) {
            val fix = Tone.correction(tone, content)
            for (i in bands.indices) bands[i] += fix[i]
            bass *= (1f - Tone.lowExcess(tone) / 12f).coerceIn(0.4f, 1.4f)
        }

        when (goal) {
            SoundGoal.MUSIC -> Unit
            SoundGoal.BASS -> {
                // Renforcer les basses d'une voix la rendrait confuse : l'effet suit la part de musique.
                bass += 150f * (1f - voice)
                if (mode == ORIGINAL) mode = DEEP
            }
            SoundGoal.VOICE -> { lift(bands, 4..6, 1.5f); lift(bands, 0..1, -1.5f); bass *= 0.6f }
            SoundGoal.CLARITY -> { clarity = true; lift(bands, 6..8, 1f); bass *= 0.8f }
            SoundGoal.DIALOG -> {
                clarity = true
                lift(bands, 4..6, 1f + voice)
                lift(bands, 0..2, -1f)
                bass *= 0.5f
                dynamics = MEDIUM
            }
            SoundGoal.HEADPHONES -> space = maxOf(space * 1.6f, 300f * (1f - voice))
        }

        // Goûts retenus, dosés selon la part de chaque famille.
        for ((type, share) in content.shares) {
            val taste = tastes[type] ?: continue
            bass += taste.bass * 40f * share
            lift(bands, 0..2, taste.bass * 0.75f * share)
            lift(bands, 4..6, taste.voice * 0.75f * share)
            lift(bands, 7..9, taste.treble * 0.75f * share)
        }
        return current.copy(
            bands = bands.map { ((it * 2f).roundToInt() / 2f).coerceIn(-MAX_DB, MAX_DB) },
            presetName = null,
            smartId = null,
            eqOn = true,
            bass = bass.roundToInt().coerceIn(0, MAX_AI_BASS),
            bassMode = mode,
            clarity = clarity,
            dynamics = dynamics,
            // La spatialisation n'a d'intérêt qu'au casque.
            virtualizer = if (headphones) space.roundToInt().coerceIn(0, 800) else 0,
            spatialMode = main.spatial
        )
    }

    /** L'IA ne dépasse jamais +15 dB de basses : au-delà, c'est à l'utilisateur de décider. */
    const val MAX_AI_BASS = 500

    /** Vrai si l'écart est audible : évite de retoucher le son pour rien. */
    fun differs(a: EqState, b: EqState): Boolean =
        a.bands.indices.any { abs(a.bands[it] - b.bands[it]) >= 1f } || abs(a.bass - b.bass) >= 30 ||
            abs(a.virtualizer - b.virtualizer) >= 100 || a.bassMode != b.bassMode ||
            a.spatialMode != b.spatialMode ||
            a.dynamics != b.dynamics || a.clarity != b.clarity || a.eqOn != b.eqOn

    private fun lift(bands: FloatArray, range: IntRange, db: Float) {
        for (i in range) bands[i] += db
    }
}
