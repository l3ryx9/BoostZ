package app.boostz.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.boostz.K
import app.boostz.ai.AiPhase
import app.boostz.ai.AiSound
import app.boostz.ai.AiState
import app.boostz.ai.SoundGoal
import app.boostz.ai.SoundType
import app.boostz.ai.Taste
import app.boostz.ai.ToneVerdict
import app.boostz.audio.EqEngine
import app.boostz.tr
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private fun typeKey(t: SoundType): K = when (t) {
    SoundType.VOICE -> K.TY_VOICE
    SoundType.SINGING -> K.TY_SINGING
    SoundType.CLASSICAL -> K.P_CLASSICAL
    SoundType.JAZZ -> K.TY_JAZZ
    SoundType.ACOUSTIC -> K.TY_ACOUSTIC
    SoundType.ROCK -> K.P_ROCK
    SoundType.METAL -> K.TY_METAL
    SoundType.POP -> K.P_POP
    SoundType.HIPHOP -> K.P_HIPHOP
    SoundType.RNB -> K.TY_RNB
    SoundType.REGGAE -> K.TY_REGGAE
    SoundType.LATIN -> K.TY_LATIN
    SoundType.ELECTRONIC -> K.P_ELECTRONIC
    SoundType.AMBIENT -> K.TY_AMBIENT
    SoundType.MUSIC -> K.TY_MUSIC
    SoundType.ACTION -> K.TY_ACTION
}

private fun typeIcon(t: SoundType): ImageVector = when (t) {
    SoundType.VOICE -> Icons.Filled.RecordVoiceOver
    SoundType.SINGING -> Icons.Filled.Mic
    SoundType.CLASSICAL, SoundType.JAZZ, SoundType.ACOUSTIC -> Icons.Filled.LibraryMusic
    SoundType.ROCK, SoundType.METAL -> Icons.Filled.Album
    SoundType.HIPHOP, SoundType.RNB, SoundType.REGGAE -> Icons.Filled.Speaker
    SoundType.ELECTRONIC -> Icons.Filled.GraphicEq
    SoundType.POP, SoundType.LATIN -> Icons.Filled.Headphones
    SoundType.AMBIENT, SoundType.MUSIC -> Icons.Filled.MusicNote
    SoundType.ACTION -> Icons.Filled.Bolt
}

private fun verdictKey(v: ToneVerdict): K = when (v) {
    ToneVerdict.GOOD -> K.TN_GOOD
    ToneVerdict.DARK -> K.TN_DARK
    ToneVerdict.BRIGHT -> K.TN_BRIGHT
    ToneVerdict.BOOMY -> K.TN_BOOMY
    ToneVerdict.THIN -> K.TN_THIN
}

private fun goalKey(g: SoundGoal): K = when (g) {
    SoundGoal.MUSIC -> K.GOAL_MUSIC
    SoundGoal.BASS -> K.GOAL_BASS
    SoundGoal.VOICE -> K.GOAL_VOICE
    SoundGoal.CLARITY -> K.GOAL_CLARITY
    SoundGoal.DIALOG -> K.GOAL_DIALOG
    SoundGoal.HEADPHONES -> K.GOAL_HEADPHONES
}

@Composable
private fun phaseText(ai: AiState): String = when (ai.phase) {
    AiPhase.IDLE -> tr(K.AI_IDLE)
    AiPhase.LISTENING -> tr(K.AI_LISTENING)
    AiPhase.HEARD -> ai.content?.let { tr(typeKey(it.main)) } ?: tr(K.AI_IDLE)
    AiPhase.NO_SIGNAL -> tr(K.AI_NOSIGNAL)
    AiPhase.UNAVAILABLE -> tr(K.AI_UNAVAILABLE)
}

