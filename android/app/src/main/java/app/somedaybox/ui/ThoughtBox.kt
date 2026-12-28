package app.somedaybox.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.somedaybox.R
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.delay

enum class Stage { Shut, Listening, Caught, Cheering, Asking, Missed }

private class Note(val icon: Int, val color: Color, val x: Float, val y: Float, val tilt: Float)
private val notes = listOf(
    Note(R.drawable.ic_call, Color(0xFF8AD4EC), -13f, 41f, -10f), Note(R.drawable.ic_buy, Color(0xFFF6D77A), 14f, 38f, 9f), Note(R.drawable.ic_health, Color(0xFFFF9CC4), -1f, 23f, -4f),
    Note(R.drawable.ic_learn, Color(0xFFCDB0FF), -24f, 17f, -14f), Note(R.drawable.ic_goout, Color(0xFF86E0BD), 24f, 14f, 13f))

/**
 * The box itself: opens up while you talk, catches what you say, shuts when you're done.
 * Drawn on a 100 by 104 grid, from the same measurements as the iPhone app.
 */
@Composable
fun ThoughtBox(stage: Stage, count: Int, level: Float, width: Dp, modifier: Modifier = Modifier) {
    val opened = stage == Stage.Listening || stage == Stage.Asking || stage == Stage.Cheering
    val cheering = stage == Stage.Cheering
    val open by animateFloatAsState(if (opened) 1f else 0f, if (opened) spring(0.6f, 180f) else tween(380, 450), label = "flaps")
    val happy by animateFloatAsState(if (stage == Stage.Caught || cheering) 1f else 0f, tween(250, if (stage == Stage.Caught) 600 else 0), label = "smile")
    val ask by animateFloatAsState(if (stage == Stage.Asking) 1f else 0f, spring(0.55f, 180f), label = "question")
    val loud by animateFloatAsState(level, tween(160), label = "voice")
    val out = remember { List(notes.size) { Animatable(0f) } }
    notes.indices.forEach { i ->
        val up = cheering || stage == Stage.Listening && i < count
        LaunchedEffect(up) {
            delay(i * 70L)
            out[i].animateTo(if (up) 1f else 0f, if (up) spring(0.6f, 160f) else tween(320))
        }
    }
    val t by rememberInfiniteTransition(label = "time").animateFloat(0f, 74f, infiniteRepeatable(tween(74_000, easing = LinearEasing)), label = "time")
    val icons = notes.map { painterResource(it.icon) }
    val check = painterResource(R.drawable.ic_check)
    val text = rememberTextMeasurer()
    val mark = remember { text.measure("?", TextStyle(color = CardBack).merge(display(20))) }

    Canvas(modifier.size(width, width * 1.04f)) {
        val unit = size.width / 100f
        withTransform({ scale(unit, unit, Offset.Zero) }) {
            notes.forEachIndexed { i, n ->
                val o = out[i].value
                if (o < 0.02f) return@forEachIndexed
                val bob = loud * 4 * sin(t * 7 + i * 1.9f)
                withTransform({
                    translate(50 + n.x * o, 80 + (n.y + 4 + bob - 80) * o)
                    rotate(n.tilt * o * (1 + loud * 0.4f * sin(t * 5 + i)), Offset.Zero)
                    scale(0.55f + 0.45f * o, 0.55f + 0.45f * o, Offset.Zero)
                }) {
                    block(-11f, -11f, 22f, 22f, 7f, n.color)
                    // Drawn at its real size and shrunk back, or it would come out blurry.
                    withTransform({ translate(-7f, -7f); scale(1 / unit, 1 / unit, Offset.Zero) }) { with(if (cheering) check else icons[i]) { draw(Size(14 * unit, 14 * unit), colorFilter = ColorFilter.tint(CardBack)) } }
                }
            }
            if (ask > 0.02f) withTransform({
                translate(50f, 80 - 52 * ask)
                rotate(-30 + 38 * ask, Offset.Zero)
                scale(0.4f + 0.6f * ask, 0.4f + 0.6f * ask, Offset.Zero)
            }) {
                block(-17f, -17f, 34f, 34f, 11f, Color(0xFFF6D77A))
                val s = 26f / mark.size.height
                withTransform({ scale(s, s, Offset.Zero) }) { drawText(mark, topLeft = Offset(-mark.size.width / 2f, -mark.size.height / 2f)) }
            }
            rotate(-122 * open, Offset(15.5f, 56f)) { block(15.5f, 51.5f, 35f, 9f, 4f, Color(0xFFF3D3FF)) }
            rotate(122 * open, Offset(84.5f, 56f)) { block(49.5f, 51.5f, 35f, 9f, 4f, Color(0xFFF3D3FF)) }
            drawRoundRect(Brush.verticalGradient(listOf(Lavender, Color(0xFFB58CFF)), 56f, 102f), Offset(17f, 56f), Size(66f, 46f), CornerRadius(12f))
            face(open.coerceIn(0f, 1f), happy, loud, t, stage == Stage.Missed)
        }
    }
}

private fun DrawScope.block(x: Float, y: Float, w: Float, h: Float, r: Float, color: Color, alpha: Float = 1f) =
    drawRoundRect(color, Offset(x, y), Size(w, h), CornerRadius(r), alpha = alpha)

private fun DrawScope.face(open: Float, happy: Float, loud: Float, t: Float, missed: Boolean) {
    val blink = if (missed) 0.28f else if (t % 3.7f < 0.13f) 0.15f else 1f
    val line = Stroke(3f, cap = StrokeCap.Round)
    fun curve(x: Float, y: Float, half: Float, lift: Float, alpha: Float) =
        drawPath(Path().apply { moveTo(x - half, y); quadraticTo(x, y + lift, x + half, y) }, CardBack, alpha, line)
    for (k in listOf(-1, 1)) {
        val x = 50f + 12 * k
        block(x - 3, 75 - 3 * open - 4.5f * blink, 6f, 9 * blink, 3f, CardBack, 1 - happy)
        curve(x, 76.5f, 5f, -10f, happy)
        drawOval(Color(0xFFFF8FC0), Offset(50f + 21 * k - 4.5f, 79.5f), Size(9f, 5f))
    }
    val talk = open * (1 - happy)
    val mouth = 2 + loud * 3 * abs(sin(t * 9))
    drawOval(CardBack, Offset(46f, 85 - mouth), Size(8f, mouth * 2), talk)
    curve(50f, 81.5f, 6f, 10f, if (missed) 0f else 1 - talk)
}
