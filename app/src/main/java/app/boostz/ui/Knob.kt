package app.boostz.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

private const val START_ANGLE = 135f
private const val SWEEP = 270f

private fun angleOf(o: Offset, size: IntSize): Float =
    Math.toDegrees(atan2((o.y - size.height / 2f).toDouble(), (o.x - size.width / 2f).toDouble())).toFloat()

private fun polar(c: Offset, r: Float, deg: Float): Offset {
    val rad = Math.toRadians(deg.toDouble())
    return Offset(c.x + cos(rad).toFloat() * r, c.y + sin(rad).toFloat() * r)
}

/** Flèche courbe autour du bouton (indique qu'il se tourne). Le pinceau est calculé une seule fois. */
private fun DrawScope.curvedArrow(
    c: Offset, r: Float, startDeg: Float, sweepDeg: Float, brush: Brush, color: Color, width: Float
) {
    drawArc(
        brush = brush,
        startAngle = startDeg,
        sweepAngle = sweepDeg,
        useCenter = false,
        topLeft = Offset(c.x - r, c.y - r),
        size = Size(r * 2f, r * 2f),
        style = Stroke(width = width, cap = StrokeCap.Round)
    )
    val end = startDeg + sweepDeg
    val p = polar(c, r, end)
    val rad = Math.toRadians(end.toDouble())
    val dir = if (sweepDeg >= 0f) 1f else -1f
    val tx = -sin(rad).toFloat() * dir
    val ty = cos(rad).toFloat() * dir
    val nx = cos(rad).toFloat()
    val ny = sin(rad).toFloat()
    val h = width * 3.2f
    val head = Path().apply {
        moveTo(p.x + tx * h, p.y + ty * h)
        lineTo(p.x + nx * h * 0.65f, p.y + ny * h * 0.65f)
        lineTo(p.x - nx * h * 0.65f, p.y - ny * h * 0.65f)
        close()
    }
    drawPath(head, color)
}

/**
 * Gros bouton rotatif BoostZ : anneau métallique gradué, arc vert lumineux qui suit la valeur,
 * disque central avec icône, titre et valeur. Se tourne du doigt en suivant le cercle.
 */
