package app.somedaybox

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.text.format.DateFormat
import app.somedaybox.core.DueText
import java.io.File

/** Everything that lives as long as the app does. */
class SomedayApp : Application() {
    lateinit var store: Store
        private set
    lateinit var recorder: Recorder
        private set
    val prefs: SharedPreferences by lazy { getSharedPreferences("someday", MODE_PRIVATE) }

    override fun onCreate() {
        super.onCreate()
        DueText.use24Hours = DateFormat.is24HourFormat(this)
        Alerts.makeChannels(this)
        store = Store(File(filesDir, "box.json"))
        store.beforeChange = { Alerts.showDue(this, it) }
        store.onChange = {
            Alerts.schedule(this, it)
            UpNextWidget.refresh(this)
        }
        recorder = Recorder(this, store)
    }
}

val Context.someday: SomedayApp get() = applicationContext as SomedayApp
