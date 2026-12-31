package app.boostz.audio

import androidx.compose.runtime.Immutable
import app.boostz.ai.SoundGoal
import app.boostz.ai.SoundType
import app.boostz.ai.Taste
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

const val BAND_COUNT = 10
const val MAX_DB = 12f

/** Loudness : 0..100 % => 0..30 dB. */
const val LOUDNESS_MAX_DB = 30f

/** Clarté : légère mise en avant des voix et des détails. */
val CLARITY_CURVE = listOf(0f, 0f, 0f, -1.5f, -1f, 0f, 2.5f, 4f, 3.5f, 2f)

/** Stéréo large : écart de timbre entre gauche et droite au-dessus de 500 Hz (le grave reste centré). */
const val WIDE_DB = 5f

/** Bass booster : 0..1000 => 0..30 dB sous 80 Hz (pré-égaliseur). */
const val BASS_MAX_DB = 30f
const val BASS_FREQ_HZ = 80f
const val MIN_BASS_HZ = 50f
const val MAX_BASS_HZ = 160f
/** Limite de la bande « sub » du moteur de basses. */
const val SUB_HZ = 45f
const val MAX_TONE_DB = 6f

val BAND_CENTERS = floatArrayOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
val BAND_LABELS = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")

/** Limites hautes de chaque bande pour DynamicsProcessing (moyenne géométrique entre centres). */
val BAND_EDGES = floatArrayOf(44f, 88f, 177f, 354f, 707f, 1414f, 2828f, 5657f, 11314f, 20000f)

/** L'index correspond aux constantes PresetReverb (NONE = 0 ... PLATE = 6). */
val REVERB_NAMES = listOf(
    "Aucune", "Petite salle", "Salle moyenne", "Grande salle",
    "Hall moyen", "Grand hall", "Plaque"
)

enum class BassMode { ORIGINAL, DEEP, PUNCH, SUB }
enum class DynamicsMode { OFF, LIGHT, MEDIUM, NIGHT }
enum class SessionMode { AUTO, GLOBAL, PLAYERS }

@Immutable
data class EqState(
    val enabled: Boolean = false,
    val bands: List<Float> = List(BAND_COUNT) { 0f },
    val bass: Int = 0,          // 0..1000
    val loudness: Int = 0,      // 0..100 %
    val eqOn: Boolean = true,
    val wide: Boolean = false,
    val clarity: Boolean = false,
    val customBands: List<Float> = List(BAND_COUNT) { 0f },
    val reverb: Int = 0,        // index dans REVERB_NAMES
    val balance: Float = 0f,    // -1 (gauche) .. +1 (droite)
    val limiter: Boolean = false,       // désactivé par défaut : son plus fort, mais il sature
    val presetName: String? = null,     // null = Personnalisé
    val virtualizer: Int = 0,           // 0..1000 (intensité du son 3D)
    val spatialMode: SpatialMode = SpatialMode.MUSIC,
    val rotation: Boolean = false,      // rotation « 8D » autour de la tête
    val rotationSec: Int = 12,          // durée d'un tour
    val bassMode: BassMode = BassMode.ORIGINAL,
    val bassCutoff: Float = BASS_FREQ_HZ,
    val bassTone: Float = 0f,           // -6..+6 dB
    val trebleTone: Float = 0f,         // -6..+6 dB
    val dynamics: DynamicsMode = DynamicsMode.OFF,
    val normalizer: Boolean = false,
    val cleanBoost: Boolean = true,     // gain avant le limiteur
    val smartId: String? = null
) {
    /** Change une bande de l'égaliseur. null si l'indice ou la valeur est invalide : rien à appliquer. */
    fun withBand(index: Int, db: Float): EqState? {
        if (index !in bands.indices || db.isNaN()) return null
        val list = bands.toMutableList()
        list[index] = db.coerceIn(-MAX_DB, MAX_DB)
        return copy(bands = list, customBands = list, presetName = null, smartId = null)
    }
}

