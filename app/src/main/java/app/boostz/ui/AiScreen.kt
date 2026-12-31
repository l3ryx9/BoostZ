package app.boostz.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.boostz.K
import app.boostz.ai.AiPhase
import app.boostz.ai.AiSound
import app.boostz.ai.AiState
import app.boostz.ai.SoundGoal
import app.boostz.ai.SoundType
import app.boostz.audio.EqEngine
import app.boostz.tr
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private fun typeKey(t: SoundType): K = when (t) {
    SoundType.VOICE -> K.TY_VOICE
    SoundType.SINGING -> K.TY_SINGING
    SoundType.ACOUSTIC -> K.TY_ACOUSTIC
    SoundType.ROCK -> K.P_ROCK
    SoundType.URBAN -> K.TY_URBAN
    SoundType.ELECTRONIC -> K.P_ELECTRONIC
    SoundType.POP -> K.P_POP
    SoundType.MUSIC -> K.TY_MUSIC
    SoundType.ACTION -> K.TY_ACTION
}

private fun typeIcon(t: SoundType): ImageVector = when (t) {
    SoundType.VOICE -> Icons.Filled.RecordVoiceOver
    SoundType.SINGING -> Icons.Filled.Mic
    SoundType.ACOUSTIC -> Icons.Filled.LibraryMusic
    SoundType.ROCK -> Icons.Filled.Album
    SoundType.URBAN -> Icons.Filled.Speaker
    SoundType.ELECTRONIC -> Icons.Filled.GraphicEq
    SoundType.POP -> Icons.Filled.Headphones
    SoundType.MUSIC -> Icons.Filled.MusicNote
    SoundType.ACTION -> Icons.Filled.Bolt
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
        GlassCard {
            CardTitle(tr(K.AI_GOAL))
            Spacer(Modifier.height(10.dp))
            ChoiceGrid(SoundGoal.entries.map { it to tr(goalKey(it)) }, settings.aiGoal) { AiSound.setGoal(it) }
        }
        GlassCard { Note(tr(K.AI_NOTE)) }
    }
}

/** Rappel sur l'écran principal : ce que l'IA automatique reconnaît en ce moment. */
@Composable
fun AiCard(modifier: Modifier, onOpen: () -> Unit) {
    val ai by AiSound.state.collectAsStateWithLifecycle()
    GlassCard(modifier = modifier, pad = 14, onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Psychology, contentDescription = null, tint = Lime, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(tr(K.AI_TITLE), fontSize = 12.sp, color = TextLo)
                Text(phaseText(ai), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextHi)
            }
        }
    }
}

/** Avant / Après : fait entendre tout de suite la différence. Revient seul sur « Après ». */
@Composable
fun CompareCard(modifier: Modifier) {
    val before by EqEngine.bypass.collectAsStateWithLifecycle()
    GlassCard(modifier = modifier, pad = 12) {
        ChoiceGrid(listOf(true to tr(K.BEFORE), false to tr(K.AFTER)), before) { EqEngine.setBypass(it) }
    }
}
