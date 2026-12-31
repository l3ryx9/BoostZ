package app.boostz.audio

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow

/**
 * Exécute [block] au plus une fois par [periodMs], toujours avec le dernier état connu.
 *
 * Avec un simple anti-rebond, une molette tournée sans pause (une valeur toutes les 8 à 16 ms)
 * repousse sans cesse l'application : le son ne changerait qu'à l'arrêt du doigt. Une erreur dans
 * [block] est signalée à [onError] sans arrêter les applications suivantes.
 */
suspend fun Flow<Unit>.collectPaced(periodMs: Long, onError: (Exception) -> Unit, block: () -> Unit) {
    collect {
        delay(periodMs)
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onError(e)
        }
    }
}
