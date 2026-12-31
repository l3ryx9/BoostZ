package app.boostz.ai

/** Familles de sons que BoostZ sait distinguer (regroupement des 521 étiquettes de YAMNet). */
enum class SoundType { VOICE, SINGING, ACOUSTIC, ROCK, URBAN, ELECTRONIC, POP, MUSIC, ACTION }

/** Ce que l'IA a entendu : part de chaque famille (somme = 1), de la plus forte à la plus faible. */
data class SoundContent(val shares: List<Pair<SoundType, Float>>) {
    val main: SoundType get() = shares.first().first
    fun share(type: SoundType): Float = shares.firstOrNull { it.first == type }?.second ?: 0f
}

/** Regroupe les scores du réseau en familles. */
class ContentReader(labels: List<String>) {
    private class Group(val type: SoundType, val music: Boolean, val items: List<Pair<Int, Float>>)

    private val index = labels.withIndex().associate { it.value to it.index }
    private val music = index.getValue("Music")

    /** Les étiquettes de genre de YAMNet sont prudentes (scores faibles) : elles pèsent davantage. */
    private fun group(type: SoundType, music: Boolean, vararg sets: Pair<Float, List<String>>) =
        Group(type, music, sets.flatMap { (gain, names) -> names.map { index.getValue(it) to gain } })

    private val groups = listOf(
        group(
            SoundType.VOICE, false,
            1f to listOf("Speech", "Conversation", "Narration, monologue", "Child speech, kid speaking", "Speech synthesizer")
        ),
        group(
            SoundType.SINGING, false,
            2f to listOf("Singing", "Choir", "Chant", "Child singing", "Synthetic singing"),
            4f to listOf("Vocal music", "A capella", "Opera", "Gospel music")
        ),
        group(
            SoundType.ACOUSTIC, true,
            1.5f to listOf(
                "Orchestra", "Bowed string instrument", "String section", "Violin, fiddle", "Cello", "Double bass",
                "Piano", "Harpsichord", "Wind instrument, woodwind instrument", "Flute", "Clarinet", "Saxophone",
                "Brass instrument", "Trumpet", "French horn", "Trombone", "Harp", "Acoustic guitar",
                "Mallet percussion", "Accordion"
            ),
            4f to listOf(
                "Classical music", "Jazz", "Folk music", "Flamenco", "Bluegrass", "Country", "Swing music",
                "Traditional music", "New-age music", "Blues"
            )
        ),
        group(
            SoundType.ROCK, true,
            2f to listOf("Electric guitar"),
            4f to listOf(
                "Rock music", "Heavy metal", "Punk rock", "Grunge", "Progressive rock", "Rock and roll", "Psychedelic rock"
            )
        ),
        group(
            SoundType.URBAN, true,
            1f to listOf("Drum machine"),
            3f to listOf("Rapping", "Beatboxing", "Scratching (performance technique)"),
            4f to listOf("Hip hop music", "Rhythm and blues", "Soul music", "Reggae", "Funk", "Afrobeat")
        ),
        group(
            SoundType.ELECTRONIC, true,
            1f to listOf("Synthesizer"),
            4f to listOf(
                "Electronic music", "House music", "Techno", "Dubstep", "Drum and bass", "Electronica",
                "Electronic dance music", "Trance music", "Ambient music"
            )
        ),
        group(SoundType.POP, true, 4f to listOf("Pop music", "Disco", "Dance music", "Music of Latin America", "Salsa music")),
        group(
            SoundType.ACTION, false,
            1.5f to listOf(
                "Explosion", "Gunshot, gunfire", "Machine gun", "Artillery fire", "Eruption", "Boom", "Thunderstorm",
                "Vehicle", "Engine", "Race car, auto racing", "Sound effect", "Smash, crash", "Whoosh, swoosh, swish"
            ),
            4f to listOf("Video game music")
        )
    )

    /** Poids bruts par famille, ou null si rien de reconnaissable (silence, bruit de fond). */
    fun weigh(scores: FloatArray): FloatArray? {
        val out = FloatArray(SoundType.entries.size)
        val m = scores[music]
        for (g in groups) {
            val evidence = minOf(1f, g.items.maxOf { (i, gain) -> scores[i] * gain })
            // Un genre musical ne compte que si le réseau entend bien de la musique.
            out[g.type.ordinal] = if (g.music) evidence * m else evidence
        }
        out[SoundType.MUSIC.ordinal] = GENERIC * m
        return if (out.max() < MIN_EVIDENCE) null else out
    }

    companion object {
        private const val GENERIC = 0.22f
        private const val MIN_EVIDENCE = 0.12f

        fun content(weights: FloatArray): SoundContent {
            // Au carré : la famille dominante ressort, les indices faibles s'effacent.
            val sq = FloatArray(weights.size) { weights[it] * weights[it] }
            val total = sq.sum().coerceAtLeast(1e-6f)
            return SoundContent(
                SoundType.entries.map { it to sq[it.ordinal] / total }.filter { it.second > 0.03f }
                    .sortedByDescending { it.second }
            )
        }
    }
}

/** Lisse les analyses successives : le son ne change pas à chaque seconde. */
class ContentSmoother {
    private var state: FloatArray? = null

    fun add(weights: FloatArray): FloatArray {
        val old = state
        val next = if (old == null) weights.copyOf() else FloatArray(weights.size) { old[it] * 0.55f + weights[it] * 0.45f }
        state = next
        return next
    }

    fun reset() {
        state = null
    }
}
