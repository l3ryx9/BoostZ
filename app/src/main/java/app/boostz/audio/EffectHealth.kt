package app.boostz.audio

import java.util.concurrent.atomic.AtomicBoolean

/**
 * Santé d'un effet audio. Sans dépendance Android : testable avec de faux effets.
 *
 * Un effet dont une autre application a pris le contrôle reste souvent « activé » alors qu'il
 * n'écoute plus nos réglages : il est donc défectueux.
 */
object EffectHealth {
    /** Un effet libéré ou perdu par le serveur audio lève une exception au lieu de répondre. */
    fun isHealthy(hasControl: () -> Boolean, isEnabled: () -> Boolean): Boolean =
        try {
            hasControl() && isEnabled()
        } catch (e: RuntimeException) {
            false
        }
}

/**
 * Décide quand réparer les effets.
 *  - une seule réparation à la fois, même si plusieurs contrôles arrivent ensemble ;
 *  - deux contrôles défectueux de suite avant d'agir : un état passager n'est pas une panne ;
 *  - délai qui double après chaque réparation, puis abandon : deux égaliseurs qui se disputent la
 *    même sortie ne doivent pas se la reprendre sans fin, et un téléphone qui refuse les effets
 *    ne doit pas les recréer éternellement. [reset] redonne sa chance au moteur.
 */
class RepairGate {
    private val running = AtomicBoolean(false)
    private val resetAsked = AtomicBoolean(false)

    // Lus et modifiés uniquement par celui qui détient [running].
    private var badChecks = 0
    private var attempts = 0
    private var nextAllowedAt = 0L
    private var healthySince = NEVER

    /** Heure de la dernière réparation (horloge fournie à [check]), ou -1. */
    @Volatile
    var lastRepairAt = NEVER
        private set

    /** À appeler quand la situation change : action de l'utilisateur, nouvelle sortie audio. */
    fun reset() = resetAsked.set(true)

    /**
     * Contrôle les effets et les répare si nécessaire. Renvoie true si une réparation a été tentée.
     * Une exception de [repair] remonte à l'appelant, mais le verrou est toujours rendu et la
     * tentative est toujours comptée.
     */
    fun check(clock: () -> Long, isBroken: () -> Boolean, repair: () -> Unit): Boolean {
        if (!running.compareAndSet(false, true)) return false
        try {
            if (resetAsked.getAndSet(false)) {
                attempts = 0
                nextAllowedAt = 0L
            }
            if (!isBroken()) {
                val now = clock()
                badChecks = 0
                if (healthySince == NEVER) healthySince = now
                if (now - healthySince >= STABLE_MS) attempts = 0
                return false
            }
            healthySince = NEVER
            badChecks++
            if (badChecks < CONFIRMATIONS || attempts >= MAX_ATTEMPTS || clock() < nextAllowedAt) return false
            try {
                repair()
            } finally {
                val now = clock()
                badChecks = 0
                lastRepairAt = now
                nextAllowedAt = now + minOf(FIRST_DELAY_MS shl attempts, MAX_DELAY_MS)
                attempts++
            }
            return true
        } finally {
            running.set(false)
        }
    }

    companion object {
        const val CONFIRMATIONS = 2
        const val MAX_ATTEMPTS = 6
        const val FIRST_DELAY_MS = 30_000L
        const val MAX_DELAY_MS = 10 * 60_000L

        /** Durée de bon fonctionnement après laquelle les échecs passés sont oubliés. */
        const val STABLE_MS = 2 * 60_000L
        private const val NEVER = -1L
    }
}
