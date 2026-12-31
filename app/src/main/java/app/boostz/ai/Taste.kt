package app.boostz.ai

import androidx.compose.runtime.Immutable

/** Goûts de l'utilisateur pour un style, de -4 à +4. Retenus sur le téléphone uniquement. */
@Immutable
data class Taste(val bass: Int = 0, val voice: Int = 0, val treble: Int = 0) {
    val neutral: Boolean get() = bass == 0 && voice == 0 && treble == 0

    companion object {
        const val MAX = 4

        fun encode(map: Map<SoundType, Taste>): String =
            map.filterValues { !it.neutral }.entries.joinToString(";") { (t, v) ->
                "${t.name}:${v.bass},${v.voice},${v.treble}"
            }

        fun decode(text: String): Map<SoundType, Taste> = text.split(";").mapNotNull { part ->
            val name = part.substringBefore(":")
            val type = SoundType.entries.firstOrNull { it.name == name } ?: return@mapNotNull null
            val v = part.substringAfter(":", "").split(",").map { it.toIntOrNull()?.coerceIn(-MAX, MAX) ?: 0 }
            if (v.size == 3) type to Taste(v[0], v[1], v[2]) else null
        }.toMap()
    }
}
