package app.boostz.audio

import kotlin.math.ln

/**
 * Calculs audio purs (aucune dépendance Android) : testés par les tests unitaires.
 * Le moteur [EqEngine] ne fait qu'envoyer ces valeurs aux effets Android.
 */
object Dsp {
    /** Nombre de bandes du pré-égaliseur (moteur de basses). Fixe : DynamicsProcessing l'impose. */
    const val PRE_BANDS = 4
    const val MBC_BANDS = 3

    /** Plafond du boost tant que « boost élevé » n'est pas activé : 50 % = +15 dB. */
    const val SAFE_LOUDNESS_PERCENT = 50

    const val CLEAN_THRESHOLD_DB = -8f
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
        val g = bass.coerceIn(0, 1000) / 1000f * BASS_MAX_DB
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

    /** Pourcentage de loudness réellement appliqué, plafond de sécurité compris. */
    fun loudnessPercent(requested: Int, highBoost: Boolean): Int =
        requested.coerceIn(0, if (highBoost) 100 else SAFE_LOUDNESS_PERCENT)

    fun loudnessDb(requested: Int, highBoost: Boolean): Float =
        loudnessPercent(requested, highBoost) / 100f * LOUDNESS_MAX_DB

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
     * crêtes : -8 dBFS RMS (calibré par simulation, voir docs/DOCUMENTATION_TECHNIQUE.md).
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

    /** Sans gain ajouté, rien ne peut saturer : le limiteur reste transparent (-2 dB), puis descend. */
    private fun cleanThreshold(s: EqState, loudDb: Float): Float {
        val bass = s.bass.coerceIn(0, 1000) / 1000f * BASS_MAX_DB
        val drive = loudDb + bass + maxOf(0f, eqCurve(s).max())
        return -2f + (CLEAN_THRESHOLD_DB + 2f) * (drive / 6f).coerceIn(0f, 1f)
    }

    /** « Avant » du bouton Avant / Après : la chaîne reste en place mais ne modifie plus le son. */
    val NEUTRAL = EqState(enabled = true, limiter = false)

    /**
     * Compresseur 3 bandes (contrôle dynamique + normaliseur).
     * Désactivé = valeurs NEUTRES (ratio 1:1, aucun gain) : Android traite les bandes du
     * compresseur même quand elles sont marquées « désactivées ».
     */
    fun mbc(mode: DynamicsMode, normalizer: Boolean): List<MbcBandParams> {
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
        return MBC_EDGES.map { MbcBandParams(it, attack, release, ratio, threshold, knee, makeup) }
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

    /** Ce que la version gratuite applique réellement : les modules Premium sont neutralisés. */
    fun entitled(s: EqState, premium: Boolean): EqState =
        if (premium) s else s.copy(
            virtualizer = 0,
            bassMode = BassMode.ORIGINAL,
            bassCutoff = BASS_FREQ_HZ,
            dynamics = DynamicsMode.OFF,
            normalizer = false
        )

    private val BASS_SHELF = floatArrayOf(1f, 1f, 0.8f, 0.4f, 0f, 0f, 0f, 0f, 0f, 0f)
    private val TREBLE_SHELF = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0.3f, 0.7f, 1f, 1f)
}
