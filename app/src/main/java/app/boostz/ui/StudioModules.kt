package app.boostz.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.SurroundSound
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.boostz.K
import app.boostz.audio.BassMode
import app.boostz.audio.DeviceKind
import app.boostz.audio.Devices
import app.boostz.audio.Dsp
import app.boostz.audio.DynamicsMode
import app.boostz.audio.EqEngine
import app.boostz.audio.MAX_BASS_HZ
import app.boostz.audio.MIN_BASS_HZ
import app.boostz.audio.OutputDevice
import app.boostz.audio.Profile
import app.boostz.audio.SMART_PROFILES
import app.boostz.audio.Spatial
import app.boostz.audio.SpatialMode
import app.boostz.edition.Edition
import app.boostz.tr
import kotlin.math.roundToInt

@Composable
fun ModulePage(page: Page, onBack: () -> Unit, onUnlock: () -> Unit) {
    when (page) {
        Page.HEARING -> HearingScreen(onBack)
        Page.EDITION -> EditionPage(onBack)
        Page.COMPAT -> CompatScreen(onBack)
        Page.SPECTRUM -> PageScaffold(tr(K.M_SPEC), onBack) { AnalysisPermission { SpectrumView() } }
        Page.EQ_STUDIO -> PageScaffold(tr(K.M_EQ), onBack) { EqStudioModule(onUnlock) }
        Page.SMART -> Gated(K.M_SMART, K.M_SMART_D, onBack, onUnlock) { SmartModule() }
        Page.SURROUND -> Gated(K.M_SURROUND, K.M_SURROUND_D, onBack, onUnlock) { SurroundModule() }
        Page.BASS -> Gated(K.M_BASS, K.M_BASS_D, onBack, onUnlock) { BassModule() }
        Page.DYNAMICS -> Gated(K.M_DYN, K.M_DYN_D, onBack, onUnlock) { DynamicsModule() }
        Page.HEADPHONES -> Gated(K.M_HEAD, K.M_HEAD_D, onBack, onUnlock) { HeadphonesModule() }
        Page.AI -> Gated(K.AI_TITLE, K.AI_D, onBack, onUnlock) { AiModule() }
    }
}

@Composable
private fun Gated(title: K, detail: K, onBack: () -> Unit, onUnlock: () -> Unit, content: @Composable () -> Unit) {
    PageScaffold(tr(title), onBack) { EditionGate(tr(detail), onUnlock, content) }
}

// ------------------------------------------------------------ Smart Sound

private fun smartIcon(id: String): ImageVector = when (id) {
    "bass" -> Icons.Filled.Speaker
    "vocal" -> Icons.Filled.Mic
    "rock" -> Icons.Filled.Album
    "pop" -> Icons.Filled.Headphones
    "edm" -> Icons.Filled.ShowChart
    "cinema" -> Icons.Filled.Movie
    "gaming" -> Icons.Filled.SportsEsports
    else -> Icons.Filled.Equalizer
}

private fun smartKey(id: String): K = when (id) {
    "bass" -> K.SM_BASS
    "vocal" -> K.P_VOCAL
    "rock" -> K.P_ROCK
    "pop" -> K.P_POP
    "edm" -> K.SM_EDM
    "cinema" -> K.SM_CINEMA
    "gaming" -> K.SM_GAMING
    else -> K.SM_BALANCED
}

