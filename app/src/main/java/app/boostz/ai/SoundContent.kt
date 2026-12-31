package app.boostz.ai

/** Familles de sons que BoostZ sait distinguer (regroupement des 521 étiquettes de YAMNet). */
enum class SoundType {
    VOICE, SINGING, CLASSICAL, JAZZ, ACOUSTIC, ROCK, METAL, POP, HIPHOP, RNB, REGGAE, LATIN,
    ELECTRONIC, AMBIENT, MUSIC, ACTION;

    /** Musique « complète » (basse, batterie, voix) : un grave absent y est un vrai manque. */
    val fullMix: Boolean
        get() = when (this) {
            ROCK, METAL, POP, HIPHOP, RNB, REGGAE, LATIN, ELECTRONIC, MUSIC -> true
            else -> false
        }
}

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
            SoundType.CLASSICAL, true,
            1.5f to listOf(
                "Orchestra", "Bowed string instrument", "String section", "Violin, fiddle", "Cello", "Harpsichord",
                "French horn", "Flute", "Clarinet", "Harp"
            ),
            4f to listOf("Classical music")
        ),
        group(
            SoundType.JAZZ, true,
            1.5f to listOf("Saxophone", "Brass instrument", "Trumpet", "Trombone", "Double bass", "Vibraphone"),
            4f to listOf("Jazz", "Swing music", "Blues")
        ),
        group(
            SoundType.ACOUSTIC, true,
            1.5f to listOf("Acoustic guitar", "Piano", "Accordion", "Banjo", "Ukulele", "Mandolin", "Harmonica"),
            4f to listOf("Folk music", "Flamenco", "Bluegrass", "Country", "Traditional music")
        ),
        group(
            SoundType.ROCK, true,
            2f to listOf("Electric guitar"),
            4f to listOf("Rock music", "Grunge", "Progressive rock", "Rock and roll", "Psychedelic rock")
        ),
        group(SoundType.METAL, true, 5f to listOf("Heavy metal", "Punk rock"), 2f to listOf("Distortion")),
        group(SoundType.POP, true, 4f to listOf("Pop music", "Disco", "Dance music")),
        group(
            SoundType.HIPHOP, true,
            1f to listOf("Drum machine"),
            3f to listOf("Rapping", "Beatboxing", "Scratching (performance technique)"),
            4f to listOf("Hip hop music")
        ),
        group(SoundType.RNB, true, 4f to listOf("Rhythm and blues", "Soul music", "Funk")),
        group(SoundType.REGGAE, true, 4f to listOf("Reggae", "Ska", "Afrobeat")),
        group(SoundType.LATIN, true, 4f to listOf("Music of Latin America", "Salsa music")),
        group(
            SoundType.ELECTRONIC, true,
            1f to listOf("Synthesizer"),
            4f to listOf(
                "Electronic music", "House music", "Techno", "Dubstep", "Drum and bass", "Electronica",
                "Electronic dance music", "Trance music"
            )
        ),
        group(SoundType.AMBIENT, true, 4f to listOf("Ambient music", "New-age music", "Lullaby")),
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
            // Plusieurs indices nets se renforcent (techno + house + électronique) ; les traces
            // faibles ne s'additionnent pas, sinon le bruit finirait par compter.
            var best = 0f
            var doubt = 1f
            for ((i, gain) in g.items) {
                val e = minOf(1f, scores[i] * gain)
                best = maxOf(best, e)
                if (e >= CLEAR_HINT) doubt *= 1f - e
            }
            val evidence = maxOf(best, 1f - doubt)
            // Un genre musical ne compte que si le réseau entend bien de la musique.
            out[g.type.ordinal] = if (g.music) evidence * m else evidence
        }
        out[SoundType.MUSIC.ordinal] = GENERIC * m
        return if (out.max() < MIN_EVIDENCE) null else out
    }

    companion object {
        private const val GENERIC = 0.22f
        private const val MIN_EVIDENCE = 0.12f
        private const val CLEAR_HINT = 0.1f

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

/**
 * Moyenne d'un morceau. Les premières écoutes comptent autant les unes que les autres, puis la
 * moyenne devient glissante : un passage isolé ne change pas le réglage, une vraie transition si.
 */
class SongAverage {
    var weights: FloatArray? = null
        private set
    var tone: FloatArray? = null
        private set
    var count = 0
        private set

    /**
     * Ce que l'on sait du morceau. Un style discret mais présent à chaque écoute finit par
     * l'emporter sur « musique » en général : plus on écoute, plus on peut être précis.
     */
    val content: SoundContent?
        get() {
            val w = weights?.copyOf() ?: return null
            w[SoundType.MUSIC.ordinal] *= maxOf(0.65f, 1f - 0.1f * (count - 1))
            return ContentReader.content(w)
        }
    private var surprises = 0

    fun add(newWeights: FloatArray?, newTone: FloatArray?) {
        if (newWeights == null) return
        if (weights != null) {
            // Deux écoutes de suite d'une autre famille, sans titre pour le signaler : autre morceau.
            val same = content?.main == ContentReader.content(newWeights).main
            surprises = if (same) 0 else surprises + 1
            if (surprises >= 2 && count >= 3) reset()
        }
        count++
        val k = maxOf(1f / count, SLIDING)
        weights = mix(weights, newWeights, k)
        if (newTone != null) tone = mix(tone, newTone, k)
    }

    fun reset() {
        weights = null
        tone = null
        count = 0
        surprises = 0
    }

    private fun mix(old: FloatArray?, new: FloatArray, k: Float): FloatArray =
        if (old == null) new.copyOf() else FloatArray(new.size) { old[it] * (1f - k) + new[it] * k }

    private companion object {
        const val SLIDING = 0.2f
    }
}
