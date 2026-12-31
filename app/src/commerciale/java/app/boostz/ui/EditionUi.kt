package app.boostz.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.boostz.K
import app.boostz.M
import app.boostz.money.Ads
import app.boostz.money.Premium
import app.boostz.tr

/** Consentement puis publicités : après l'intro, et jamais en Premium. */
@Composable
fun EditionEffects(intro: Boolean) {
    val context = LocalContext.current
    val entitled by Premium.entitled.collectAsStateWithLifecycle()
    LaunchedEffect(intro, entitled) {
        if (!intro && !entitled) context.findActivity()?.let { Ads.start(it) }
    }
}

@Composable
fun EditionHeaderIcon(open: () -> Unit) {
    val owned by Premium.owned.collectAsStateWithLifecycle()
    IconButton(onClick = open) {
        Icon(
            Icons.Filled.WorkspacePremium, contentDescription = tr(M.PREMIUM),
            tint = if (owned) Lime else TextHi
        )
    }
}

@Composable
fun EditionStudioCard(open: () -> Unit) {
    val owned by Premium.owned.collectAsStateWithLifecycle()
    if (owned) return
    GlassCard(highlighted = true, pad = 14, onClick = open) {
        ModuleRow(Icons.Filled.WorkspacePremium, tr(M.PREMIUM), tr(M.PR_SUB), locked = false)
    }
}

@Composable
fun EditionPage(onBack: () -> Unit) = PremiumScreen(onBack)

@Composable
fun EditionBanner() = AdBanner()

@Composable
fun EditionGate(description: String, open: () -> Unit, content: @Composable () -> Unit) =
    PremiumGate(description, open, content)

/** Gratuit : un seul profil. */
@Composable
fun EditionProfileNote() {
    val entitled by Premium.entitled.collectAsStateWithLifecycle()
    if (entitled) return
    Spacer(Modifier.height(8.dp))
    Note(tr(M.FREE_ONE))
}

@Composable
fun EditionStatusRow() {
    val price by Premium.price.collectAsStateWithLifecycle()
    Spacer(Modifier.height(8.dp))
    InfoRow("Google Play", if (price != null) "OK" else tr(K.ST_INACTIVE), if (price != null) Lime else TextLo)
}

@Composable
fun editionLockLabel(): String? = tr(M.UNLOCK)
