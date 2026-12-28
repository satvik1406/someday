package app.somedaybox

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import app.somedaybox.core.Question
import app.somedaybox.core.Transcript
import java.util.Locale

/**
 * Listens with the phone's own speech recognition and hands the words to the store.
 * Prefers the kind that runs on the phone. Audio is never saved by this app.
 */
class Recorder(private val context: Context, private val store: Store) {
    enum class Phase { Idle, Listening, Saving }

    /** What the card over the lock screen shows once recording stops. */
    sealed interface Result {
        data class Line(val text: String, val ticked: Int) : Result
        data class Ask(val question: Question) : Result
        data class Failed(val text: String) : Result
    }

    var phase by mutableStateOf(Phase.Idle)
        private set
    var text by mutableStateOf("")
        private set
    /** Loudness from 0 to 1, for the animation. */
    var level by mutableFloatStateOf(0f)
        private set
    var startedAt by mutableLongStateOf(0L)
        private set
    var result by mutableStateOf<Result?>(null)
    /** Set after recording in the app, so the screen can show what was found. */
    var captured by mutableStateOf<String?>(null)
    var error by mutableStateOf<String?>(null)

    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var transcript = Transcript()
    private var inApp = false
    private var session = 0
    private var onPhone = false
    /** English for speech on the phone itself, such as "en-US". Null until it's known to be there. */
    var phoneLanguage by mutableStateOf(context.someday.prefs.getString("phoneLanguage", null))
        private set
    /** This phone could understand speech by itself, but English has to be downloaded first. */
    var canDownload by mutableStateOf(false)
        private set
    private var troubles = 0
    private var silences = 0
    private var heardAt = 0L
    private var pretending = false

    val canListen: Boolean get() = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    /** Android 12 has this too, but no way to ask whether English is installed. */
    private val hasOnPhone: Boolean get() = Build.VERSION.SDK_INT >= 33 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
    val usesPhoneOnly: Boolean get() = hasOnPhone && !phoneLanguage.isNullOrEmpty()

    fun start(inApp: Boolean) {
        if (phase != Phase.Idle) return
        reset(inApp)
        if (!canListen) return fail("Someday needs the microphone. Open the app to allow it.")
        if (!usesPhoneOnly && !SpeechRecognizer.isRecognitionAvailable(context)) {
            return fail("This phone has no speech recognition. Install Speech Recognition & Synthesis from Google, then try again.")
        }
        phase = Phase.Listening
        connect()
        listen()
        val mine = session
        main.postDelayed({ if (session == mine) finish() }, 180_000)
    }

    /** Looks at what the phone can do. Called when the app opens, never in the middle of recording. */
    fun checkSpeech(offerDownload: Boolean = false) {
        if (Build.VERSION.SDK_INT < 33 || !hasOnPhone || phase != Phase.Idle) return
        val checker = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        val done = { main.post { runCatching { checker.destroy() } } }
        runCatching {
            checker.checkRecognitionSupport(request, context.mainExecutor, object : RecognitionSupportCallback {
                override fun onSupportResult(support: RecognitionSupport) {
                    fun english(all: List<String>) = all.firstOrNull { it.equals(wanted, true) } ?: all.firstOrNull { it.startsWith("en", true) }
                    remember(english(support.installedOnDeviceLanguages))
                    canDownload = phoneLanguage == null && english(support.supportedOnDeviceLanguages) != null
                    if (offerDownload && canDownload) download()
                    done()
                }
                override fun onError(error: Int) { remember(null); done() }
            })
        }.onFailure { done() }
    }

    /** Android shows its own window for this, so only call it while the app is open. */
    fun download() {
        if (!hasOnPhone || Build.VERSION.SDK_INT < 33) return
        val r = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        runCatching { r.triggerModelDownload(request) }
        main.postDelayed({ runCatching { r.destroy() } }, 5000)
    }

    private fun remember(language: String?) {
        phoneLanguage = language
        context.someday.prefs.edit { putString("phoneLanguage", language) }
    }

    private val wanted: String get() = Locale.getDefault().let { if (it.language == "en" && it.country.isNotEmpty()) it.toLanguageTag() else "en-US" }

    private fun reset(inApp: Boolean) {
        this.inApp = inApp
        session++
        transcript = Transcript()
        text = ""
        level = 0f
        result = null
        captured = null
        error = null
        troubles = 0
        silences = 0
        pretending = false
        startedAt = SystemClock.elapsedRealtime()
    }

    private fun connect() {
        recognizer?.destroy()
        onPhone = usesPhoneOnly
        recognizer = (if (onPhone && Build.VERSION.SDK_INT >= 33) SpeechRecognizer.createOnDeviceSpeechRecognizer(context) else SpeechRecognizer.createSpeechRecognizer(context))
        listener = Listener(session).also { recognizer?.setRecognitionListener(it) }
    }

