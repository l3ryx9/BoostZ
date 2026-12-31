package app.boostz.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.boostz.BuildConfig
import app.boostz.money.Ads
import app.boostz.money.Premium
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView

/** Bannière discrète en bas d'écran. Rien n'est créé en Premium ni sans consentement. */
@Composable
fun AdBanner() {
    val ready by Ads.ready.collectAsStateWithLifecycle()
    val entitled by Premium.entitled.collectAsStateWithLifecycle()
    if (!ready || entitled) return
    // Largeur réellement disponible : encoche en paysage, écran partagé, pliable.
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        BannerView(maxWidth.value.toInt())
    }
}

@Composable
private fun BannerView(width: Int) {
    val context = LocalContext.current
    key(width) {
        val view = remember {
            AdView(context).apply {
                setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context, width))
                adUnitId = BuildConfig.ADMOB_BANNER
                loadAd(AdRequest.Builder().build())
            }
        }
        DisposableEffect(view) { onDispose { view.destroy() } }
        LifecycleResumeEffect(view) {
            view.resume()
            onPauseOrDispose { view.pause() }
        }
        AndroidView(factory = { view }, modifier = Modifier.fillMaxWidth())
    }
}
