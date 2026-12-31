package app.boostz.hearing

import app.boostz.audio.BASS_MAX_DB
import app.boostz.audio.LOUDNESS_MAX_DB

/**
 * Décide quand avertir que l'amplification devient forte. Un avertissement par palier franchi ;
 * il ne revient que si l'on est redescendu nettement (3 dB) avant de remonter.
 *
 * Sans limiteur, le gain est appliqué en entier et le son sature : les paliers sont 5 dB plus bas.
 */
class BoostWarning {
    enum class Level { NONE, HIGH, VERY_HIGH }

    private var announced = Level.NONE

    /** Renvoie le palier à annoncer, ou null. */
    fun update(volumeDb: Float, bassDb: Float, limiter: Boolean): Level? {
        val now = level(volumeDb, bassDb, limiter)
        if (now > announced) {
            announced = now
            return now
        }
        val relaxed = level(volumeDb + HYSTERESIS_DB, bassDb + HYSTERESIS_DB, limiter)
        if (relaxed < announced) announced = relaxed
        return null
    }

    companion object {
        private const val VOLUME_HIGH_DB = 15f
        private const val VOLUME_VERY_HIGH_DB = 24f
        private const val BASS_HIGH_DB = 20f
        private const val BASS_VERY_HIGH_DB = 27f
        private const val NO_LIMITER_DB = 5f
        private const val HYSTERESIS_DB = 3f

        private fun shift(limiter: Boolean) = if (limiter) 0f else NO_LIMITER_DB

        private fun calmVolumeDb(limiter: Boolean): Float = VOLUME_HIGH_DB - shift(limiter)
        private fun calmBassDb(limiter: Boolean): Float = BASS_HIGH_DB - shift(limiter)

        /**
         * Positions de molette les plus hautes sans avertissement : c'est là que ramène « Baisser ».
         * Arrondies vers le bas, sinon l'avertissement reviendrait aussitôt.
         */
        fun calmLoudness(limiter: Boolean): Int = (calmVolumeDb(limiter) / LOUDNESS_MAX_DB * 100f).toInt()
        fun calmBass(limiter: Boolean): Int = (calmBassDb(limiter) / BASS_MAX_DB * 1000f).toInt()

        fun level(volumeDb: Float, bassDb: Float, limiter: Boolean): Level {
            val d = shift(limiter)
            return when {
                volumeDb >= VOLUME_VERY_HIGH_DB - d || bassDb >= BASS_VERY_HIGH_DB - d -> Level.VERY_HIGH
                volumeDb > calmVolumeDb(limiter) || bassDb > calmBassDb(limiter) -> Level.HIGH
                else -> Level.NONE
            }
        }
    }
}
