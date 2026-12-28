package app.somedaybox.ui

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.somedaybox.R
import app.somedaybox.Store
import app.somedaybox.core.DueText
import app.somedaybox.core.Question
import app.somedaybox.core.WhenParser
import java.time.LocalDateTime
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun WideButton(text: String, modifier: Modifier = Modifier, main: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Box(modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.4f).clip(RoundedCornerShape(20.dp)).background(if (main) colors.record else colors.accent.copy(alpha = 0.14f))
        .clickable(enabled, role = Role.Button, onClick = onClick).heightIn(min = 54.dp).padding(horizontal = 12.dp, vertical = 8.dp), Alignment.Center) {
        Text(text, color = if (main) OnRecord else colors.ink, fontWeight = FontWeight.Bold, fontSize = 16.sp, textAlign = TextAlign.Center)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) =
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = colors.paper, contentColor = colors.ink, content = content)

/** Yes or no before something that can't be undone. */
@Composable
fun Sure(title: String, text: String, yes: String, other: Pair<String, () -> Unit>? = null, onYes: () -> Unit, onClose: () -> Unit) = AlertDialog(
    onDismissRequest = onClose, title = { Text(title, style = display(22)) }, text = { Text(text) }, containerColor = colors.card,
    confirmButton = {
        Column(horizontalAlignment = Alignment.End) {
            TextButton({ onClose(); onYes() }) { Text(yes, color = colors.late, fontWeight = FontWeight.Bold) }
            if (other != null) TextButton({ onClose(); other.second() }) { Text(other.first) }
            TextButton(onClose) { Text("Cancel") }
        }
    })

class DuePreset(val name: String, val date: LocalDateTime) {
    /** "Next week, Jan 4", so it's clear which day is being picked. */
    val label get() = if (name == "Today" || name == "Tomorrow") name else "$name, ${DueText.monthDay(date)}"
    companion object {
        val all: List<DuePreset> get() = WhenParser(LocalDateTime.now()).let { p ->
            listOf("Today" to "today", "Tomorrow" to "tomorrow", "This weekend" to "this weekend", "Next week" to "next week", "End of month" to "end of the month").mapNotNull { (name, words) -> p.parse(words)?.let { DuePreset(name, it.date) } }
        }
    }
}

@Composable
fun DueMenu(open: Boolean, onClose: () -> Unit, pick: (LocalDateTime?) -> Unit) = DropdownMenu(open, onClose, containerColor = colors.card) {
    if (open) for (p in DuePreset.all) DropdownMenuItem({ Text(p.label) }, { onClose(); pick(p.date) })
    DropdownMenuItem({ Text("No date") }, { onClose(); pick(null) })
}

/** Asked only when a note could be read two ways. */
@Composable
fun QuestionCard(question: Question, store: Store, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().background(Lavender, RoundedCornerShape(20.dp)).padding(16.dp), Arrangement.spacedBy(12.dp)) {
        Text(question.text, color = OnRecord, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            question.choices.forEachIndexed { n, c ->
                Box(Modifier.weight(1f).clip(CircleShape).background(OnRecord.copy(alpha = 0.12f)).clickable(role = Role.Button) { store.answer(question.id, n) }.heightIn(min = 48.dp).padding(horizontal = 8.dp), Alignment.Center) {
                    Text(c.label, color = OnRecord, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, textAlign = TextAlign.Center, maxLines = 2)
                }
            }
        }
    }
}

/** Today's progress, filling as things get done. */
@Composable
fun DayRing(done: Int, left: Int) {
    val part by animateFloatAsState(if (done + left == 0) 0f else done.toFloat() / (done + left), spring(0.75f, 120f), label = "ring")
    val c = colors
    Box(Modifier.size(56.dp).clearAndSetSemantics { contentDescription = "$done done today, $left left" }, Alignment.Center) {
        Canvas(Modifier.size(50.dp)) {
            val line = Stroke(7.dp.toPx(), cap = StrokeCap.Round)
            drawCircle(c.accent.copy(alpha = 0.18f), style = line)
            if (part > 0) drawArc(Brush.sweepGradient(listOf(c.record, c.accent, c.record)), -90f, 360 * part, false, style = line)
        }
        if (left == 0 && done > 0) Icon(R.drawable.ic_check, colors.ink, 22.dp) else Text("$left", style = display(18))
    }
}

/** A soft glow behind the mic, so the main button feels awake. */
@Composable
fun Breathing(modifier: Modifier = Modifier) {
    val big by rememberInfiniteTransition(label = "breath").animateFloat(1f, 1.24f, infiniteRepeatable(tween(2200), RepeatMode.Reverse), label = "breath")
    Box(modifier.scale(big).background(colors.record.copy(alpha = 0.28f), CircleShape))
}

/** Slow moving colour that swells with the voice. */
@Composable
fun VoiceBackground(level: Float, modifier: Modifier = Modifier) {
    val t by rememberInfiniteTransition(label = "drift").animateFloat(0f, 6.2832f, infiniteRepeatable(tween(12_000, easing = androidx.compose.animation.core.LinearEasing)), label = "drift")
    val swell by animateFloatAsState(level, tween(250), label = "swell")
    Canvas(modifier) {
        drawRect(Brush.verticalGradient(listOf(Color(0xFF2A0B24), Color(0xFF3A1130), Color(0xFF5C1D47))))
        fun glow(x: Float, y: Float, r: Float, color: Color) {
            val at = Offset(size.width * x, size.height * y)
            val radius = size.height * r
            drawRect(Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), at, radius))
        }
        glow(0.2f + 0.15f * sin(t), 0.98f, 0.45f + 0.15f * swell, Color(0xCC8E2B2A))
        glow(0.85f + 0.1f * cos(t), 0.8f + 0.05f * sin(t), 0.4f + 0.12f * swell, Color(0xB37A1F5F))
        glow(0.5f + 0.25f * cos(t), 0.1f, 0.35f, Color(0x992B1240))
    }
}
