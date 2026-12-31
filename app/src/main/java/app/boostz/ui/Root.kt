package app.boostz.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.res.painterResource
import app.boostz.R
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.boostz.BuildConfig
import app.boostz.K
import app.boostz.Lang
import app.boostz.I18n
import app.boostz.tr
import app.boostz.audio.EqEngine
import app.boostz.hearing.HearingMonitor
import app.boostz.money.Ads
import app.boostz.money.Premium
import kotlinx.coroutines.delay

@Composable
fun BoostRoot() {
    BoostTheme {
        var tab by rememberSaveable { mutableIntStateOf(0) }
        // L'intro n'est montrée qu'au tout premier lancement.
        var intro by rememberSaveable { mutableStateOf(!EqEngine.settings.value.introSeen) }
        var page by rememberSaveable { mutableStateOf<Page?>(null) }
        val context = LocalContext.current
        val entitled by Premium.entitled.collectAsStateWithLifecycle()

        val close: () -> Unit = {
            val natural = page?.natural == true
            page = null
            if (natural) context.findActivity()?.let { Ads.onNaturalTransition(it) }
        }

        // Consentement puis publicités : après l'intro, et jamais en Premium.
        LaunchedEffect(intro, entitled) {
            if (!intro && !entitled) context.findActivity()?.let { Ads.start(it) }
        }
        // Protection auditive active dès que l'application est visible, même moteur arrêté.
        val owner = LocalLifecycleOwner.current
        LaunchedEffect(owner) {
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                HearingMonitor.appVisible = true
                try {
                    while (true) {
                        HearingMonitor.tick(context)
                        delay(1_500)
                    }
                } finally {
                    HearingMonitor.appVisible = false
                }
            }
        }
        // Avertit dès que la molette du volume ou des basses entre dans la zone forte.
        val audioState by EqEngine.state.collectAsStateWithLifecycle()
        LaunchedEffect(audioState.enabled, audioState.loudness, audioState.bass) {
            HearingMonitor.onBoostChanged(context)
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(Bg)
                // Lueur verte d'ambiance derrière les boutons (proportionnelle à l'écran).
                .drawBehind {
                    val w = size.width
                    val h = size.height
                    // Dégradé de fond, puis trois lueurs : citron au centre, turquoise et violet dans les coins.
                    drawRect(Brush.verticalGradient(listOf(Color(0xFF08120C), Bg, Color(0xFF060A0E))))
                    drawRect(
                        Brush.radialGradient(
                            colors = listOf(Lime.copy(alpha = 0.14f), Color.Transparent),
                            center = Offset(w * 0.5f, h * 0.36f),
                            radius = w * 0.85f
                        )
                    )
                    drawRect(
                        Brush.radialGradient(
                            colors = listOf(Aqua.copy(alpha = 0.10f), Color.Transparent),
                            center = Offset(w * 0.98f, h * 0.74f),
                            radius = w * 0.80f
                        )
                    )
                    drawRect(
                        Brush.radialGradient(
                            colors = listOf(Violet.copy(alpha = 0.09f), Color.Transparent),
                            center = Offset(w * 0.02f, h * 0.95f),
                            radius = w * 0.75f
                        )
                    )
                }
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    // Barres système, encoche, coins et clavier, dans toutes les orientations.
                    .windowInsetsPadding(WindowInsets.safeDrawing)
            ) {
                Box(Modifier.weight(1f)) {
                    val current = page
                    if (current == null) {
                        Column(Modifier.fillMaxSize()) {
                            Header(onPremium = { page = Page.PREMIUM })
                            Tabs(tab) { tab = it }
                            Box(Modifier.weight(1f).padding(top = 14.dp)) {
                                when (tab) {
                                    0 -> MainScreen()
                                    1 -> EqualizerScreen()
                                    else -> StudioScreen { page = it }
                                }
                            }
                        }
                    } else {
                        BackHandler { close() }
                        ModulePage(current, onBack = close, onPremium = { page = Page.PREMIUM })
                    }
                }
                // Jamais de publicité sur la protection auditive ni sur la page Premium.
                if (!intro && page != Page.HEARING && page != Page.PREMIUM) AdBanner()
            }
            if (!intro) WarningPopup(Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.safeDrawing))
            AnimatedVisibility(
                visible = intro,
                enter = EnterTransition.None,
                exit = fadeOut(tween(450))
            ) {
                IntroScreen {
                    EqEngine.markIntroSeen()
                    intro = false
                }
            }
        }
    }
}

