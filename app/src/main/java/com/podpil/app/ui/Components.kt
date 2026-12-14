package com.podpil.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/* ───────────── Kart ───────────── */

private val CardShape = RoundedCornerShape(28.dp)

@Composable
fun GlassCard(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier
            .clip(CardShape)
            .background(Brush.verticalGradient(listOf(CardTop, CardBottom)))
            .border(
                1.dp,
                Brush.verticalGradient(listOf(Color(0x24FFFFFF), Color(0x08FFFFFF))),
                CardShape,
            ),
        content = content,
    )
}

@Composable
fun Chip(text: String, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(text, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.3.sp)
    }
}

@Composable
fun PulseDot(color: Color, active: Boolean, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "pulse")
    val p by t.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart),
        label = "p",
    )
    Canvas(modifier.size(14.dp)) {
        val r = size.minDimension / 2
        if (active) drawCircle(color.copy(alpha = (1f - p) * 0.45f), radius = r * (0.45f + p * 0.55f))
        drawCircle(color, radius = r * 0.36f)
    }
}

/* ───────────── Pil halkası ───────────── */

@Composable
fun BatteryRing(
    level: Int?,
    charging: Boolean,
    size: Dp,
    modifier: Modifier = Modifier,
    stroke: Dp = 8.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val sweep by animateFloatAsState(
        (level ?: 0) / 100f,
        tween(1100, easing = FastOutSlowInEasing),
        label = "sweep",
    )
    val color by animateColorAsState(levelColor(level, charging), tween(600), label = "c")
    val t = rememberInfiniteTransition(label = "glow")
    val glow by t.animateFloat(
        0.35f, 1f,
        infiniteRepeatable(tween(1300, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "g",
    )
    val glowAlpha = if (charging) glow else 0.7f

    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val s = stroke.toPx()
            val inset = s * 1.6f
            val arcSize = Size(this.size.width - inset * 2, this.size.height - inset * 2)
            val tl = Offset(inset, inset)
            drawArc(Track, 0f, 360f, false, tl, arcSize, style = Stroke(s))
            if (sweep > 0.001f) {
                drawArc(
                    color.copy(alpha = 0.16f * glowAlpha), -90f, 360f * sweep, false, tl, arcSize,
                    style = Stroke(s * 2.8f, cap = StrokeCap.Round),
                )
                drawArc(
                    Brush.linearGradient(listOf(lerp(color, Color.White, 0.35f), color)),
                    -90f, 360f * sweep, false, tl, arcSize,
                    style = Stroke(s, cap = StrokeCap.Round),
                )
            }
        }
        content()
    }
}

/* ───────────── Yüzde metni ───────────── */

@Composable
fun Percent(level: Int?, charging: Boolean, big: TextUnit = 40.sp, modifier: Modifier = Modifier) {
    val shown by animateIntAsState(level ?: 0, tween(1100, easing = FastOutSlowInEasing), label = "n")
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        if (charging && level != null) {
            Bolt(Mint, Modifier.size(width = 13.dp, height = 20.dp))
            Spacer(Modifier.width(6.dp))
        }
        if (level == null) {
            Text("—", color = TextFaint, fontSize = big, fontWeight = FontWeight.Bold)
        } else {
            Text(
                "%",
                color = TextDim,
                fontSize = big * 0.45f,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(end = 2.dp, top = 6.dp),
            )
            Text(
                "$shown",
                color = TextHi,
                fontSize = big,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-1.5).sp,
            )
        }
    }
}

@Composable
fun Bolt(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val p = Path().apply {
            moveTo(w * 0.62f, 0f)
            lineTo(0f, h * 0.58f)
            lineTo(w * 0.45f, h * 0.58f)
            lineTo(w * 0.35f, h)
            lineTo(w, h * 0.40f)
            lineTo(w * 0.55f, h * 0.40f)
            close()
        }
        drawPath(p, color)
    }
}

@Composable
fun SignalBars(bars: Int, modifier: Modifier = Modifier) {
    Row(modifier.height(16.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        for (i in 1..4) {
            Box(
                Modifier
                    .width(4.dp)
                    .height((4 + i * 3).dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (i <= bars) TextHi else Track),
            )
        }
    }
}

/* ───────────── Çizimler ───────────── */

enum class Art { BUD_LEFT, BUD_RIGHT, CASE, OVER_EAR }

private val Porcelain = Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFD3D8E1)))
private val Grille = Color(0xFF2B2F39)
private val Shadow = Color(0x55000000)

