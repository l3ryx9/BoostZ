package app.boostz.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp

/** Colonne centrée de 640 dp maximum : tablettes, pliables et mode paysage. */
fun Modifier.contentWidth(): Modifier = wrapContentWidth().widthIn(max = 640.dp).fillMaxWidth()

/** Petits écrans (moins de 360 dp de large) ou affichage agrandi. */
@Composable
fun isNarrow(): Boolean = LocalConfiguration.current.screenWidthDp < 360

/**
 * Limite l'agrandissement du texte là où la place est fixe (molettes, onglets, en-tête).
 * Le reste de l'application suit entièrement la taille de texte choisie par l'utilisateur.
 */
@Composable
fun CapFontScale(max: Float = 1.15f, content: @Composable () -> Unit) {
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, minOf(d.fontScale, max)), content = content)
}