@Immutable
data class Settings(
    val startOnBoot: Boolean = true,
    val lang: String = "en",    // anglais par défaut
    val introSeen: Boolean = false,
    val sessionMode: SessionMode = SessionMode.AUTO,
    val hearingAlerts: Boolean = true,
    val hearingThreshold: Int = 65,         // indice d'écoute 40..90
    val breakMinutes: Int = 60,             // 0 = pas de rappel
    val deviceAutoApply: Boolean = true,
    val aiAuto: Boolean = false,
    val aiGoal: SoundGoal = SoundGoal.MUSIC,
    val aiTaste: Map<SoundType, Taste> = emptyMap()
)

@Immutable
data class Profile(val name: String, val state: EqState)

/** Réglages mémorisés pour un casque, des écouteurs ou une enceinte. */
@Immutable
data class DeviceProfile(val key: String, val label: String, val state: EqState)

@Immutable
data class Preset(val name: String, val gains: List<Float>)

@Immutable
data class EngineStatus(
    val attached: Boolean = false,
    val dynamicsProcessing: Boolean = false,
    val virtualizer: Boolean = false,
    val reverb: Boolean = false,
    val controlLost: Boolean = false,
    /** Effets attachés au mix global : la réverbération d'Android n'y agit pas. */
    val globalMode: Boolean = false,
    val playerSessions: Int = 0
)

private fun g(vararg v: Int): List<Float> = v.map { it.toFloat() }

val PRESETS = listOf(
    Preset("Plat", g(0, 0, 0, 0, 0, 0, 0, 0, 0, 0)),
    Preset("Pop", g(-1, 1, 3, 4, 3, 0, -1, -1, 1, 2)),
    Preset("Rock", g(5, 4, 3, 1, -1, -1, 2, 3, 4, 5)),
    Preset("Hip-Hop", g(6, 5, 2, 3, -1, -1, 2, 0, 2, 3)),
    Preset("Électronique", g(6, 5, 2, 0, -2, 2, 1, 2, 5, 6)),
    Preset("Jazz", g(3, 2, 1, 2, -2, -2, 0, 1, 2, 3)),
    Preset("Classique", g(4, 3, 2, 1, -1, -1, 0, 2, 3, 4)),
    Preset("Vocal", g(-3, -2, -1, 1, 4, 4, 3, 1, 0, -1))
)

// ---------------------------------------------------------------- JSON

/** Échelle des molettes : 2 et avant, basses +15 dB ; 4, volume et basses +50 dB ; 3 et 5, +30 dB. */
private const val STATE_VERSION = 5

fun EqState.toJson(): JSONObject {
    val o = JSONObject()
    o.put("v", STATE_VERSION)
    o.put("enabled", enabled)
    val arr = JSONArray()
    bands.forEach { arr.put(it.toDouble()) }
    o.put("bands", arr)
    o.put("bass", bass)
    o.put("loud", loudness)
    o.put("eqOn", eqOn)
    o.put("wide", wide)
    o.put("clar", clarity)
    val custom = JSONArray()
    customBands.forEach { custom.put(it.toDouble()) }
    o.put("custom", custom)
    o.put("rev", reverb)
    o.put("bal", balance.toDouble())
    o.put("lim", limiter)
    o.put("preset", presetName ?: "")
    o.put("virt", virtualizer)
    o.put("smode", spatialMode.name)
    o.put("rot", rotation)
    o.put("rotsec", rotationSec)
    o.put("bmode", bassMode.name)
    o.put("bcut", bassCutoff.toDouble())
    o.put("btone", bassTone.toDouble())
    o.put("ttone", trebleTone.toDouble())
    o.put("dyn", dynamics.name)
    o.put("norm", normalizer)
    o.put("clean", cleanBoost)
    o.put("smart", smartId ?: "")
    return o
}

/** Un profil partagé peut contenir n'importe quoi. « NaN » passerait les bornes et bloquerait la sauvegarde. */
private fun finite(v: Double, default: Double = 0.0): Float =
    (if (v.isNaN() || v.isInfinite()) default else v).toFloat()

