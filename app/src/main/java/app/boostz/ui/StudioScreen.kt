package app.boostz.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.SurroundSound
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.boostz.BuildConfig
import app.boostz.K
import app.boostz.audio.EqEngine
import app.boostz.audio.SessionMode
import app.boostz.money.Premium
import app.boostz.tr

/** Pages ouvertes par-dessus les onglets. [natural] : quitter la page est une transition naturelle. */
enum class Page(val natural: Boolean = true) {
    SMART, SURROUND, BASS, DYNAMICS, HEADPHONES, SPECTRUM, EQ_STUDIO, AI,
    HEARING(false), PREMIUM(false), COMPAT(false)
}

private class Module(val page: Page, val icon: ImageVector, val title: K, val detail: K, val premium: Boolean)

private val MODULES = listOf(
    Module(Page.AI, Icons.Filled.Psychology, K.AI_TITLE, K.AI_D, true),
    Module(Page.HEARING, Icons.Filled.Hearing, K.HEAR_SHORT, K.HEAR_D, false),
    Module(Page.SPECTRUM, Icons.Filled.BarChart, K.M_SPEC, K.M_SPEC_D, false),
    Module(Page.EQ_STUDIO, Icons.Filled.Tune, K.M_EQ, K.M_EQ_D, false),
    Module(Page.SMART, Icons.Filled.AutoAwesome, K.M_SMART, K.M_SMART_D, true),
    Module(Page.SURROUND, Icons.Filled.SurroundSound, K.M_SURROUND, K.M_SURROUND_D, true),
    Module(Page.BASS, Icons.Filled.GraphicEq, K.M_BASS, K.M_BASS_D, true),
    Module(Page.DYNAMICS, Icons.Filled.Compress, K.M_DYN, K.M_DYN_D, true),
    Module(Page.HEADPHONES, Icons.Filled.Headphones, K.M_HEAD, K.M_HEAD_D, true),
    Module(Page.COMPAT, Icons.Filled.PhoneAndroid, K.COMPAT, K.COMPAT_D, false)
)

@Composable
fun StudioScreen(open: (Page) -> Unit) {
    val entitled by Premium.entitled.collectAsStateWithLifecycle()
    val owned by Premium.owned.collectAsStateWithLifecycle()

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).contentWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        NowPlayingCard()
        if (!owned && !BuildConfig.FREE_ACCESS) {
            GlassCard(highlighted = true, pad = 14, onClick = { open(Page.PREMIUM) }) {
                ModuleRow(Icons.Filled.WorkspacePremium, tr(K.PREMIUM), tr(K.PR_SUB), locked = false)
            }
        }
        MODULES.forEach { m ->
            GlassCard(pad = 14, onClick = { open(m.page) }) {
                ModuleRow(m.icon, tr(m.title), tr(m.detail), locked = m.premium && !entitled)
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun ModuleRow(icon: ImageVector, title: String, detail: String, locked: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(44.dp).clip(CircleShape).background(CardHi).border(1.dp, Edge, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = Lime, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextHi)
            Text(detail, fontSize = 13.sp, lineHeight = 17.sp, color = TextLo)
        }
        Spacer(Modifier.width(8.dp))
        Icon(
            if (locked) Icons.Filled.Lock else Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = if (locked) tr(K.UNLOCK) else null,
            tint = if (locked) TextLo else TextHi,
            modifier = Modifier.size(22.dp)
        )
    }
}

/** État réel des effets sur cet appareil et choix du mode de rattachement. */
@Composable
fun EngineCard() {
    val state by EqEngine.state.collectAsStateWithLifecycle()
    val st by EqEngine.status.collectAsStateWithLifecycle()
    val settings by EqEngine.settings.collectAsStateWithLifecycle()

    val reverbLabel = tr(K.REVERB)

    @Composable
    fun line(label: String, works: Boolean) {
        val text = when {
            !state.enabled -> tr(K.ST_INACTIVE)
            works -> tr(K.ST_ACTIVE)
            !st.attached || (st.globalMode && label == reverbLabel) -> tr(K.ST_INACTIVE)
            else -> tr(K.ST_UNAVAILABLE)
        }
        InfoRow(label, text, if (state.enabled && works) Lime else TextLo)
        Spacer(Modifier.height(8.dp))
    }

    GlassCard {
        CardTitle(tr(K.ST_TITLE))
        Spacer(Modifier.height(12.dp))
        line(tr(K.TAB_EQ), st.attached)
        line(tr(K.LIMITER), st.dynamicsProcessing)
        line(tr(K.M_SURROUND), st.virtualizer)
        line(tr(K.REVERB), st.reverb)
        if (state.enabled && st.globalMode) Note(tr(K.REV_GLOBAL))
        if (st.controlLost) Note(tr(K.ST_LOST), Warn)
        Note(tr(K.ST_NOTE))
        Spacer(Modifier.height(14.dp))
        Text(tr(K.MODE), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = TextHi)
        Spacer(Modifier.height(8.dp))
        ChoiceGrid(
            listOf(
                SessionMode.AUTO to tr(K.S_AUTO),
                SessionMode.GLOBAL to tr(K.S_GLOBAL),
                SessionMode.PLAYERS to tr(K.S_PLAYERS)
            ),
            settings.sessionMode, columns = 3
        ) { EqEngine.setSessionMode(it) }
    }
}
