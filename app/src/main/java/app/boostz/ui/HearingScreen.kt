package app.boostz.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.boostz.K
import app.boostz.audio.Devices
import app.boostz.audio.EqEngine
import app.boostz.hearing.Exposure
import app.boostz.hearing.HearingMonitor
import app.boostz.tr
import kotlin.math.roundToInt

private fun levelColor(level: Exposure.Level): Color = when (level) {
    Exposure.Level.NORMAL -> Lime
    Exposure.Level.HIGH -> Warn
    Exposure.Level.VERY_HIGH -> Danger
}

private fun levelKey(level: Exposure.Level): K = when (level) {
    Exposure.Level.NORMAL -> K.HEAR_NORMAL
    Exposure.Level.HIGH -> K.HEAR_HIGH
    Exposure.Level.VERY_HIGH -> K.HEAR_VERY_HIGH
}

/** Barre de niveau animée, avec repère du seuil d'alerte. */
@Composable
fun LevelBar(fraction: Float, color: Color, marker: Float? = null) {
    val shown by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(400), label = "level")
    Canvas(Modifier.fillMaxWidth().height(22.dp)) {
        val h = 14.dp.toPx()
        val y = (size.height - h) / 2f
        val r = CornerRadius(h / 2f)
        drawRoundRect(Color(0xFF1C221C), Offset(0f, y), Size(size.width, h), r)
        if (shown > 0.01f) {
            drawRoundRect(
                Brush.horizontalGradient(listOf(AquaDeep, color)),
                Offset(0f, y), Size((size.width * shown).coerceAtLeast(h), h), r
            )
        }
        if (marker != null) {
            drawRoundRect(
                Color.White.copy(alpha = 0.85f),
                Offset(size.width * marker - 1.dp.toPx(), 0f), Size(2.dp.toPx(), size.height), CornerRadius(1f)
            )
        }
    }
}

@Composable
fun HearingScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val status by HearingMonitor.status.collectAsStateWithLifecycle()
    val settings by EqEngine.settings.collectAsStateWithLifecycle()
    val device by Devices.current.collectAsStateWithLifecycle()
    // Le niveau du signal n'est lu que si l'autorisation d'analyse a déjà été accordée.
    AnalyzerSession()

    PageScaffold(tr(K.HEAR_TITLE), onBack) {
        GlassCard(highlighted = status.level != Exposure.Level.NORMAL) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.Hearing, contentDescription = null,
                    tint = levelColor(status.level), modifier = Modifier.size(28.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    tr(levelKey(status.level)), Modifier.weight(1f),
                    fontSize = 19.sp, fontWeight = FontWeight.Bold, color = levelColor(status.level)
                )
                Text("${status.index} / 100", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = TextHi)
            }
            Spacer(Modifier.height(10.dp))
            LevelBar(status.index / 100f, levelColor(status.level), settings.hearingThreshold / 100f)
            Spacer(Modifier.height(4.dp))
            Note(tr(K.HEAR_INDEX))
            Note(if (status.rmsDbfs != null) tr(K.HEAR_LIVE) else tr(K.HEAR_EST))
            val rms = status.rmsDbfs
            if (rms != null) {
                Spacer(Modifier.height(12.dp))
                val peak = status.peakDbfs?.let { " · " + tr(K.PEAK) + " ${it.roundToInt()}" }.orEmpty()
                Text(
                    tr(K.SIGNAL) + " : ${rms.roundToInt()} dBFS" + peak,
                    fontSize = 13.sp, color = TextHi
                )
                LevelBar((rms + 60f) / 60f, Aqua)
            }
            if (status.level != Exposure.Level.NORMAL) {
                Spacer(Modifier.height(12.dp))
                Note(tr(K.HEAR_LOWER), TextHi)
                Spacer(Modifier.height(10.dp))
                BoostButton(tr(K.HEAR_LOWER_BTN)) { HearingMonitor.lowerVolume(context) }
            }
        }

        if (status.breakDue) {
            GlassCard(highlighted = true) {
                CardTitle(tr(K.HEAR_BREAK_TITLE))
                Spacer(Modifier.height(4.dp))
                Note(tr(K.HEAR_BREAK_TEXT), TextHi)
            }
        }

        GlassCard {
            InfoRow(tr(K.HEAR_LISTENED), "${status.listenedMinutes} min")
            Spacer(Modifier.height(8.dp))
            InfoRow(tr(K.HEAR_VOLUME), "${status.volumePercent} %")
        }

        GlassCard {
            ToggleRow(
                tr(K.HEAR_ALERTS), settings.hearingAlerts,
                if (device.isHeadphones) tr(K.HEAR_BG) else tr(K.HEAR_SPK)
            ) { EqEngine.setHearingAlerts(it) }
            Spacer(Modifier.height(14.dp))
            SliderRow(
                tr(K.HEAR_THRESHOLD), "${settings.hearingThreshold} / 100",
                (settings.hearingThreshold - 40) / 50f
            ) { EqEngine.setHearingThreshold((40 + it * 50f).roundToInt()) }
            Spacer(Modifier.height(8.dp))
            Text(tr(K.HEAR_BREAK_EVERY), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = TextHi)
            Spacer(Modifier.height(8.dp))
            ChoiceGrid(
                listOf(0 to tr(K.DY_OFF), 30 to "30 min", 60 to "60 min", 90 to "90 min"),
                settings.breakMinutes, columns = 2
            ) { EqEngine.setBreakMinutes(it) }
        }

        GlassCard { Note(tr(K.HEAR_DISCLAIMER)) }
    }
}

@Composable
fun InfoRow(label: String, value: String, valueColor: Color = Lime) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), fontSize = 14.sp, color = TextHi)
        Spacer(Modifier.width(10.dp))
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = valueColor)
    }
}

/** Avertissement compact de l'écran principal, visible seulement si le niveau est élevé. */
@Composable
fun HearingBanner(onOpen: () -> Unit) {
    val context = LocalContext.current
    val status by HearingMonitor.status.collectAsStateWithLifecycle()
    val device by Devices.current.collectAsStateWithLifecycle()
    val settings by EqEngine.settings.collectAsStateWithLifecycle()
    if (!settings.hearingAlerts || !device.isHeadphones || status.level == Exposure.Level.NORMAL) return
    GlassCard(highlighted = true, pad = 14, onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Filled.Hearing, contentDescription = null,
                tint = levelColor(status.level), modifier = Modifier.size(24.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                tr(levelKey(status.level)), fontSize = 15.sp, fontWeight = FontWeight.Bold,
                color = levelColor(status.level)
            )
        }
        Spacer(Modifier.height(4.dp))
        Note(tr(K.HEAR_LOWER), TextHi)
        Spacer(Modifier.height(10.dp))
        BoostButton(tr(K.HEAR_LOWER_BTN), primary = false) { HearingMonitor.lowerVolume(context) }
    }
}
