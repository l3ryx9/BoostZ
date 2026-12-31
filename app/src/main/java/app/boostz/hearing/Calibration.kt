package app.boostz.hearing

/**
 * Point d'extension pour une vraie mesure acoustique.
 *
 * Convertir un niveau numérique (dBFS) en dB SPL exige, pour CHAQUE couple téléphone + casque,
 * un décalage mesuré avec un sonomètre et un coupleur (ou une oreille artificielle).
 * Tant qu'aucune donnée mesurée n'existe, [offsetDb] renvoie null et l'application n'affiche
 * aucune valeur en dB SPL.
 */
interface AcousticCalibration {
    /** Décalage dBFS → dB SPL mesuré pour cet appareil de sortie, ou null si inconnu. */
    fun offsetDb(deviceKey: String): Float?
}

object NoCalibration : AcousticCalibration {
    override fun offsetDb(deviceKey: String): Float? = null
}