@Composable
fun BigKnob(
    value: Float,                // 0..1
    icon: ImageVector,
    title: String,
    valueText: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onChange: (Float) -> Unit
) {
    val latestValue by rememberUpdatedState(value)
    val latestChange by rememberUpdatedState(onChange)
    val haptic = LocalHapticFeedback.current

    // Le halo ne pulse que pendant que l'on tourne la molette. Au repos il est fixe : l'écran
    // n'est plus redessiné, ce qui économise la batterie.
    var turning by remember { mutableStateOf(false) }
    val pulse = remember { Animatable(1f) }
    LaunchedEffect(turning) {
        if (turning) {
            pulse.animateTo(0.7f, infiniteRepeatable(tween(700, easing = LinearEasing), RepeatMode.Reverse))
        } else if (pulse.value != 1f) {
            pulse.animateTo(1f, tween(250))
        }
    }

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .semantics {
                contentDescription = title.replace('\n', ' ')
                stateDescription = valueText
                progressBarRangeInfo = ProgressBarRangeInfo(value.coerceIn(0f, 1f), 0f..1f)
                setProgress { latestChange(it.coerceIn(0f, 1f)); true }
            }
            .pointerInput(Unit) {
                var acc = 0f
                var last = 0f
                var lastStep = 0
                detectDragGestures(
                    onDragStart = { o ->
                        turning = true
                        acc = latestValue
                        last = angleOf(o, size)
                        lastStep = (acc * 30f).toInt()
                    },
                    onDragEnd = { turning = false },
                    onDragCancel = { turning = false },
                    onDrag = { change, _ ->
                        change.consume()
                        val a = angleOf(change.position, size)
                        var delta = a - last
                        if (delta > 180f) delta -= 360f
                        if (delta < -180f) delta += 360f
                        last = a
                        acc = (acc + delta / SWEEP).coerceIn(0f, 1f)
                        val step = (acc * 30f).toInt()
                        if (step != lastStep) {
                            lastStep = step
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        latestChange(acc)
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Spacer(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .drawWithCache {
                    // Tout ce qui ne dépend que de la taille est calculé une fois (pinceaux, graduations).
                    val w = size.minDimension
                    val c = Offset(size.width / 2f, size.height / 2f)

                    val arrowColor = Color.White.copy(alpha = 0.85f)
                    val arrowBrush = Brush.sweepGradient(
                        listOf(arrowColor.copy(alpha = 0f), arrowColor, arrowColor), center = c
                    )
                    val rArrow = w * 0.47f

                    val rMetal = w * 0.40f
                    val metalW = w * 0.075f
                    val metalBrush = Brush.sweepGradient(
                        listOf(
                            Color(0xFF4A514A), Color(0xFF151915), Color(0xFF5A625A),
                            Color(0xFF181C18), Color(0xFF4A514A)
                        ),
                        center = c
                    )
                    val majorTicks = Path()
                    val minorTicks = Path()
                    for (k in 0 until 60) {
                        val deg = k * 6f
                        val major = k % 5 == 0
                        val r1 = rMetal + metalW * 0.30f
                        val r0 = rMetal + metalW * (if (major) -0.05f else 0.12f)
                        val a0 = polar(c, r0, deg)
                        val a1 = polar(c, r1, deg)
                        val path = if (major) majorTicks else minorTicks
                        path.moveTo(a0.x, a0.y)
                        path.lineTo(a1.x, a1.y)
                    }
                    val majorStroke = Stroke(width = w * 0.006f, cap = StrokeCap.Round)
                    val minorStroke = Stroke(width = w * 0.004f, cap = StrokeCap.Round)

                    val rArc = rMetal - metalW * 0.5f - w * 0.045f
                    val arcW = w * 0.045f
                    val tl = Offset(c.x - rArc, c.y - rArc)
                    val sz = Size(rArc * 2f, rArc * 2f)
                    val trackStroke = Stroke(width = arcW, cap = StrokeCap.Round)
                    val glowStroke = Stroke(width = arcW * 2.4f, cap = StrokeCap.Round)
                    val arcBrush = Brush.sweepGradient(
                        listOf(AquaDeep, Lime, LimeBright, LimeBright), center = c
                    )

                    val rDisc = rArc - arcW * 0.5f - w * 0.035f
                    val discBrush = Brush.radialGradient(
                        listOf(Color(0xFF232A23), Color(0xFF0B0E0B), Color(0xFF050705)),
                        center = Offset(c.x - rDisc * 0.3f, c.y - rDisc * 0.35f),
                        radius = rDisc * 1.5f
                    )
                    val discStroke = Stroke(width = w * 0.006f)
                    val tickMajor = Color.White.copy(alpha = 0.75f)
                    val tickMinor = Color.White.copy(alpha = 0.4f)

                    onDrawBehind {
                        val v = latestValue
                        val pulseNow = pulse.value

                        // Halo vert
                        drawCircle(
                            brush = Brush.radialGradient(
                                listOf(
                                    Lime.copy(alpha = (0.10f + 0.30f * v) * (if (active) pulseNow else 0.5f)),
                                    Color.Transparent
                                ),
                                center = c,
                                radius = w * 0.5f
                            ),
                            radius = w * 0.5f,
                            center = c
                        )

                        // Flèches courbes (droite vers le haut, gauche vers le bas)
                        curvedArrow(c, rArrow, 20f, -75f, arrowBrush, arrowColor, w * 0.012f)
                        curvedArrow(c, rArrow, 200f, -75f, arrowBrush, arrowColor, w * 0.012f)

                        // Anneau métallique et graduations
                        drawCircle(brush = metalBrush, radius = rMetal, center = c, style = Stroke(width = metalW))
                        drawPath(minorTicks, tickMinor, style = minorStroke)
                        drawPath(majorTicks, tickMajor, style = majorStroke)

                        // Piste et arc de valeur
                        drawArc(
                            color = Color(0xFF1A201A),
                            startAngle = START_ANGLE, sweepAngle = SWEEP, useCenter = false,
                            topLeft = tl, size = sz, style = trackStroke
                        )
                        if (v > 0.003f) {
                            val sweep = SWEEP * v
                            drawArc(
                                color = Lime.copy(alpha = 0.25f),
                                startAngle = START_ANGLE, sweepAngle = sweep, useCenter = false,
                                topLeft = tl, size = sz, style = glowStroke
                            )
                            rotate(START_ANGLE, c) {
                                drawArc(
                                    brush = arcBrush,
                                    startAngle = 0f, sweepAngle = sweep, useCenter = false,
                                    topLeft = tl, size = sz, style = trackStroke
                                )
                            }
                        }

                        // Disque central
                        drawCircle(brush = discBrush, radius = rDisc, center = c)
                        drawCircle(Color.White.copy(alpha = 0.08f), radius = rDisc, center = c, style = discStroke)

                        // Point lumineux au bout de l'arc
                        val dot = polar(c, rArc, START_ANGLE + SWEEP * v)
                        drawCircle(Lime.copy(alpha = 0.35f), radius = arcW * 1.3f, center = dot)
                        drawCircle(LimeBright, radius = arcW * 0.75f, center = dot)
                    }
                }
        )

        // Icône et textes grandissent ou rétrécissent avec la molette (dessinée pour 258 dp).
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
          val d = LocalDensity.current
          val zoom = (maxWidth.value / 258f).coerceIn(0.45f, 1.6f)
          CompositionLocalProvider(
            LocalDensity provides Density(d.density * zoom, minOf(d.fontScale, 1.15f))
          ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
                Text(
                    title,
                    fontSize = 13.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                Text(valueText, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = Lime)
            }
          }
        }
    }
}