@Composable
private fun Header(onPremium: () -> Unit) = CapFontScale(1f) {
    val narrow = isNarrow()
    val stateFlow = EqEngine.state.collectAsStateWithLifecycle()
    val enabled by remember { derivedStateOf { stateFlow.value.enabled } }
    val settings by EqEngine.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val power = rememberPower()
    var menu by remember { mutableStateOf(false) }
    var langMenu by remember { mutableStateOf(false) }

    Row(
        Modifier
            .contentWidth()
            .padding(start = if (narrow) 10.dp else 18.dp, end = 4.dp, top = 6.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painter = painterResource(R.drawable.logo_boostz),
            contentDescription = "Logo BoostZ",
            modifier = Modifier.size(if (narrow) 36.dp else 44.dp).clip(CircleShape)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = Color.White)) { append("Boost") }
                withStyle(SpanStyle(color = Lime)) { append("Z") }
            },
            modifier = Modifier.weight(1f),
            maxLines = 1,
            softWrap = false,
            style = TextStyle(
                fontSize = if (narrow) 25.sp else 34.sp,
                fontWeight = FontWeight.ExtraBold,
                fontStyle = FontStyle.Italic
            )
        )
        if (!BuildConfig.FREE_ACCESS) {
            val owned by Premium.owned.collectAsStateWithLifecycle()
            IconButton(onClick = onPremium) {
                Icon(
                    Icons.Filled.WorkspacePremium, contentDescription = tr(K.PREMIUM),
                    tint = if (owned) Lime else TextHi
                )
            }
        }
        // Drapeau : choix de la langue
        Box {
            val current = I18n.resolve(settings.lang)
            IconButton(onClick = { langMenu = true }) {
                Text(current.flag, fontSize = 22.sp)
            }
            DropdownMenu(expanded = langMenu, onDismissRequest = { langMenu = false }) {
                Lang.entries.forEach { l ->
                    DropdownMenuItem(
                        text = { Text(l.flag + "  " + l.label) },
                        trailingIcon = {
                            if (l == current) Icon(Icons.Filled.Check, contentDescription = null, tint = Lime)
                        },
                        onClick = {
                            EqEngine.setLanguage(l.code)
                            langMenu = false
                        }
                    )
                }
            }
        }
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Filled.MoreVert, contentDescription = "Menu", tint = TextHi)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text(if (enabled) tr(K.MENU_STOP) else tr(K.MENU_START)) },
                    onClick = {
                        menu = false
                        power(!enabled)
                    }
                )
                DropdownMenuItem(
                    text = { Text(tr(K.MENU_BOOT)) },
                    trailingIcon = {
                        if (settings.startOnBoot) Icon(Icons.Filled.Check, contentDescription = null, tint = Lime)
                    },
                    onClick = { EqEngine.setStartOnBoot(!settings.startOnBoot) }
                )
                DropdownMenuItem(
                    text = { Text(tr(K.MENU_RESTART)) },
                    onClick = {
                        menu = false
                        EqEngine.rebuild()
                    }
                )
            }
        }
    }
}

/** Onglets « Principale », « Equalizer » et « Studio ». */
@Composable
private fun Tabs(selected: Int, onSelect: (Int) -> Unit) = CapFontScale {
    val outer = RoundedCornerShape(30.dp)
    Row(
        Modifier
            .contentWidth()
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .clip(outer)
            .background(Brush.linearGradient(listOf(CardHi, Card, Color(0xFF0A1714))), outer)
            .border(
                1.dp,
                Brush.linearGradient(listOf(Color.White.copy(alpha = 0.16f), Aqua.copy(alpha = 0.10f))),
                outer
            )
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        TabItem(
            if (selected == 0) Icons.Filled.Home else Icons.Outlined.Home,
            tr(K.TAB_MAIN), selected == 0, Modifier.weight(1f)
        ) { onSelect(0) }
        TabItem(Icons.Filled.Tune, tr(K.TAB_EQ), selected == 1, Modifier.weight(1f)) { onSelect(1) }
        TabItem(Icons.Filled.GraphicEq, tr(K.TAB_STUDIO), selected == 2, Modifier.weight(1f)) { onSelect(2) }
    }
}

@Composable
private fun TabItem(icon: ImageVector, label: String, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(26.dp)
    // Icône au-dessus du texte : trois onglets lisibles dans les huit langues.
    Column(
        modifier
            .height(54.dp)
            .clip(shape)
            .then(
                if (active) Modifier.background(Brush.linearGradient(AccentGradient), shape)
                else Modifier
            )
            .selectable(selected = active, role = Role.Tab, onClick = onClick),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = null, tint = if (active) Ink else TextHi, modifier = Modifier.size(22.dp))
        Text(
            label,
            fontSize = 13.sp,
            lineHeight = 16.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            color = if (active) Ink else TextHi
        )
    }
}