@Composable
private fun SmartModule() {
    val s by EqEngine.state.collectAsStateWithLifecycle()
    val ensureOn = rememberEnsureOn()
    GlassCard {
        SMART_PROFILES.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { p ->
                    ChipButton(smartIcon(p.id), tr(smartKey(p.id)), s.smartId == p.id, Modifier.weight(1f)) {
                        ensureOn()
                        EqEngine.applySmart(p)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
    GlassCard { Note(tr(K.SMART_NOTE)) }
}

// ------------------------------------------------------------ 3D Virtual Surround

@Composable
private fun SurroundModule() {
    val s by EqEngine.state.collectAsStateWithLifecycle()
    val st by EqEngine.status.collectAsStateWithLifecycle()
    val device by Devices.current.collectAsStateWithLifecycle()
    val ensureOn = rememberEnsureOn()
    val on = s.virtualizer > 0
    val known = s.enabled && st.attached
    val noVirtualizer = !EqEngine.virtualizerDeclared || (known && !st.virtualizer)

    // Ni Virtualizer ni traitement par oreille : rien ne peut fonctionner, on le dit.
    if (noVirtualizer && known && !st.dynamicsProcessing) {
        GlassCard {
            CardTitle(tr(K.ST_UNAVAILABLE))
            Spacer(Modifier.height(6.dp))
            Note(tr(K.SURROUND_NOTE))
        }
        return
    }
    GlassCard {
        ToggleRow(tr(K.M_SURROUND), on) {
            ensureOn()
            EqEngine.setVirtualizer(if (it) 700 else 0)
        }
        Spacer(Modifier.height(12.dp))
        ChoiceGrid(
            listOf(
                SpatialMode.MUSIC to tr(K.TY_MUSIC), SpatialMode.CONCERT to tr(K.SP_CONCERT),
                SpatialMode.CINEMA to tr(K.SM_CINEMA), SpatialMode.GAME to tr(K.SM_GAMING)
            ),
            s.spatialMode
        ) {
            ensureOn()
            EqEngine.setSpatialMode(it)
            if (!on) EqEngine.setVirtualizer(700)
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            BigKnob(
                value = s.virtualizer / 1000f,
                icon = Icons.Filled.SurroundSound,
                title = tr(K.INTENSITY),
                valueText = "${s.virtualizer / 10} %",
                active = s.enabled && on,
                modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(0.68f)
            ) {
                ensureOn()
                EqEngine.setVirtualizer((it * 1000f).roundToInt())
            }
        }
        InfoRow(tr(K.DEV_CURRENT), deviceLabel(device), if (device.isHeadphones) Lime else Warn)
        if (noVirtualizer) {
            Spacer(Modifier.height(8.dp))
            Note(tr(K.SP_PARTIAL))
        }
    }
    GlassCard {
        if (known && !st.dynamicsProcessing) {
            Note(tr(K.NEEDS_DP), Warn)
            Spacer(Modifier.height(10.dp))
        }
        ToggleRow(tr(K.SP_ROTATION), s.rotation, tr(K.SP_ROTATION_D)) {
            ensureOn()
            EqEngine.setRotation(it)
        }
        if (s.rotation) {
            Spacer(Modifier.height(12.dp))
            val range = Spatial.MAX_TURN_S - Spatial.MIN_TURN_S
            SliderRow(
                tr(K.SP_TURN), "${s.rotationSec} s", (s.rotationSec - Spatial.MIN_TURN_S) / range.toFloat()
            ) { EqEngine.setRotationSec(Spatial.MIN_TURN_S + (it * range).roundToInt()) }
        }
    }
    if (s.enabled) CompareCard()
    GlassCard { Note(tr(K.SURROUND_NOTE)) }
}

// ------------------------------------------------------------ Bass Engine Pro

@Composable
private fun BassModule() {
    val s by EqEngine.state.collectAsStateWithLifecycle()
    val ensureOn = rememberEnsureOn()
    GlassCard {
        ChoiceGrid(
            listOf(
                BassMode.DEEP to tr(K.BM_DEEP), BassMode.PUNCH to tr(K.BM_PUNCH),
                BassMode.SUB to tr(K.BM_SUB), BassMode.ORIGINAL to tr(K.BM_ORIGINAL)
            ),
            s.bassMode
        ) {
            ensureOn()
            EqEngine.setBassMode(it)
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            BigKnob(
                value = s.bass / 1000f,
                icon = Icons.Filled.GraphicEq,
                title = tr(K.INTENSITY),
                valueText = signedDb(Dsp.bassDb(s.bass)),
                active = s.enabled,
                modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(0.68f)
            ) {
                ensureOn()
                EqEngine.setBass((it * 1000f).roundToInt())
            }
        }
        SliderRow(
            tr(K.BASS_FREQ), "${s.bassCutoff.roundToInt()} Hz",
            (s.bassCutoff - MIN_BASS_HZ) / (MAX_BASS_HZ - MIN_BASS_HZ)
        ) {
            ensureOn()
            EqEngine.setBassCutoff((MIN_BASS_HZ + it * (MAX_BASS_HZ - MIN_BASS_HZ)).roundToInt().toFloat())
        }
    }
    GlassCard {
        ToggleRow(tr(K.LIMITER), s.limiter, tr(K.BASS_SAFE)) { EqEngine.setLimiter(it) }
    }
    DynamicsSupportNote()
}

/** Rappelle la limite des appareils sans DynamicsProcessing (Android 8, certains fabricants). */
@Composable
private fun DynamicsSupportNote() {
    val s by EqEngine.state.collectAsStateWithLifecycle()
    val st by EqEngine.status.collectAsStateWithLifecycle()
    if (s.enabled && st.attached && !st.dynamicsProcessing) GlassCard { Note(tr(K.NEEDS_DP), Warn) }
}

// ------------------------------------------------------------ Dynamic Sound Control + normaliseur

@Composable
private fun DynamicsModule() {
    val s by EqEngine.state.collectAsStateWithLifecycle()
    val ensureOn = rememberEnsureOn()
    DynamicsSupportNote()
    GlassCard {
        ChoiceGrid(
            listOf(
                DynamicsMode.OFF to tr(K.DY_OFF), DynamicsMode.LIGHT to tr(K.DY_LIGHT),
                DynamicsMode.MEDIUM to tr(K.DY_MEDIUM), DynamicsMode.NIGHT to tr(K.DY_NIGHT)
            ),
            s.dynamics
        ) {
            ensureOn()
            EqEngine.setDynamics(it)
        }
    }
    GlassCard {
        ToggleRow(tr(K.NORM), s.normalizer, tr(K.NORM_D)) {
            ensureOn()
            EqEngine.setNormalizer(it)
        }
    }
    GlassCard {
        ToggleRow(tr(K.LIMITER), s.limiter) { EqEngine.setLimiter(it) }
    }
}

// ------------------------------------------------------------ Headphone Optimizer

@Composable
private fun deviceLabel(device: OutputDevice): String {
    val base = when (device.kind) {
        DeviceKind.SPEAKER -> tr(K.DEV_SPEAKER)
        DeviceKind.WIRED -> tr(K.DEV_WIRED)
        // DAC, carte son : rien ne dit que c'est un casque.
        DeviceKind.USB -> if (device.isHeadphones) tr(K.DEV_USB) else "USB"
        DeviceKind.BLUETOOTH -> tr(K.DEV_BT)
    }
    return if (device.name.isBlank() || device.kind == DeviceKind.WIRED) base else "$base · ${device.name}"
}

@Composable
private fun HeadphonesModule() {
    val device by Devices.current.collectAsStateWithLifecycle()
    val saved by EqEngine.deviceProfiles.collectAsStateWithLifecycle()
    val settings by EqEngine.settings.collectAsStateWithLifecycle()
    val ensureOn = rememberEnsureOn()
    val label = deviceLabel(device)

    GlassCard {
        InfoRow(tr(K.DEV_CURRENT), label)
        Spacer(Modifier.height(12.dp))
        BoostButton(tr(K.DEV_SAVE)) { EqEngine.saveDeviceProfile(device.key, label) }
        Spacer(Modifier.height(14.dp))
        ToggleRow(tr(K.DEV_AUTO), settings.deviceAutoApply) { EqEngine.setDeviceAutoApply(it) }
    }
    GlassCard {
        CardTitle(tr(K.DEV_SAVED))
        Spacer(Modifier.height(8.dp))
        if (saved.isEmpty()) Note(tr(K.NO_PROFILE))
        saved.forEach { p ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    p.label, Modifier.weight(1f), fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    fontWeight = if (p.key == device.key) FontWeight.Bold else FontWeight.Normal,
                    color = if (p.key == device.key) Lime else TextHi
                )
                TextButton(onClick = { ensureOn(); EqEngine.applyDeviceProfile(p) }) {
                    Text(tr(K.APPLY), color = Lime)
                }
                ProfileAction(Icons.Filled.Delete, tr(K.DELETE)) { EqEngine.deleteDeviceProfile(p.key) }
            }
        }
    }
    GlassCard { Note(tr(K.DEV_NOTE)) }
}

@Composable
private fun ProfileAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(icon, contentDescription = label, tint = TextHi, modifier = Modifier.size(20.dp))
    }
}

