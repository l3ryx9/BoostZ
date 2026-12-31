package app.boostz.ui

import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.boostz.BuildConfig
import app.boostz.K
import app.boostz.audio.EqEngine
import app.boostz.compat.Compat
import app.boostz.money.Premium
import app.boostz.tr

/** Ce que ce téléphone prend réellement en charge, réglage de batterie et diagnostic. */
@Composable
fun CompatScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val status by EqEngine.status.collectAsStateWithLifecycle()
    val state by EqEngine.state.collectAsStateWithLifecycle()
    val price by Premium.price.collectAsStateWithLifecycle()
    var restricted by remember { mutableStateOf(Compat.batteryRestricted(context)) }
    LifecycleResumeEffect(Unit) {
        restricted = Compat.batteryRestricted(context)
        onPauseOrDispose { }
    }
    // Lisible avec « adb logcat -s BoostZ-Compat » ; utilisé par les tests automatiques.
    LaunchedEffect(status, state.enabled) { Log.i("BoostZ-Compat", Compat.report(context)) }

    PageScaffold(tr(K.COMPAT), onBack) {
        GlassCard {
            InfoRow(tr(K.CO_DEVICE), "${Build.MANUFACTURER} ${Build.MODEL}")
            Spacer(Modifier.height(8.dp))
            InfoRow("Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            if (!BuildConfig.FREE_ACCESS) {
                Spacer(Modifier.height(8.dp))
                InfoRow("Google Play", if (price != null) "OK" else tr(K.ST_INACTIVE), if (price != null) Lime else TextLo)
            }
        }
        EngineCard()
        GlassCard(highlighted = restricted) {
            CardTitle(tr(K.CO_BATTERY))
            Spacer(Modifier.height(6.dp))
            Note(if (restricted) tr(K.CO_BATTERY_D) else tr(K.CO_BATTERY_OK), if (restricted) TextHi else TextLo)
            if (restricted) {
                Spacer(Modifier.height(12.dp))
                BoostButton(tr(K.CO_BATTERY_BTN)) { Compat.openBatterySettings(context) }
            }
            Spacer(Modifier.height(10.dp))
            Note(tr(K.CO_VENDORS))
        }
        BoostButton(tr(K.CO_SHARE), primary = false) {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, Compat.report(context))
            runCatching { context.startActivity(Intent.createChooser(send, null)) }
        }
        Note(tr(K.CO_SHARE_D))
    }
}
