package app.boostz.audio

import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * Calculs audio purs (aucune dépendance Android) : testés par les tests unitaires.
 * Le moteur [EqEngine] ne fait qu'envoyer ces valeurs aux effets Android.
 */
object Dsp {
    /** Nombre de bandes du pré-égaliseur (moteur de basses). Fixe : DynamicsProcessing l'impose. */
    const val PRE_BANDS = 4
    const val MBC_BANDS = 3

    private const val BASS_GUARD_DB = -7f
    private val MBC_EDGES = listOf(160f, 2500f, 20000f)

    data class PreBand(val cutoffHz: Float, val gainDb: Float)

    data class MbcBandParams(
        val cutoffHz: Float,
        val attackMs: Float,
        val releaseMs: Float,
        val ratio: Float,
        val thresholdDb: Float,
        val kneeDb: Float,
        val postGainDb: Float
    )

    data class LimiterParams(
        val attackMs: Float,
        val releaseMs: Float,
        val ratio: Float,
        val thresholdDb: Float,
        val postGainDb: Float
    )

    /** Courbe 10 bandes envoyée au post-égaliseur : réglages + clarté + basses / aigus. */
    fun eqCurve(s: EqState): List<Float> = List(BAND_COUNT) { i ->
        val user = if (s.eqOn) s.bands.getOrElse(i) { 0f } else 0f
        val clarity = if (s.clarity) CLARITY_CURVE[i] else 0f
        val tone = s.bassTone * BASS_SHELF[i] + s.trebleTone * TREBLE_SHELF[i]
        (user + clarity + tone).coerceIn(-15f, 15f)
    }

    /**
     * Moteur de basses. Le mode ORIGINAL reproduit le bass booster d'origine
     * (gain constant sous la fréquence choisie, 80 Hz par défaut).
     */
    fun preBands(bass: Int, mode: BassMode, cutoffHz: Float): List<PreBand> {
        val g = bassDb(bass)
        val cut = cutoffHz.coerceIn(MIN_BASS_HZ, MAX_BASS_HZ)
        val w = when (mode) {
            BassMode.ORIGINAL -> floatArrayOf(1f, 1f, 0f)
            BassMode.DEEP -> floatArrayOf(1f, 0.85f, 0.3f)
            BassMode.PUNCH -> floatArrayOf(0.25f, 1f, 0.35f)
            BassMode.SUB -> floatArrayOf(1f, 0.2f, 0f)
        }
        return listOf(
            PreBand(SUB_HZ, g * w[0]),
            PreBand(cut, g * w[1]),
            PreBand(250f, g * w[2]),
            PreBand(20000f, 0f)
        )
    }

    fun loudnessDb(percent: Int): Float = percent.coerceIn(0, 100) * LOUDNESS_MAX_DB / 100f

    fun bassDb(bass: Int): Float = bass.coerceIn(0, 1000) * BASS_MAX_DB / 1000f

    /** L'inverse de [bassDb] : position de la molette pour un nombre de décibels. */
    fun bassFromDb(db: Float): Int = (db / BASS_MAX_DB * 1000f).roundToInt().coerceIn(0, 1000)

    /** Équilibre -1..1 : on atténue le côté opposé jusqu'à -20 dB, comme l'original. */
    fun channelGainDb(balance: Float, left: Boolean): Float {
        val a = if (left) balance.coerceIn(0f, 1f) else (-balance).coerceIn(0f, 1f)
        return -20f * a
    }

    /** En boost « propre », le gain est appliqué AVANT le limiteur, qui peut alors le retenir. */
    fun inputGainDb(s: EqState, loudDb: Float): Float =
        if (s.limiter && s.cleanBoost) loudDb else 0f

    /**
     * Le limiteur d'Android (AOSP, DPFrequency.cpp) mesure l'énergie moyenne de chaque bloc, pas
     * les crêtes, et n'écrête rien en sortie. Le seuil « propre » garde donc une marge pour les
     * crêtes. Valeurs calibrées par simulation, voir docs/DOCUMENTATION_TECHNIQUE.md.
     */
    fun limiter(s: EqState, loudDb: Float, left: Boolean): LimiterParams {
        val channel = channelGainDb(s.balance, left)
        return when {
            !s.limiter -> LimiterParams(1f, 60f, 1f, 0f, channel + loudDb)
            s.cleanBoost -> LimiterParams(1f, 80f, 20f, cleanThreshold(s, loudDb), channel)
            // Comportement d'origine : limiteur Android par défaut, gain appliqué après.
            else -> LimiterParams(1f, 60f, 10f, -2f, channel + loudDb)
        }
    }

    /**
     * Sans gain ajouté, le limiteur est transparent (-2 dB). Jusqu'à +15 dB il reste strict : pas de
     * saturation. Au-delà il laisse passer plus de niveau, pour que la molette continue de monter
     * jusqu'à +30 dB (environ 6 % de crêtes écrêtées au maximum sur une musique forte).
     */
    private fun cleanThreshold(s: EqState, loudDb: Float): Float {
        val volume = when {
            loudDb <= 6f -> -2f - 5f * loudDb / 6f
            loudDb <= 15f -> -7f
            else -> -7f + 3f * ((loudDb - 15f) / 15f).coerceAtMost(1f)
        }
        val drive = bassDb(s.bass) + maxOf(0f, eqCurve(s).max())
        return minOf(volume, -2f - 3f * (drive / 6f).coerceIn(0f, 1f))
    }

