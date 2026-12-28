package app.somedaybox.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.somedaybox.R
import app.somedaybox.Recorder
import kotlinx.coroutines.delay

/** Fills the app while listening. */
@Composable
fun RecordingView(recorder: Recorder, modifier: Modifier = Modifier) {
    var now by remember { mutableLongStateOf(android.os.SystemClock.elapsedRealtime()) }
    LaunchedEffect(Unit) { while (true) { now = android.os.SystemClock.elapsedRealtime(); delay(250) } }
    Box(modifier.fillMaxSize().pointerInput(Unit) {}) { // taps don't reach the list behind
        VoiceBackground(recorder.level, Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp), Arrangement.spacedBy(20.dp), Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Text(if (recorder.phase == Recorder.Phase.Saving) "Saving" else "Listening", color = Color.White, fontWeight = FontWeight.SemiBold)
                val seconds = ((now - recorder.startedAt) / 1000).coerceAtLeast(0)
                Text("%d:%02d".format(seconds / 60, seconds % 60), color = Color.White, fontWeight = FontWeight.SemiBold)
            }
            val scroll = rememberScrollState()
            LaunchedEffect(recorder.text) { scroll.animateScrollTo(scroll.maxValue) }
            Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll)) {
                Text(recorder.text.ifEmpty { "Just talk. Say what you need to do, or what you've done." }, color = Color.White.copy(alpha = if (recorder.text.isEmpty()) 0.75f else 1f), style = display(32))
            }
            Waveform(recorder.level)
            val push by animateFloatAsState(recorder.level, tween(120), label = "push")
            Box(Modifier.height(180.dp), Alignment.Center) {
                Box(Modifier.size(108.dp).scale(1 + push * 0.62f).background(Color(0x40FF5A2E), CircleShape))
                Box(Modifier.size(108.dp).scale(1 + push * 0.32f).background(Color(0x66FF5A2E), CircleShape))
                Box(Modifier.size(108.dp).clip(CircleShape).background(Color(0xFFFF5A2E)).clickable(role = Role.Button) { recorder.finish() }.semantics { contentDescription = "Done" }, Alignment.Center) {
                    Icon(R.drawable.ic_check, OnRecord, 48.dp)
                }
            }
            Text("Tap when you're done", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            Box(Modifier.clip(CircleShape).clickable(role = Role.Button) { recorder.cancel() }.heightIn(min = 48.dp).padding(horizontal = 24.dp), Alignment.Center) { Text("Cancel", color = Color.White, fontWeight = FontWeight.SemiBold) }
        }
    }
}

/** The last couple of seconds of sound. */
@Composable
private fun Waveform(level: Float) {
    val bars = remember { mutableStateListOf<Float>().apply { repeat(32) { add(0.05f) } } }
    val current by rememberUpdatedState(level)
    LaunchedEffect(Unit) { while (true) { delay(80); bars.removeAt(0); bars.add(maxOf(0.05f, current)) } }
    Canvas(Modifier.fillMaxWidth().height(60.dp)) {
        val step = size.width / bars.size
        bars.forEachIndexed { i, b ->
            val h = 6.dp.toPx() + (size.height - 6.dp.toPx()) * b
            drawRoundRect(Color(0xFFFF6A40), Offset(i * step + step * 0.2f, (size.height - h) / 2), Size(step * 0.6f, h), CornerRadius(step))
        }
    }
}

/** The card over the lock screen. The box stays put while the words beside it change. */
@Composable
fun RecordingCard(recorder: Recorder, onOpenApp: () -> Unit) {
    val result = recorder.result
    val stage = when {
        recorder.phase == Recorder.Phase.Listening -> Stage.Listening
        result is Recorder.Result.Failed -> Stage.Missed
        result is Recorder.Result.Ask -> Stage.Asking
        result is Recorder.Result.Line && result.ticked > 0 -> Stage.Cheering
        else -> Stage.Caught
    }
    Row(Modifier.fillMaxWidth().background(CardBack, RoundedCornerShape(32.dp)).padding(start = 14.dp, end = 18.dp, top = 12.dp, bottom = 16.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        val lift by animateFloatAsState(if (stage == Stage.Listening || stage == Stage.Asking || stage == Stage.Cheering) 0f else -22f, spring(0.65f, 160f), label = "lift")
        ThoughtBox(stage, minOf(5, 1 + recorder.text.split(" ").size / 3), recorder.level, 108.dp, Modifier.offset(y = lift.dp))
        val shown: Any = if (recorder.phase == Recorder.Phase.Listening) recorder.phase else result ?: Recorder.Phase.Saving
        AnimatedContent(shown, Modifier.weight(1f), { (fadeIn(tween(300, 100)) + scaleIn(tween(300, 100), 0.94f)) togetherWith fadeOut(tween(150)) }, Alignment.CenterStart, label = "card") { now ->
            when (now) {
                Recorder.Phase.Listening -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(latest(recorder.text).ifEmpty { "What's on your mind?" }, Modifier.fillMaxWidth(), Color.White, style = display(18), minLines = 2, maxLines = 2)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill(Modifier.size(54.dp), false, { recorder.cancel() }, "Cancel") { Icon(R.drawable.ic_close, Color.White, 24.dp) }
                        Pill(Modifier.weight(1f), true, { recorder.finish() }) { Text("Done", color = CardBack, fontWeight = FontWeight.Bold, fontSize = 17.sp) }
                    }
                }
                is Recorder.Result.Ask -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(now.question.text, color = Color.White, style = display(18), maxLines = 3)
                    val long = now.question.choices.sumOf { it.label.length } > 24
                    val buttons = @Composable { each: Modifier ->
                        now.question.choices.forEachIndexed { n, c ->
                            Pill(each, n == 0, { recorder.answer(now.question, n) }) { Text(c.label, color = if (n == 0) CardBack else Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp, textAlign = TextAlign.Center, maxLines = 2) }
                        }
                    }
                    if (long) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { buttons(Modifier.fillMaxWidth()) }
                    else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { buttons(Modifier.weight(1f)) }
                }
                is Recorder.Result.Failed -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(now.text, color = Color.White, style = display(17))
                    Pill(Modifier.fillMaxWidth(), true, onOpenApp) { Text("Open Someday", color = CardBack, fontWeight = FontWeight.Bold) }
                }
                else -> {
                    val line = (now as? Recorder.Result.Line)?.text ?: if (recorder.text.isEmpty()) "One moment" else "Got it"
                    Text(line, Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, Color.White, style = display(if (line.length > 24) 18 else 23), maxLines = 4)
                }
            }
        }
    }
}

/** The last few whole words, about two lines. */
private fun latest(text: String): String {
    var out = ""
    for (word in text.split(" ").reversed()) {
        if (out.length + word.length > 40) return "\u2026$out"
        out = if (out.isEmpty()) word else "$word $out"
    }
    return out
}

@Composable
private fun Pill(modifier: Modifier, filled: Boolean, onClick: () -> Unit, label: String? = null, content: @Composable () -> Unit) =
    Box(modifier.heightIn(min = 54.dp).clip(CircleShape).background(if (filled) Lavender else Color.White.copy(alpha = 0.14f)).clickable(role = Role.Button, onClick = onClick)
        .semantics { if (label != null) contentDescription = label }.padding(horizontal = 8.dp), Alignment.Center) { content() }
