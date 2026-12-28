package app.somedaybox

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import app.somedaybox.ui.HomeScreen
import app.somedaybox.ui.Look
import app.somedaybox.ui.Page
import app.somedaybox.ui.SomedayTheme

class MainActivity : ComponentActivity() {
    var page by mutableStateOf<Page?>(null)
    var look by mutableStateOf(Look.Automatic)
        private set
    private val microphone = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) someday.recorder.start(true) else someday.recorder.error = "Allow the microphone in Settings > Apps > Someday > Permissions, then try again."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        look = Look.entries.firstOrNull { it.name == someday.prefs.getString("look", null) } ?: Look.Automatic
        if (savedInstanceState == null) { if (!someday.prefs.getBoolean("welcomed", false)) page = Page.Welcome; read(intent) }
        setContent {
            val dark = when (look) { Look.Automatic -> isSystemInDarkTheme(); Look.Light -> false; Look.Dark -> true }
            val recording = someday.recorder.phase != Recorder.Phase.Idle
            LaunchedEffect(dark || recording) {
                val clear = android.graphics.Color.TRANSPARENT
                val bars = if (dark || recording) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, 0x33000000)
                enableEdgeToEdge(bars, bars)
            }
            SomedayTheme(look) { HomeScreen(this) }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); read(intent) }

    override fun onResume() {
        super.onResume()
        app.somedaybox.core.DueText.use24Hours = android.text.format.DateFormat.is24HourFormat(this)
        someday.store.refresh()
        Alerts.showMic(this)
        if (someday.recorder.canListen) someday.recorder.checkSpeech()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && someday.recorder.phase == Recorder.Phase.Listening) someday.recorder.finish() // keep what was said
    }

    private fun read(intent: Intent) {
        intent.getStringExtra("item")?.let { if (someday.store.item(it) != null) page = Page.One(it) }
        if (BuildConfig.DEBUG) Demo.run(this, intent)
    }

    fun record() {
        if (someday.recorder.canListen) someday.recorder.start(true) else microphone.launch(Manifest.permission.RECORD_AUDIO)
    }

    fun choose(look: Look) { this.look = look; someday.prefs.edit { putString("look", look.name) } }

    companion object {
        fun open(context: Context, item: String?): Intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP).apply { if (item != null) putExtra("item", item) }
    }
}