    /** « Avant » du bouton Avant / Après : la chaîne reste en place mais ne modifie plus le son. */
    val NEUTRAL = EqState(enabled = true, limiter = false)

    /**
     * Compresseur 3 bandes (contrôle dynamique + normaliseur).
     * Désactivé = valeurs NEUTRES (ratio 1:1, aucun gain) : Android traite les bandes du
     * compresseur même quand elles sont marquées « désactivées ».
     *
     * La bande grave sert aussi de protection au Bass Booster : sans elle, +30 dB de basses font
     * chuter le reste de la musique de 7 à 14 dB (le limiteur baisse tout). Avec elle, d'environ 1 dB.
     *
     * [inputDb] : boost déjà appliqué avant cet étage. Les seuils suivent, pour que l'équilibre
     * reste le même quel que soit le volume.
     */
    fun mbc(s: EqState, inputDb: Float): List<MbcBandParams> {
        val mode = s.dynamics
        val normalizer = s.normalizer
        var ratio = 1f
        var threshold = 0f
        var makeup = 0f
        when (mode) {
            DynamicsMode.OFF -> Unit
            DynamicsMode.LIGHT -> { ratio = 1.6f; threshold = -18f; makeup = 2f }
            DynamicsMode.MEDIUM -> { ratio = 2.5f; threshold = -24f; makeup = 4f }
            DynamicsMode.NIGHT -> { ratio = 4f; threshold = -32f; makeup = 5f }
        }
        var attack = 10f
        var release = 120f
        if (normalizer) {
            // Réaction lente : égalise les morceaux entre eux sans écraser les percussions.
            ratio = maxOf(ratio, 3f)
            threshold = minOf(threshold, -26f)
            makeup = maxOf(makeup, 6f)
            attack = 80f
            release = 900f
        }
        val knee = if (ratio > 1f) 6f else 0f
        return MBC_EDGES.mapIndexed { i, edge ->
            if (i == 0 && s.bass > 0 && s.limiter) {
                MbcBandParams(edge, 5f, 120f, 6f, BASS_GUARD_DB + inputDb, 6f, makeup)
            } else {
                MbcBandParams(edge, attack, release, ratio, threshold + inputDb, knee, makeup)
            }
        }
    }

    /**
     * Correction propre à une oreille : son 3D, rotation, ou « stéréo large » simple.
     * [phase] : position de la rotation, 0..1.
     */
    fun channelOffsets(s: EqState, left: Boolean, phase: Float): FloatArray {
        val out = if (s.virtualizer > 0) {
            Spatial.channelEq(s.spatialMode, s.virtualizer, left)
        } else {
            FloatArray(BAND_COUNT) { i ->
                if (!s.wide || i < 4) 0f else if ((i % 2 == 0) == left) WIDE_DB else -WIDE_DB
            }
        }
        if (s.rotation) {
            val turn = Spatial.rotation(phase, left)
            for (i in out.indices) out[i] += turn[i]
        }
        return out
    }

    /**
     * Repli sans DynamicsProcessing (Android 6 à 8) : l'effet BassBoost plafonne vers +15 dB.
     * Le reste est demandé à l'égaliseur du téléphone, dans la limite de ce qu'il accepte.
     */
    fun legacyBassStrength(bass: Int): Int = (bassDb(bass) / 15f * 1000f).toInt().coerceIn(0, 1000)

    fun legacyBands(s: EqState): List<Float> {
        val extra = maxOf(0f, bassDb(s.bass) - 15f)
        return eqCurve(s).mapIndexed { i, v -> if (i <= 1) v + extra else v }
    }

    /** Interpolation logarithmique de la courbe 10 bandes (repli sur l'Equalizer système). */
    fun interpolate(bands: List<Float>, hz: Float): Float {
        if (hz <= BAND_CENTERS.first()) return bands.first()
        if (hz >= BAND_CENTERS.last()) return bands.last()
        for (i in 0 until BAND_COUNT - 1) {
            val a = BAND_CENTERS[i]
            val b = BAND_CENTERS[i + 1]
            if (hz in a..b) {
                val t = ln(hz / a) / ln(b / a)
                return bands[i] + (bands[i + 1] - bands[i]) * t
            }
        }
        return 0f
    }

    /** Ce qui est réellement appliqué quand les modules avancés sont verrouillés (édition commerciale). */
    fun entitled(s: EqState, premium: Boolean): EqState =
        if (premium) s else s.copy(
            virtualizer = 0,
            rotation = false,
            bassMode = BassMode.ORIGINAL,
            bassCutoff = BASS_FREQ_HZ,
            dynamics = DynamicsMode.OFF,
            normalizer = false
        )

    private val BASS_SHELF = floatArrayOf(1f, 1f, 0.8f, 0.4f, 0f, 0f, 0f, 0f, 0f, 0f)
    private val TREBLE_SHELF = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0.3f, 0.7f, 1f, 1f)
}
