package app.boostz.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

enum class SpatialMode { MUSIC, CONCERT, CINEMA, GAME }

/**
 * Son 3D de BoostZ (calculs purs, testés). Trois couches complémentaires :
 *  1. l'effet Virtualizer d'Android, s'il existe : il mélange les canaux (élargissement réel) ;
 *  2. un timbre différent à gauche et à droite au-dessus de 350 Hz : la scène s'ouvre,
 *     les graves restent au centre ;
 *  3. en option, une rotation du son autour de la tête (« 8D ») : l'oreille opposée à la source
 *     reçoit moins d'aigus que de graves, comme avec une vraie tête (ombre acoustique).
 *
 * Limite d'Android : une application ne peut pas décaler le son d'une oreille à l'autre dans le
 * temps, ni appliquer une vraie mesure de tête (HRTF) au son des autres applications.
 */
object Spatial {
    private class Shape(val virtualizer: Float, val width: Float, val tone: FloatArray)

    private fun shape(mode: SpatialMode): Shape = when (mode) {
        // Largeur naturelle, voix au centre, un peu d'air.
        SpatialMode.MUSIC -> Shape(0.75f, 3f, floatArrayOf(0f, 0f, 0f, 0f, -0.5f, 0f, 0.5f, 1.5f, 2f, 1.5f))
        // Recul dans la salle : haut-médium en retrait, bas-médium et air en avant.
        SpatialMode.CONCERT -> Shape(1f, 4.5f, floatArrayOf(0f, 0.5f, 1f, 1f, 0.5f, -1f, -1.5f, 0f, 1.5f, 2f))
        // Impact dans le grave, dialogues lisibles, effets larges.
        SpatialMode.CINEMA -> Shape(1f, 4f, floatArrayOf(1f, 1.5f, 1f, 0f, -0.5f, 0.5f, 1.5f, 2f, 1.5f, 1f))
        // Position des bruits (pas, tirs) : 2 à 8 kHz en avant, peu d'élargissement artificiel.
        SpatialMode.GAME -> Shape(0.85f, 1.5f, floatArrayOf(-1f, -1f, -1f, -1f, 0f, 1f, 3f, 3.5f, 2.5f, 1f))
    }

    /** Force du Virtualizer (0..1000) pour une intensité 0..1000. */
    fun virtualizer(mode: SpatialMode, amount: Int): Int =
        (amount.coerceIn(0, 1000) * shape(mode).virtualizer).roundToInt()

    /** Correction en dB des 10 bandes pour une oreille. */
    fun channelEq(mode: SpatialMode, amount: Int, left: Boolean): FloatArray {
        val a = amount.coerceIn(0, 1000) / 1000f
        val sh = shape(mode)
        return FloatArray(BAND_COUNT) { i ->
            val side = if ((i % 2 == 0) == left) 1f else -1f
            // Graves (< 350 Hz) identiques des deux côtés : ils restent centrés et pleins.
            val spread = if (i < FIRST_WIDE_BAND) 0f else side * sh.width
            (sh.tone[i] + spread) * a
        }
    }

    /**
     * Position de la source pour la rotation : [phase] 0..1 = un tour complet
     * (0 devant, 0,25 à droite, 0,5 derrière, 0,75 à gauche). Valeurs arrondies à 0,5 dB
     * pour n'envoyer à Android que les changements utiles.
     */
    fun rotation(phase: Float, left: Boolean): FloatArray {
        val angle = 2.0 * PI * phase
        val side = sin(angle).toFloat()          // -1 gauche .. +1 droite
        val behind = max(0f, -cos(angle).toFloat())
        val far = if (left) max(0f, side) else max(0f, -side)
        val near = if (left) max(0f, -side) else max(0f, side)
        return FloatArray(BAND_COUNT) { i ->
            val db = -HEAD_SHADOW[i] * far + NEAR_EAR[i] * near - REAR[i] * behind
            (db * 2f).roundToInt() / 2f
        }
    }

    const val MIN_TURN_S = 6
    const val MAX_TURN_S = 30
    private const val FIRST_WIDE_BAND = 4

    /** Atténuation (dB) à l'oreille opposée : faible dans le grave, forte dans l'aigu. */
    private val HEAD_SHADOW = floatArrayOf(2f, 2f, 3f, 4f, 5f, 6.5f, 8.5f, 11f, 14f, 16f)
    private val NEAR_EAR = floatArrayOf(0f, 0f, 0f, 0.5f, 1f, 1f, 1.5f, 2f, 2f, 2f)

    /** Un son venant de derrière perd de l'aigu (pavillon de l'oreille). */
    private val REAR = floatArrayOf(0f, 0f, 0f, 0f, 0.5f, 1f, 2f, 4f, 5f, 5f)
}