    private val request: Intent get() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (onPhone) phoneLanguage ?: wanted else wanted)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        // Google's own service fails or hears nothing when asked this, so only the on-phone one is.
        if (onPhone) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        // Not every phone listens to these, so stopping early is handled below too.
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 8000L)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 8000L)
        if (Build.VERSION.SDK_INT >= 33) putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY)
    }

    private var listener: Listener? = null
    private var answered = false

    private fun listen() {
        heardAt = SystemClock.elapsedRealtime()
        answered = false
        val asked = heardAt
        val waiting = listener
        // Some phones never answer when their speech service is missing.
        main.postDelayed({ if (!answered && heardAt == asked && phase == Phase.Listening) waiting?.onError(SpeechRecognizer.ERROR_CLIENT) }, 3000)
        try { recognizer?.startListening(request) } catch (e: SecurityException) { stop(); fail("Someday isn't allowed to use this phone's speech recognition.") }
    }

    /** Android stops at every pause. Keep going until Done is pressed. */
    private fun again(after: Long = 0) {
        val mine = session
        main.postDelayed({ if (session == mine && phase == Phase.Listening) listen() }, after)
    }

    private inner class Listener(private val mine: Int) : RecognitionListener {
        private fun words(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().trim()
        private val current get() = mine == session && phase != Phase.Idle

        override fun onPartialResults(partial: Bundle?) {
            val w = words(partial)
            if (!current || w.isEmpty()) return
            troubles = 0
            silences = 0
            transcript.receive(w)
            text = transcript.text
        }
        override fun onResults(results: Bundle?) {
            if (!current) return
            val w = words(results)
            if (w.isEmpty()) silences++ else { silences = 0; troubles = 0; transcript.receive(w) }
            transcript.commit()
            text = transcript.text
            if (phase == Phase.Saving) save() else if (silences >= 3) finish() else again()
        }
        override fun onError(code: Int) {
            if (!current) return
            answered = true
            transcript.commit()
            if (phase == Phase.Saving) return save()
            val quick = SystemClock.elapsedRealtime() - heardAt < 400
            when (code) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                    if (++silences >= 3 && !quick || ++troubles > 8) finish() else again(if (quick) 300 else 0)
                }
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> { stop(); fail("Allow the microphone for Someday in Settings, then try again.") }
                12, 13 -> if (onPhone) { // no English on the phone yet
                    remember(null)
                    if (SpeechRecognizer.isRecognitionAvailable(context)) { connect(); again(100) } else noEnglish()
                } else noEnglish()
                else -> if (++troubles <= 3) { connect(); again(300) }
                    else if (text.isNotEmpty()) finish()
                    else {
                        stop()
                        fail(if (code == SpeechRecognizer.ERROR_NETWORK || code == SpeechRecognizer.ERROR_NETWORK_TIMEOUT) "This phone needs the internet to understand speech. Check your connection, or type it instead."
                            else "Your phone's speech service isn't answering (error $code). Updating the Google app may help. You can type it instead.")
                    }
            }
        }
        override fun onRmsChanged(decibels: Float) { if (current) level = ((decibels + 2) / 12).coerceIn(0f, 1f) }
        override fun onReadyForSpeech(params: Bundle?) { if (mine == session) answered = true }
        override fun onBeginningOfSpeech() {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() { if (current) level = 0f }
        override fun onEvent(type: Int, params: Bundle?) {}
    }

    private fun noEnglish() {
        stop()
        if (inApp) download()
        fail(if (hasOnPhone && Build.VERSION.SDK_INT >= 33) "English speech isn't on this phone yet. ${if (inApp) "Let it download" else "Open Someday to download it"}, then try again in a few minutes."
            else "This phone's speech recognition doesn't have English. Add it in the phone's Settings, under Google or Speech, then try again.")
    }

    /** Done was pressed. Waits a moment for the last words. */
    fun finish() {
        if (phase != Phase.Listening) return
        phase = Phase.Saving
        level = 0f
        if (pretending) return save()
        runCatching { recognizer?.stopListening() }
        val mine = session
        main.postDelayed({ if (session == mine) save() }, 1800)
    }

    fun cancel() {
        if (phase == Phase.Idle) return
        stop()
    }

    private fun stop() {
        session++ // ignore late results
        level = 0f
        phase = Phase.Idle
        recognizer?.let { r -> runCatching { r.cancel() }; r.destroy() }
        recognizer = null
    }

    private fun fail(message: String) {
        if (inApp) error = message else result = Result.Failed(message)
    }

    private fun save() {
        if (phase != Phase.Saving) return
        text = transcript.text
        stop()
        // Saved before anything clever happens, so a thought is never lost.
        val id = store.add(text) ?: return fail("I didn't catch anything. Try again?")
        val heard = store.obey(id)
        val left = store.item(id) != null // new tasks still to sort
        store.sortPending()
        if (inApp) { if (left) captured = id; return }
        val question = store.box.question(id)
        result = when {
            heard != null && heard.line.isNotEmpty() -> Result.Line(heard.line, heard.ticked)
            question != null -> Result.Ask(question)
            else -> {
                val found = store.box.items.filter { it.capture == id && it.doneAt == null }
                Result.Line(if (found.size > 1) "Got ${found.size} things" else "Got it", 0)
            }
        }
        lastNote = id
    }

    private var lastNote: String? = null

    /** The card has shown its line for long enough. Returns false when there's nothing more to ask. */
    fun nextQuestion(): Boolean {
        val q = lastNote?.let { store.box.question(it) }
        result = q?.let { Result.Ask(it) }
        return q != null
    }

    fun answer(question: Question, choice: Int) {
        if (store.box.question(question.id) == null) return // a second tap
        val ticked = store.answer(question.id, choice)
        result = Result.Line(if (ticked > 0) "Ticked off" else "All set", ticked)
    }

    /** Debug builds only: acts as if these words were heard. */
    fun pretend(words: String, inApp: Boolean) {
        if (!BuildConfig.DEBUG) return
        stop()
        reset(inApp)
        pretending = true
        phase = Phase.Listening
        transcript.receive(words)
        text = words
        level = 0.6f
    }
}
