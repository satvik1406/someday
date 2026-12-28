package app.somedaybox

import android.Manifest
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import app.somedaybox.ui.RecordingCard
import app.somedaybox.ui.SomedayTheme
import kotlinx.coroutines.delay

/** The recording card. Shows over the lock screen, listens, and leaves by itself. */
class RecordActivity : ComponentActivity() {
    private val recorder get() = someday.recorder
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { recorder.start(false) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(0)
        enableEdgeToEdge(bars, bars)
        @Suppress("DEPRECATION")
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (savedInstanceState == null) begin(intent)
        setContent {
            SomedayTheme {
                val here = remember { Animatable(0f) }
                LaunchedEffect(Unit) { here.animateTo(1f, spring(0.75f, 300f)) }
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).safeDrawingPadding().padding(12.dp), Alignment.BottomCenter) {
                    Box(Modifier.widthIn(max = 480.dp).padding(bottom = 72.dp).graphicsLayer { translationY = (1 - here.value) * 160.dp.toPx(); alpha = here.value.coerceIn(0f, 1f) }) {
                        RecordingCard(recorder, ::openApp)
                    }
                }
                BackHandler { recorder.cancel(); close() }
                val phase = recorder.phase
                val result = recorder.result
                LaunchedEffect(phase, result) {
                    if (phase != Recorder.Phase.Idle) return@LaunchedEffect
                    when (result) {
                        null -> { delay(400); close() } // cancelled
                        is Recorder.Result.Line -> { delay(if (result.text.length > 24) 3000 else 2200); if (!recorder.nextQuestion()) close() }
                        else -> {} // stays until it's answered or dismissed
                    }
                }
                // Listening only makes sense while the card can be seen.
                val focused = LocalWindowInfo.current.isWindowFocused
                LaunchedEffect(focused) { seen = seen || focused }
            }
        }
    }

    private var seen = false

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (recorder.phase == Recorder.Phase.Idle) begin(intent)
    }

    private fun begin(intent: Intent) {
        val words = intent.getStringExtra("pretend")
        when {
            BuildConfig.DEBUG && words != null -> recorder.pretend(words, false)
            recorder.canListen -> recorder.start(false)
            else -> permission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    override fun onStop() {
        super.onStop()
        // Screen turned off or another app opened: keep what was said.
        if (seen && !isChangingConfigurations && recorder.phase == Recorder.Phase.Listening) {
            if (recorder.text.isEmpty()) recorder.cancel() else recorder.finish()
        }
    }

    /** Asks for the PIN first if the phone is locked. */
    private fun openApp() {
        val open = { startActivity(MainActivity.open(this, null)); close() }
        val lock = getSystemService(KeyguardManager::class.java)
        if (!lock.isKeyguardLocked) return open()
        lock.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() = open()
        })
    }

    private fun close() { recorder.result = null; finishAndRemoveTask() }

    companion object {
        fun intent(context: Context): Intent = Intent(context, RecordActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