@Composable
fun PodArt(art: Art, pro: Boolean, modifier: Modifier = Modifier, led: Color = Mint) {
    Canvas(modifier) {
        when (art) {
            Art.BUD_LEFT -> drawBud(mirror = false, pro = pro)
            Art.BUD_RIGHT -> drawBud(mirror = true, pro = pro)
            Art.CASE -> drawCase(pro, led)
            Art.OVER_EAR -> drawOverEar()
        }
    }
}

private fun DrawScope.drawBud(mirror: Boolean, pro: Boolean) {
    val w = size.width
    val h = size.height
    scale(if (mirror) -1f else 1f, 1f, pivot = center) {
        drawOval(Shadow, Offset(w * 0.30f, h * 0.88f), Size(w * 0.46f, h * 0.08f))
        if (pro) {
            drawOval(Color(0xFFBCC2CC), Offset(w * 0.12f, h * 0.20f), Size(w * 0.24f, h * 0.28f))
            drawOval(Porcelain, Offset(w * 0.20f, h * 0.12f), Size(w * 0.54f, h * 0.44f))
            drawRoundRect(
                Porcelain, Offset(w * 0.50f, h * 0.38f), Size(w * 0.19f, h * 0.46f),
                CornerRadius(w * 0.095f),
            )
            drawCircle(Grille, w * 0.035f, Offset(w * 0.47f, h * 0.27f))
            drawRoundRect(
                Color(0x33000000), Offset(w * 0.565f, h * 0.55f), Size(w * 0.06f, h * 0.14f),
                CornerRadius(w * 0.03f),
            )
        } else {
            drawOval(Porcelain, Offset(w * 0.20f, h * 0.06f), Size(w * 0.50f, h * 0.40f))
            drawOval(Grille, Offset(w * 0.25f, h * 0.17f), Size(w * 0.15f, h * 0.15f))
            drawRoundRect(
                Porcelain, Offset(w * 0.48f, h * 0.30f), Size(w * 0.18f, h * 0.58f),
                CornerRadius(w * 0.09f),
            )
            drawCircle(Grille.copy(alpha = 0.5f), w * 0.022f, Offset(w * 0.57f, h * 0.82f))
        }
    }
}

private fun DrawScope.drawCase(pro: Boolean, led: Color) {
    val w = size.width
    val h = size.height
    val cw = w * 0.84f
    val ch = if (pro) h * 0.64f else h * 0.74f
    val left = (w - cw) / 2
    val top = (h - ch) / 2
    drawOval(Shadow, Offset(left + cw * 0.1f, top + ch * 0.94f), Size(cw * 0.8f, h * 0.08f))
    drawRoundRect(Porcelain, Offset(left, top), Size(cw, ch), CornerRadius(cw * 0.30f))
    val seam = top + ch * 0.34f
    drawLine(Color(0x2E000000), Offset(left + cw * 0.015f, seam), Offset(left + cw * 0.985f, seam), w * 0.012f)
    val ledCenter = Offset(w / 2, top + ch * 0.62f)
    drawCircle(led.copy(alpha = 0.30f), w * 0.07f, ledCenter)
    drawCircle(led, w * 0.03f, ledCenter)
}

private fun DrawScope.drawOverEar() {
    val w = size.width
    val h = size.height
    drawArc(
        Porcelain, 180f, 180f, false, Offset(w * 0.20f, h * 0.08f), Size(w * 0.60f, h * 0.70f),
        style = Stroke(w * 0.075f, cap = StrokeCap.Round),
    )
    for (x in listOf(w * 0.10f, w * 0.66f)) {
        drawRoundRect(Porcelain, Offset(x, h * 0.40f), Size(w * 0.24f, h * 0.44f), CornerRadius(w * 0.11f))
    }
    drawRoundRect(Grille, Offset(w * 0.29f, h * 0.46f), Size(w * 0.06f, h * 0.32f), CornerRadius(w * 0.03f))
    drawRoundRect(Grille, Offset(w * 0.65f, h * 0.46f), Size(w * 0.06f, h * 0.32f), CornerRadius(w * 0.03f))
}
