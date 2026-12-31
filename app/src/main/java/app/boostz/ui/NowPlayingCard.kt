package app.boostz.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.boostz.K
import app.boostz.audio.NowPlaying
import app.boostz.tr

private val MINI_LEVELS = listOf(0.35f, 0.65f, 0.5f, 0.9f, 0.6f, 0.8f, 0.45f, 0.7f)

/** Titre en cours ; ouvre le lecteur, ou l'écran d'autorisation si le titre n'est pas accessible. */
@Composable
fun NowPlayingCard() {
    val track by NowPlaying.track.collectAsStateWithLifecycle()
    val access by NowPlaying.access.collectAsStateWithLifecycle()
    val context = LocalContext.current
    GlassCard(
        pad = 14,
        onClick = { if (access) NowPlaying.openPlayer(context) else NowPlaying.openAccessSettings(context) }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(46.dp).clip(CircleShape).background(CardHi).border(1.dp, Edge, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.MusicNote, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (track?.playing == false) tr(K.PAUSED) else tr(K.NOW_PLAYING),
                    fontSize = 12.sp, color = TextLo
                )
                Text(
                    when {
                        !access -> tr(K.ALLOW_TITLE)
                        track == null -> tr(K.NO_MUSIC)
                        track?.artist.isNullOrBlank() -> track?.title.orEmpty()
                        else -> "${track?.title} · ${track?.artist}"
                    },
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextHi,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            MiniBars(MINI_LEVELS, Modifier.width(72.dp).height(26.dp))
            Spacer(Modifier.width(6.dp))
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = TextHi)
        }
    }
}
