package app.boostz.audio

/**
 * Smart Sound : profils PRÉDÉFINIS (aucune intelligence artificielle).
 * Un profil ne touche jamais au volume (loudness) ni à l'équilibre : ils restent à l'utilisateur.
 */
data class SmartProfile(
    val id: String,
    val bands: List<Float>,
    val bass: Int,
    val bassMode: BassMode,
    val virtualizer: Int,
    val dynamics: DynamicsMode,
    val clarity: Boolean,
    val spatialMode: SpatialMode = SpatialMode.MUSIC
) {
    fun applyTo(s: EqState): EqState = s.copy(
        bands = bands,
        presetName = null,
        eqOn = true,
        bass = bass,
        bassMode = bassMode,
        virtualizer = virtualizer,
        spatialMode = spatialMode,
        rotation = false,
        dynamics = dynamics,
        clarity = clarity,
        smartId = id
    )
}

private fun c(vararg v: Int): List<Float> = v.map { it.toFloat() }

val SMART_PROFILES = listOf(
    SmartProfile("bass", c(5, 4, 2, 0, -1, 0, 0, 0, 1, 1), 225, BassMode.DEEP, 0, DynamicsMode.LIGHT, false),
    SmartProfile("vocal", c(-3, -2, -1, 1, 3, 4, 3, 1, 0, -1), 0, BassMode.ORIGINAL, 0, DynamicsMode.LIGHT, true),
    SmartProfile("balanced", c(1, 1, 0, 0, 0, 0, 0, 1, 1, 1), 75, BassMode.ORIGINAL, 0, DynamicsMode.OFF, false),
    SmartProfile("rock", c(4, 3, 2, 1, -1, -1, 2, 3, 3, 3), 125, BassMode.PUNCH, 200, DynamicsMode.LIGHT, false),
    SmartProfile("pop", c(-1, 1, 3, 3, 2, 0, -1, 0, 1, 2), 100, BassMode.PUNCH, 150, DynamicsMode.LIGHT, false),
    SmartProfile("edm", c(5, 4, 2, 0, -2, 1, 1, 2, 4, 4), 250, BassMode.SUB, 300, DynamicsMode.MEDIUM, false),
    SmartProfile("cinema", c(3, 3, 1, 0, 0, 2, 2, 1, 1, 1), 150, BassMode.DEEP, 650, DynamicsMode.MEDIUM, true, SpatialMode.CINEMA),
    SmartProfile("gaming", c(2, 2, 0, -1, 0, 1, 3, 4, 3, 1), 100, BassMode.PUNCH, 500, DynamicsMode.LIGHT, true, SpatialMode.GAME)
)
