package app.boostz.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.boostz.K
import app.boostz.audio.Analyzer
import app.boostz.audio.Spectrum
import app.boostz.tr
import kotlin.math.roundToInt

/**
 * Fait tourner l'analyseur tant que l'écran est visible, si l'autorisation existe.
 * Changer [key] (autorisation accordée) relance la tentative.
 */
@Composable
fun AnalyzerSession(key: Any? = Unit) {
    val context = LocalContext.current
    LifecycleStartEffect(key) {
        val acquired = Analyzer.acquire(context)
        onStopOrDispose { if (acquired) Analyzer.release() }
    }
}

/** Demande l'autorisation avec son explication ; affiche [content] une fois accordée. */
@Composable
fun AnalysisPermission(content: @Composable () -> Unit) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(Analyzer.hasPermission(context)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    AnalyzerSession(granted)
    if (granted) {
        content()
    } else {
        GlassCard {
            Note(tr(K.SPEC_WHY), TextHi)
            Spacer(Modifier.height(12.dp))
            BoostButton(tr(K.SPEC_ALLOW)) { launcher.launch(Manifest.permission.RECORD_AUDIO) }
        }
    }
}

@Composable
fun SpectrumView() {
    val available by Analyzer.available.collectAsStateWithLifecycle()
    // Montée immédiate, retombée douce : fluide sans boucle d'animation permanente.
    var bars by remember { mutableStateOf(FloatArray(Spectrum.BANDS)) }
    LaunchedEffect(Unit) {
        Analyzer.frame.collect { frame ->
            val target = frame?.bands
            val prev = bars
            bars = FloatArray(Spectrum.BANDS) { i ->
                val t = target?.getOrNull(i) ?: 0f
                if (t >= prev[i]) t else maxOf(t, prev[i] * 0.82f)
            }
        }
    }

    GlassCard {
        Canvas(Modifier.fillMaxWidth().height(220.dp)) {
            val values = bars
            val step = size.width / values.size
            val w = step * 0.66f
            val r = CornerRadius(w / 2f)
            val brush = Brush.verticalGradient(listOf(LimeBright, Lime, Aqua, AquaDeep))
            for (i in values.indices) {
                val x = i * step + (step - w) / 2f
                drawRoundRect(Color(0xFF141A15), Offset(x, 0f), Size(w, size.height), r)
                val h = (values[i] * size.height).coerceAtLeast(w)
                drawRoundRect(brush, Offset(x, size.height - h), Size(w, h), r)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth()) {
            Note("30 Hz")
            Spacer(Modifier.weight(1f))
            Note("700 Hz")
            Spacer(Modifier.weight(1f))
            Note("18 kHz")
        }
    }
    val (low, mid, high) = Spectrum.regions(bars)
    GlassCard {
        InfoRow(tr(K.SPEC_LOW), "${(low * 100).roundToInt()} %")
        Spacer(Modifier.height(8.dp))
        InfoRow(tr(K.SPEC_MID), "${(mid * 100).roundToInt()} %", Aqua)
        Spacer(Modifier.height(8.dp))
        InfoRow(tr(K.SPEC_HIGH), "${(high * 100).roundToInt()} %", LimeBright)
    }
    if (!available) GlassCard { Note(tr(K.SPEC_NONE), Warn) }
}