// ------------------------------------------------------------ Custom EQ Studio

@Composable
private fun EqStudioModule(onUnlock: () -> Unit) {
    val context = LocalContext.current
    val s by EqEngine.state.collectAsStateWithLifecycle()
    val profiles by EqEngine.profiles.collectAsStateWithLifecycle()
    val entitled by Edition.entitled.collectAsStateWithLifecycle()
    val ensureOn = rememberEnsureOn()
    var name by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf<Profile?>(null) }
    var importing by remember { mutableStateOf(false) }

    GlassCard(corner = 30, pad = 14) { EqSliders(s) { i, v -> ensureOn(); EqEngine.setBand(i, v) } }

    GlassCard {
        // Édition commerciale sans Premium : un seul profil, que l'on peut remplacer.
        val canSave = entitled || profiles.isEmpty() || profiles.any { it.name == name.trim() }
        BoostField(name, tr(K.NAME)) { name = it.take(30) }
        Spacer(Modifier.height(10.dp))
        BoostButton(tr(K.SAVE), enabled = name.isNotBlank()) {
            if (canSave) {
                EqEngine.saveProfile(name)
                name = ""
            } else {
                onUnlock()
            }
        }
        Spacer(Modifier.height(8.dp))
        BoostButton(tr(K.IMPORT), primary = false) {
            if (entitled || profiles.isEmpty()) importing = true else onUnlock()
        }
        EditionProfileNote()
    }

    GlassCard {
        if (profiles.isEmpty()) Note(tr(K.NO_PROFILE))
        profiles.forEach { p ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    p.name, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                TextButton(onClick = { ensureOn(); EqEngine.applyProfile(p) }) { Text(tr(K.APPLY), color = Lime) }
            }
            Row {
                ProfileAction(Icons.Filled.Edit, tr(K.RENAME)) { renaming = p }
                ProfileAction(Icons.Filled.Share, tr(K.SHARE)) { shareProfile(context, p) }
                ProfileAction(Icons.Filled.Delete, tr(K.DELETE)) { EqEngine.deleteProfile(p.name) }
            }
        }
    }

    renaming?.let { p ->
        TextDialog(tr(K.RENAME), tr(K.NAME), p.name, tr(K.NAME_TAKEN), { renaming = null }) { text ->
            EqEngine.renameProfile(p.name, text)
        }
    }
    if (importing) {
        TextDialog(tr(K.IMPORT), tr(K.IMPORT_HINT), "", tr(K.IMPORT_FAIL), { importing = false }) { text ->
            EqEngine.importProfile(text)
        }
    }
}

private fun shareProfile(context: Context, p: Profile) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, "BoostZ · ${p.name}\n" + EqEngine.exportProfile(p))
    runCatching { context.startActivity(Intent.createChooser(send, null)) }
}

@Composable
private fun BoostField(value: String, label: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
}

/** Boîte de saisie : se ferme si [onSubmit] renvoie true, sinon affiche [error]. */
@Composable
private fun TextDialog(
    title: String,
    label: String,
    initial: String,
    error: String,
    onClose: () -> Unit,
    onSubmit: (String) -> Boolean
) {
    var text by remember { mutableStateOf(initial) }
    var failed by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(4000); failed = false },
                label = { Text(if (failed) error else label) },
                isError = failed,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(onClick = { if (onSubmit(text)) onClose() else failed = true }) { Text(tr(K.OK)) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(tr(K.CANCEL)) } }
    )
}
