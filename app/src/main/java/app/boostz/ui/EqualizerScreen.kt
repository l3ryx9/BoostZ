package app.boostz.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Flare
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.LocalBar
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.SurroundSound
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.boostz.K
import app.boostz.tr
import app.boostz.trPreset
import app.boostz.audio.BAND_COUNT
import app.boostz.audio.BAND_LABELS
import app.boostz.audio.EqEngine
import app.boostz.audio.EqState
import app.boostz.audio.MAX_TONE_DB
import app.boostz.audio.PRESETS
import kotlin.math.abs
import kotlin.math.roundToInt

private fun presetIcon(name: String): ImageVector = when (name) {
    "Plat" -> Icons.Filled.Equalizer
    "Pop" -> Icons.Filled.Headphones
    "Rock" -> Icons.Filled.Album
    "Hip-Hop" -> Icons.Filled.Speaker
    "Électronique" -> Icons.Filled.ShowChart
    "Jazz" -> Icons.Filled.LocalBar
    "Classique" -> Icons.Filled.LibraryMusic
    "Vocal" -> Icons.Filled.Mic
    else -> Icons.Filled.Tune
}

private const val CUSTOM_ID = "__custom__"

@Composable
fun EqualizerScreen() {
    val s by EqEngine.state.collectAsStateWithLifecycle()
    val settings by EqEngine.settings.collectAsStateWithLifecycle()
    val status by EqEngine.status.collectAsStateWithLifecycle()
    var confirmHigh by remember { mutableStateOf(false) }
    val ensureOn = rememberEnsureOn()

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .contentWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // ------------------------------------------------ Égaliseur
        GlassCard(corner = 30, pad = 14) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr(K.TAB_EQ), fontSize = 21.sp, fontWeight = FontWeight.Bold, color = TextHi)
                Spacer(Modifier.width(8.dp))
                LimeSwitch(s.eqOn) {
                    ensureOn()
                    EqEngine.setEqOn(it)
                }
            }
            Spacer(Modifier.height(14.dp))
            EqSliders(s) { i, v ->
                ensureOn()
                EqEngine.setBand(i, v)
            }
        }

        // ------------------------------------------------ Préréglages
        GlassCard(corner = 30, pad = 12) {
            SectionTitle(Icons.Filled.GraphicEq, tr(K.PRESETS))
            Spacer(Modifier.height(10.dp))
            val items: List<Pair<String, ImageVector>> =
                listOf(CUSTOM_ID to Icons.Filled.Tune) + PRESETS.map { it.name to presetIcon(it.name) }
            items.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { (name, icon) ->
                        val selected = if (name == CUSTOM_ID) s.presetName == null else s.presetName == name
                        ChipButton(icon, if (name == CUSTOM_ID) tr(K.CUSTOM) else trPreset(name), selected, Modifier.weight(1f)) {
                            ensureOn()
                            if (name == CUSTOM_ID) EqEngine.applyCustom()
                            else PRESETS.firstOrNull { it.name == name }?.let { EqEngine.applyPreset(it) }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }

        // ------------------------------------------------ Effets audio
        GlassCard(corner = 30, pad = 12) {
            SectionTitle(Icons.Filled.AutoAwesome, tr(K.AUDIO_EFFECTS))
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EffectTile(Icons.Filled.SurroundSound, tr(K.WIDE), s.wide, Modifier.weight(1f)) {
                    ensureOn(); EqEngine.setWide(it)
                }
                EffectTile(Icons.Filled.Flare, tr(K.CLARITY), s.clarity, Modifier.weight(1f)) {
                    ensureOn(); EqEngine.setClarity(it)
                }
            }
        }

        // ------------------------------------------------ Tonalité et équilibre
        GlassCard(corner = 30, pad = 14) {
            CardTitle(tr(K.TONE))
            Spacer(Modifier.height(12.dp))
            SliderRow(tr(K.TONE_BASS), signedDb(s.bassTone), toUnit(s.bassTone)) {
                ensureOn(); EqEngine.setBassTone(fromUnit(it))
            }
            SliderRow(tr(K.TONE_TREBLE), signedDb(s.trebleTone), toUnit(s.trebleTone)) {
                ensureOn(); EqEngine.setTrebleTone(fromUnit(it))
            }
            val pan = (s.balance * 100f).roundToInt()
            SliderRow(
                tr(K.BALANCE),
                if (pan == 0) "0" else if (pan < 0) "◀ ${-pan} %" else "${pan} % ▶",
                (s.balance + 1f) / 2f
            ) {
                ensureOn()
                val v = it * 2f - 1f
                EqEngine.setBalance(if (abs(v) < 0.05f) 0f else v)
            }
        }

        // ------------------------------------------------ Réverbération
        GlassCard(corner = 30, pad = 14) {
            CardTitle(tr(K.REVERB))
            Spacer(Modifier.height(10.dp))
            if (s.enabled && status.attached && !status.reverb && !status.globalMode) {
                Note(tr(K.ST_UNAVAILABLE), Warn)
            } else {
                if (status.globalMode) {
                    Note(tr(K.REV_GLOBAL))
                    Spacer(Modifier.height(10.dp))
                }
                ChoiceGrid(REVERB_KEYS.mapIndexed { i, k -> i to tr(k) }, s.reverb, columns = 2) {
                    ensureOn(); EqEngine.setReverb(it)
                }
            }
        }

        // ------------------------------------------------ Volume et saturation
        GlassCard(corner = 30, pad = 14) {
            CardTitle(tr(K.SECURITY))
            Spacer(Modifier.height(12.dp))
            if (s.enabled && status.attached && !status.dynamicsProcessing) {
                // Android 6 à 8 : pas de limiteur, d'équilibre ni de stéréo large.
                Note(tr(K.LEGACY), Warn)
                Spacer(Modifier.height(12.dp))
            }
            ToggleRow(tr(K.LIMITER), s.limiter) { EqEngine.setLimiter(it) }
            Spacer(Modifier.height(12.dp))
            if (s.limiter) {
                ToggleRow(tr(K.CLEAN), s.cleanBoost, tr(K.CLEAN_D)) { EqEngine.setCleanBoost(it) }
                Spacer(Modifier.height(12.dp))
            }
            ToggleRow(tr(K.HIGH), settings.highBoost, tr(K.HIGH_D)) {
                if (it) confirmHigh = true else EqEngine.setHighBoost(false)
            }
        }

        Spacer(Modifier.height(4.dp))
    }

    if (confirmHigh) {
        AlertDialog(
            onDismissRequest = { confirmHigh = false },
            title = { Text(tr(K.HIGH)) },
            text = { Text(tr(K.HIGH_D)) },
            confirmButton = {
                TextButton(onClick = { confirmHigh = false; EqEngine.setHighBoost(true) }) { Text(tr(K.OK)) }
            },
            dismissButton = { TextButton(onClick = { confirmHigh = false }) { Text(tr(K.CANCEL)) } }
        )
    }
}

