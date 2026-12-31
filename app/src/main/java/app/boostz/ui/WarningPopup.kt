package app.boostz.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.boostz.K
import app.boostz.hearing.HearingMonitor
import app.boostz.hearing.Warning
import app.boostz.hearing.WarningKind
import app.boostz.tr
import kotlinx.coroutines.delay

/**
 * Avertissement qui descend du haut de l'écran, comme une notification, quand le niveau devient
 * trop fort. Il ne bloque pas l'écran : on peut continuer à tourner une molette sans le fermer.
 */
@Composable
fun WarningPopup(modifier: Modifier = Modifier) {
    val warning by HearingMonitor.warning.collectAsStateWithLifecycle()
    // Garde le dernier contenu affiché pendant l'animation de sortie.
    var shown by remember { mutableStateOf<Warning?>(null) }
    LaunchedEffect(warning) {
        if (warning != null) {
            shown = warning
            delay(VISIBLE_MS)
            HearingMonitor.dismissWarning()
        }
    }
    AnimatedVisibility(
        visible = warning != null,
        modifier = modifier,
        enter = slideInVertically { -it } + fadeIn(),
        exit = slideOutVertically { -it } + fadeOut()
    ) {
        (warning ?: shown)?.let { WarningCard(it) }
    }
}

@Composable
private fun WarningCard(w: Warning) {
    val context = LocalContext.current
    val color = if (w.severe) Danger else Warn
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier
            .contentWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xFF1A1410), shape)
            .border(1.5.dp, color, shape)
            .semantics { liveRegion = LiveRegionMode.Assertive }
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (w.kind == WarningKind.BOOST) Icons.Filled.Warning else Icons.Filled.Hearing,
                contentDescription = null, tint = color, modifier = Modifier.size(26.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(tr(HearingMonitor.titleKey(w)), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = color)
        }
        Spacer(Modifier.height(6.dp))
        Note(tr(HearingMonitor.textKey(w)), TextHi)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (w.kind != WarningKind.BREAK) {
                BoostButton(tr(K.W_LOWER), Modifier.weight(1f)) { HearingMonitor.lower(context) }
            }
            BoostButton(tr(K.OK), Modifier.weight(1f), primary = w.kind == WarningKind.BREAK) {
                HearingMonitor.dismissWarning()
            }
        }
    }
}

private const val VISIBLE_MS = 12_000L
