package app.boostz.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.boostz.K
import app.boostz.audio.Dsp
import app.boostz.audio.EqEngine
import app.boostz.audio.EqState
import app.boostz.tr
import kotlin.math.roundToInt

private const val GAP = 12f

/**
 * Accueil : deux gros boutons, rien d'autre, jamais de défilement. Leur taille est calculée pour
 * remplir la place disponible : l'un sous l'autre en portrait, côte à côte en paysage.
 */
@Composable
fun MainScreen() {
    val s by EqEngine.state.collectAsStateWithLifecycle()
    BoxWithConstraints(
        Modifier.fillMaxSize().padding(horizontal = 12.dp).padding(bottom = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        val w = maxWidth.value
        val h = maxHeight.value
        // On garde la disposition qui donne les plus gros boutons.
        val inRow = minOf((w - GAP) / 2f, h)
        val inColumn = minOf(w, (h - GAP) / 2f)
        if (inRow > inColumn) {
            val side = inRow.dp
            Row(horizontalArrangement = Arrangement.spacedBy(GAP.dp)) {
                VolumeKnob(s, Modifier.size(side))
                BassKnob(s, Modifier.size(side))
            }
        } else {
            val side = inColumn.dp
            Column(verticalArrangement = Arrangement.spacedBy(GAP.dp)) {
                VolumeKnob(s, Modifier.size(side))
                BassKnob(s, Modifier.size(side))
            }
        }
    }
}

@Composable
private fun VolumeKnob(s: EqState, modifier: Modifier) {
    val ensureOn = rememberEnsureOn()
    BigKnob(
        value = s.loudness / 100f,
        icon = Icons.AutoMirrored.Filled.VolumeUp,
        title = tr(K.VOLUME_BOOSTER),
        valueText = signedDb(Dsp.loudnessDb(s.loudness)),
        active = s.enabled,
        modifier = modifier
    ) {
        ensureOn()
        EqEngine.setLoudness((it * 100f).roundToInt())
    }
}

@Composable
private fun BassKnob(s: EqState, modifier: Modifier) {
    val ensureOn = rememberEnsureOn()
    BigKnob(
        value = s.bass / 1000f,
        icon = Icons.Filled.GraphicEq,
        title = tr(K.BASS_BOOSTER),
        valueText = signedDb(Dsp.bassDb(s.bass)),
        active = s.enabled,
        modifier = modifier
    ) {
        ensureOn()
        EqEngine.setBass((it * 1000f).roundToInt())
    }
}
