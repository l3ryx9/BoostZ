package app.boostz.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.boostz.BuildConfig
import app.boostz.K
import app.boostz.money.Ads
import app.boostz.money.BillingMessage
import app.boostz.money.Premium
import app.boostz.tr

@Composable
fun PremiumScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val owned by Premium.owned.collectAsStateWithLifecycle()
    val price by Premium.price.collectAsStateWithLifecycle()
    val privacy by Ads.privacyOptionsRequired.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { Premium.refresh() }
    DisposableEffect(Unit) { onDispose { Premium.clearMessage() } }

    PageScaffold(tr(K.PREMIUM), onBack) {
        GlassCard(highlighted = true) {
            Text(tr(K.PR_SUB), fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Lime)
            Spacer(Modifier.height(12.dp))
            listOf(
                tr(K.AI_TITLE), tr(K.PR_NO_ADS), tr(K.PR_STUDIO), tr(K.M_SURROUND), tr(K.M_BASS),
                tr(K.M_SMART), tr(K.PR_PROFILES)
            ).forEach { line ->
                Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Check, contentDescription = null, tint = Aqua, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(line, fontSize = 15.sp, color = TextHi)
                }
            }
            Spacer(Modifier.height(12.dp))
            if (owned) {
                Text(tr(K.PR_OWNED), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Lime)
            } else {
                // Le prix vient toujours de Google Play (3,99 € en France, adapté par pays).
                BoostButton(tr(K.PR_BUY) + (price?.let { " · $it" } ?: "")) {
                    context.findActivity()?.let { Premium.buy(it) }
                }
                Spacer(Modifier.height(8.dp))
                BoostButton(tr(K.PR_RESTORE), primary = false) { Premium.refresh(userRequested = true) }
            }
            BillingNotice()
        }
        if (!owned) RewardCard()
        if (BuildConfig.PREMIUM_PREVIEW) GlassCard { Note(tr(K.PR_PREVIEW), Warn) }
        if (privacy) {
            BoostButton(tr(K.PRIVACY), primary = false) {
                context.findActivity()?.let { Ads.showPrivacyOptions(it) }
            }
        }
    }
}

@Composable
private fun BillingNotice() {
    val message by Premium.message.collectAsStateWithLifecycle()
    val text = when (message) {
        BillingMessage.NONE -> return
        BillingMessage.UNAVAILABLE -> tr(K.PR_UNAVAILABLE)
        BillingMessage.ERROR -> tr(K.PR_ERROR)
        BillingMessage.PENDING -> tr(K.PR_PENDING)
        BillingMessage.RESTORED -> tr(K.PR_RESTORED)
        BillingMessage.NOTHING_TO_RESTORE -> tr(K.PR_NOTHING)
    }
    Spacer(Modifier.height(10.dp))
    Note(text, if (message == BillingMessage.RESTORED) Lime else Warn)
}

/** Vidéo récompensée facultative : affichée seulement si une vidéo est prête. */
@Composable
private fun RewardCard() {
    val context = LocalContext.current
    val entitled by Premium.entitled.collectAsStateWithLifecycle()
    val ready by Ads.rewardedReady.collectAsStateWithLifecycle()
    when {
        BuildConfig.PREMIUM_PREVIEW -> return
        entitled -> GlassCard { Note(tr(K.PR_TEMP), Lime) }
        ready -> BoostButton(tr(K.PR_REWARD), primary = false) {
            context.findActivity()?.let { Ads.showRewarded(it) }
        }
    }
}

/** Affiche [content] si l'utilisateur a accès au Premium, sinon l'écran de déverrouillage. */
@Composable
fun PremiumGate(description: String, onPremium: () -> Unit, content: @Composable () -> Unit) {
    val entitled by Premium.entitled.collectAsStateWithLifecycle()
    if (entitled) {
        content()
        return
    }
    GlassCard(highlighted = true) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Lock, contentDescription = null, tint = Lime, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(10.dp))
            CardTitle(tr(K.UNLOCK))
        }
        Spacer(Modifier.height(8.dp))
        Note(description)
        Spacer(Modifier.height(14.dp))
        BoostButton(tr(K.PR_BUY), onClick = onPremium)
    }
    RewardCard()
}