fun eqStateFromJson(o: JSONObject): EqState {
    val arr = o.optJSONArray("bands")
    val bands = List(BAND_COUNT) { i ->
        finite(arr?.optDouble(i, 0.0) ?: 0.0).coerceIn(-MAX_DB, MAX_DB)
    }
    val preset = o.optString("preset", "")
    val customArr = o.optJSONArray("custom")
    val custom = List(BAND_COUNT) { i ->
        finite(customArr?.optDouble(i, 0.0) ?: 0.0).coerceIn(-MAX_DB, MAX_DB)
    }
    // Anciennes sauvegardes et profils partagés : même nombre de décibels sur la nouvelle échelle.
    val version = o.optInt("v", 2)
    val oldLoudMax = if (version == 4) 50f else LOUDNESS_MAX_DB
    val oldBassMax = if (version < 3) 15f else if (version == 4) 50f else BASS_MAX_DB
    val loudness = o.optInt("loud", 0).coerceIn(0, 100) * oldLoudMax / LOUDNESS_MAX_DB
    val bass = o.optInt("bass", 0).coerceIn(0, 1000) * oldBassMax / BASS_MAX_DB
    return EqState(
        enabled = o.optBoolean("enabled", false),
        bands = bands,
        bass = bass.roundToInt().coerceAtMost(1000),
        loudness = loudness.roundToInt().coerceAtMost(100),
        eqOn = o.optBoolean("eqOn", true),
        wide = o.optBoolean("wide", false),
        clarity = o.optBoolean("clar", false),
        customBands = custom,
        reverb = o.optInt("rev", 0).coerceIn(0, REVERB_NAMES.lastIndex),
        balance = finite(o.optDouble("bal", 0.0)).coerceIn(-1f, 1f),
        limiter = o.optBoolean("lim", false),
        presetName = if (preset.isEmpty()) null else preset,
        virtualizer = o.optInt("virt", 0).coerceIn(0, 1000),
        spatialMode = enumOr(o.optString("smode", ""), SpatialMode.MUSIC),
        rotation = o.optBoolean("rot", false),
        rotationSec = o.optInt("rotsec", 12).coerceIn(Spatial.MIN_TURN_S, Spatial.MAX_TURN_S),
        bassMode = enumOr(o.optString("bmode", ""), BassMode.ORIGINAL),
        bassCutoff = finite(o.optDouble("bcut", BASS_FREQ_HZ.toDouble()), BASS_FREQ_HZ.toDouble()).coerceIn(MIN_BASS_HZ, MAX_BASS_HZ),
        bassTone = finite(o.optDouble("btone", 0.0)).coerceIn(-MAX_TONE_DB, MAX_TONE_DB),
        trebleTone = finite(o.optDouble("ttone", 0.0)).coerceIn(-MAX_TONE_DB, MAX_TONE_DB),
        dynamics = enumOr(o.optString("dyn", ""), DynamicsMode.OFF),
        normalizer = o.optBoolean("norm", false),
        cleanBoost = o.optBoolean("clean", true),
        smartId = o.optString("smart", "").ifEmpty { null }
    )
}

fun Settings.toJson(): JSONObject {
    val o = JSONObject()
    o.put("boot", startOnBoot)
    o.put("lang", lang)
    o.put("intro", introSeen)
    o.put("session", sessionMode.name)
    o.put("alerts", hearingAlerts)
    o.put("thr", hearingThreshold)
    o.put("break", breakMinutes)
    o.put("devauto", deviceAutoApply)
    o.put("ai", aiAuto)
    o.put("aigoal", aiGoal.name)
    o.put("taste", Taste.encode(aiTaste))
    return o
}

fun settingsFromJson(o: JSONObject): Settings = Settings(
    startOnBoot = o.optBoolean("boot", true),
    lang = o.optString("lang", "en"),
    introSeen = o.optBoolean("intro", false),
    sessionMode = enumOr(o.optString("session", ""), SessionMode.AUTO),
    hearingAlerts = o.optBoolean("alerts", true),
    hearingThreshold = o.optInt("thr", 65).coerceIn(40, 90),
    breakMinutes = o.optInt("break", 60).coerceIn(0, 240),
    deviceAutoApply = o.optBoolean("devauto", true),
    aiAuto = o.optBoolean("ai", false),
    aiGoal = enumOr(o.optString("aigoal", ""), SoundGoal.MUSIC),
    aiTaste = Taste.decode(o.optString("taste", ""))
)

private inline fun <reified T : Enum<T>> enumOr(name: String, default: T): T =
    enumValues<T>().firstOrNull { it.name == name } ?: default
