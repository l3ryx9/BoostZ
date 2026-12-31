package app.boostz.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.boostz.K
import app.boostz.tr

/** Orange d'avertissement, réservé à la protection auditive. */
val Warn = Color(0xFFFFB02E)
val Danger = Color(0xFFFF5A4D)

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Page plein écran : titre, retour, contenu défilant. */
@Composable
fun PageScaffold(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.contentWidth().padding(start = 4.dp, end = 16.dp, top = 6.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr(K.BACK), tint = TextHi)
            }
            Text(
                title, fontSize = 21.sp, fontWeight = FontWeight.Bold, color = TextHi,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                .contentWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content
        )
    }
}

@Composable
fun CardTitle(text: String) {
    Text(text, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = TextHi)
}

@Composable
fun Note(text: String, color: Color = TextLo) {
    Text(text, fontSize = 13.sp, lineHeight = 18.sp, color = color)
}

@Composable
fun ToggleRow(label: String, checked: Boolean, detail: String? = null, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextHi)
            if (detail != null) Note(detail)
        }
        Spacer(Modifier.width(12.dp))
        LimeSwitch(checked, onChange = onChange)
    }
}

@Composable
fun SliderRow(label: String, valueText: String, value: Float, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth()) {
            Text(label, Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = TextHi)
            Text(valueText, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Lime)
        }
        LimeSlider(value, label = label, onChange = onChange)
    }
}

/** Choix exclusif sous forme de pastilles, [columns] par ligne. */
@Composable
fun <T> ChoiceGrid(items: List<Pair<T, String>>, selected: T, columns: Int = 2, onSelect: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (value, label) ->
                    ChoiceChip(label, value == selected, Modifier.weight(1f)) { onSelect(value) }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun ChoiceChip(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(
                if (selected) Brush.linearGradient(listOf(Lime.copy(alpha = 0.38f), Aqua.copy(alpha = 0.16f)))
                else Brush.linearGradient(listOf(CardHi, Card)),
                shape
            )
            .border(
                if (selected) 1.5.dp else 1.dp,
                if (selected) Brush.linearGradient(listOf(Lime, Aqua)) else SolidColor(Color.White.copy(alpha = 0.08f)),
                shape
            )
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label, fontSize = 13.sp, lineHeight = 16.sp, textAlign = TextAlign.Center,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) Color.White else TextHi
        )
    }
}

/** Bouton principal (dégradé citron vers turquoise) ou secondaire (contour). */
@Composable
fun BoostButton(
    text: String,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(24.dp)
    val background = when {
        !enabled -> Brush.linearGradient(listOf(CardHi, CardHi))
        primary -> Brush.linearGradient(AccentGradient)
        else -> Brush.linearGradient(listOf(CardHi, Card))
    }
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(background, shape)
            .then(if (primary) Modifier else Modifier.border(1.dp, Lime.copy(alpha = 0.45f), shape))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            color = when {
                !enabled -> TextLo
                primary -> Ink
                else -> TextHi
            }
        )
    }
}

fun signedDb(v: Float): String {
    val r = Math.round(v * 2f) / 2f
    val text = if (r % 1f == 0f) r.toInt().toString() else r.toString()
    return (if (r > 0f) "+" else "") + text + " dB"
}
