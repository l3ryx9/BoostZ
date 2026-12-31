package app.boostz.hearing

/**
 * Décide quand avertir que l'amplification devient forte. Un avertissement par palier franchi ;
 * il ne revient que si l'on est redescendu nettement (3 dB) avant de remonter.
 */
class BoostWarning {
    enum class Level { NONE, HIGH, VERY_HIGH }

    private var announced = Level.NONE

    /** Renvoie le palier à annoncer, ou null. */
    fun update(volumeDb: Float, bassDb: Float): Level? {
        val now = level(volumeDb, bassDb)
        if (now > announced) {
            announced = now
            return now
        }
        val relaxed = level(volumeDb + HYSTERESIS_DB, bassDb + HYSTERESIS_DB)
        if (relaxed < announced) announced = relaxed
        return null
    }

    companion object {
        const val VOLUME_HIGH_DB = 15f
        const val VOLUME_VERY_HIGH_DB = 24f
        const val BASS_HIGH_DB = 20f
        const val BASS_VERY_HIGH_DB = 27f
        private const val HYSTERESIS_DB = 3f

        fun level(volumeDb: Float, bassDb: Float): Level = when {
            volumeDb >= VOLUME_VERY_HIGH_DB || bassDb >= BASS_VERY_HIGH_DB -> Level.VERY_HIGH
            volumeDb > VOLUME_HIGH_DB || bassDb > BASS_HIGH_DB -> Level.HIGH
            else -> Level.NONE
        }
    }
}