private val REVERB_KEYS = listOf(
    K.REV_NONE, K.REV_SMALL, K.REV_MEDIUM, K.REV_LARGE, K.REV_MHALL, K.REV_LHALL, K.REV_PLATE
)

private fun toUnit(db: Float): Float = (db + MAX_TONE_DB) / (2f * MAX_TONE_DB)

private fun fromUnit(v: Float): Float = ((v * 2f - 1f) * MAX_TONE_DB * 2f).roundToInt() / 2f

/** Les 10 curseurs de l'égaliseur (écran principal de l'égaliseur et Custom EQ Studio). */
@Composable
fun EqSliders(s: EqState, onBand: (Int, Float) -> Unit) = CapFontScale {
    Row(Modifier.fillMaxWidth()) {
        Column(
            Modifier.width(44.dp).height(212.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text("+12 dB", fontSize = 10.sp, color = TextLo)
            Text("0 dB", fontSize = 10.sp, color = TextLo)
            Text("-12 dB", fontSize = 10.sp, color = TextLo)
        }
        for (i in 0 until BAND_COUNT) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                EqBandSlider(
                    value = s.bands[i],
                    dim = !s.eqOn,
                    label = BAND_LABELS[i] + " Hz",
                    modifier = Modifier.width(26.dp).height(212.dp)
                ) { onBand(i, it) }
                Spacer(Modifier.height(6.dp))
                Text(BAND_LABELS[i], fontSize = 10.sp, fontWeight = FontWeight.Medium, color = TextHi)
            }
        }
    }
}

@Composable
private fun EffectTile(
    icon: ImageVector,
    label: String,
    checked: Boolean,
    modifier: Modifier = Modifier,
    onChange: (Boolean) -> Unit
) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier
            .clip(shape)
            .background(
                if (checked) Brush.linearGradient(listOf(Lime.copy(alpha = 0.20f), Aqua.copy(alpha = 0.10f), Card))
                else Brush.linearGradient(listOf(CardHi, Card)),
                shape
            )
            .border(
                1.dp,
                if (checked) Brush.linearGradient(listOf(Lime.copy(alpha = 0.7f), Aqua.copy(alpha = 0.35f)))
                else SolidColor(Color.White.copy(alpha = 0.08f)),
                shape
            )
            .padding(vertical = 12.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = if (checked) Lime else TextHi, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, fontSize = 12.sp, color = TextHi, maxLines = 1)
        }
        Spacer(Modifier.height(8.dp))
        Box { LimeSwitch(checked, onChange = onChange) }
    }
}
