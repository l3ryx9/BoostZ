package app.boostz.hearing

/**
 * Indice d'écoute BoostZ (0..100), calculé à partir de valeurs NUMÉRIQUES :
 * niveau du signal (dBFS), atténuation du volume système et boost appliqué.
 * Ce ne sont PAS des décibels acoustiques (dB SPL / dB(A)) : sans calibration du casque,
 * le volume réel dans l'oreille est inconnu.
 */
object Exposure {
    enum class Level { NORMAL, HIGH, VERY_HIGH }

    /** Niveau moyen supposé d'un morceau quand le signal n'est pas analysé. */
    const val TYPICAL_PROGRAM_DBFS = -14f
    private const val RANGE_DB = 50f
    const val VERY_HIGH_MARGIN = 15

    /**
     * [signalDbfs] : niveau analysé, ou null. Le signal capturé peut déjà inclure le volume
     * système : il ne sert qu'à RELEVER l'estimation, jamais à l'abaisser.
     */
    fun index(signalDbfs: Float?, volumeDb: Float, boostDb: Float): Int {
        if (volumeDb <= -90f) return 0
        val signal = maxOf(signalDbfs ?: TYPICAL_PROGRAM_DBFS, TYPICAL_PROGRAM_DBFS)
        // Un signal numérique ne peut pas dépasser la pleine échelle.
        val digital = minOf(signal + boostDb, -1f)
        val effective = digital + volumeDb
        return ((effective + RANGE_DB) / RANGE_DB * 100f).toInt().coerceIn(0, 100)
    }

    fun level(index: Int, threshold: Int): Level = when {
        index >= minOf(threshold + VERY_HIGH_MARGIN, 95) -> Level.VERY_HIGH
        index >= threshold -> Level.HIGH
        else -> Level.NORMAL
    }
}

/** Temps d'écoute continue. Une coupure de 5 minutes remet le compteur à zéro. */
class BreakTracker(private val resetAfterMs: Long = 5 * 60_000L) {
    private var listenedMs = 0L
    private var silentMs = 0L
    private var last = -1L

    /** À appeler régulièrement ; renvoie la durée d'écoute continue en millisecondes. */
    fun update(nowMs: Long, playing: Boolean): Long {
        // Un long trou (processus suspendu) ne compte pas comme de l'écoute.
        val dt = if (last < 0) 0L else (nowMs - last).coerceAtLeast(0L)
        last = nowMs
        if (playing) {
            if (dt <= 60_000L) listenedMs += dt
            silentMs = 0L
        } else {
            silentMs += dt
            if (silentMs >= resetAfterMs) listenedMs = 0L
        }
        return listenedMs
    }

    fun reset() {
        listenedMs = 0L
        silentMs = 0L
    }
}