@Composable
fun AiModule() {
    AnalysisPermission {
        val context = LocalContext.current
        val ai by AiSound.state.collectAsStateWithLifecycle()
        val settings by EqEngine.settings.collectAsStateWithLifecycle()
        val ensureOn = rememberEnsureOn()
        val scope = rememberCoroutineScope()

        GlassCard(highlighted = settings.aiAuto) {
            ToggleRow(tr(K.AI_AUTO), settings.aiAuto, tr(K.AI_AUTO_D)) {
                if (it) ensureOn()
                EqEngine.setAiAuto(it)
            }
        }
        GlassCard {
            CardTitle(tr(K.AI_HEARD))
            Spacer(Modifier.height(10.dp))
            val shares = ai.content?.shares
            if (shares == null || ai.phase != AiPhase.HEARD) {
                Note(phaseText(ai), if (ai.phase == AiPhase.UNAVAILABLE) Warn else TextLo)
            } else {
                shares.take(3).forEachIndexed { i, (type, share) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(typeIcon(type), contentDescription = null, tint = if (i == 0) Lime else TextLo, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            tr(typeKey(type)), Modifier.weight(1f), fontSize = if (i == 0) 18.sp else 14.sp,
                            fontWeight = if (i == 0) FontWeight.Bold else FontWeight.Medium,
                            color = if (i == 0) TextHi else TextLo
                        )
                        Text("${(share * 100).roundToInt()} %", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Lime)
                    }
                    LevelBar(share, if (i == 0) Lime else Aqua)
                    Spacer(Modifier.height(6.dp))
                }
                ai.verdict?.let { Note(tr(verdictKey(it)), if (it == ToneVerdict.GOOD) Lime else Aqua) }
            }
            if (!settings.aiAuto) {
                Spacer(Modifier.height(12.dp))
                val busy = ai.phase == AiPhase.LISTENING
                BoostButton(if (busy) tr(K.AI_LISTENING) else tr(K.AI_ONCE), enabled = !busy) {
                    ensureOn()
                    scope.launch { AiSound.analyzeOnce(context) }
                }
            }
        }
        ai.content?.main?.takeIf { ai.phase == AiPhase.HEARD }?.let { type ->
            TasteCard(type, settings.aiTaste[type] ?: Taste())
        }
        if (ai.phase == AiPhase.HEARD) CompareCard()
        GlassCard {
            CardTitle(tr(K.AI_GOAL))
            Spacer(Modifier.height(10.dp))
            ChoiceGrid(SoundGoal.entries.map { it to tr(goalKey(it)) }, settings.aiGoal) { AiSound.setGoal(it) }
        }
        GlassCard { Note(tr(K.AI_NOTE)) }
    }
}

/** Goûts retenus pour la famille reconnue : trois réglages de -4 à +4. */
@Composable
private fun TasteCard(type: SoundType, taste: Taste) {
    GlassCard {
        CardTitle(tr(K.TASTE) + " · " + tr(typeKey(type)))
        Spacer(Modifier.height(4.dp))
        Note(tr(K.TASTE_D))
        Spacer(Modifier.height(8.dp))
        TasteRow(tr(K.TONE_BASS), taste.bass) { AiSound.setTaste(type, taste.copy(bass = it)) }
        TasteRow(tr(K.TASTE_VOICE), taste.voice) { AiSound.setTaste(type, taste.copy(voice = it)) }
        TasteRow(tr(K.TONE_TREBLE), taste.treble) { AiSound.setTaste(type, taste.copy(treble = it)) }
    }
}

@Composable
private fun TasteRow(label: String, value: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = TextHi)
        IconButton(onClick = { onChange(value - 1) }, enabled = value > -Taste.MAX) {
            Icon(Icons.Filled.Remove, contentDescription = "$label -", tint = TextHi)
        }
        Text(
            if (value > 0) "+$value" else "$value", Modifier.width(34.dp),
            fontSize = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            color = if (value == 0) TextLo else Lime
        )
        IconButton(onClick = { onChange(value + 1) }, enabled = value < Taste.MAX) {
            Icon(Icons.Filled.Add, contentDescription = "$label +", tint = TextHi)
        }
    }
}

/** Avant / Après : fait entendre tout de suite la différence. Revient seul sur « Après ». */
@Composable
fun CompareCard(modifier: Modifier = Modifier) {
    val before by EqEngine.bypass.collectAsStateWithLifecycle()
    GlassCard(modifier = modifier, pad = 12) {
        ChoiceGrid(listOf(true to tr(K.BEFORE), false to tr(K.AFTER)), before) { EqEngine.setBypass(it) }
    }
}
