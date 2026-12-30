/**
 * Reading articles aloud with the phone's text-to-speech engine, a sentence or so at a time.
 */
package app.vela.launcher.util

import app.vela.launcher.R
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** One piece of an article to read out, and the article block it came from (-1 for its title). */
data class Passage(val block: Int, val text: String)

/**
 * Reads an article aloud with the system's default text-to-speech engine (the one chosen in
 * Settings › Accessibility › Text-to-speech output), the way Loom's FeedSpeaker does.
 *
 * The article is spoken a passage at a time, so reading can pause and pick up again at the same
 * paragraph, and the reader can follow along ([block]). Three details make the difference between
 * speaking and silence:
 * - long passages are cut into sentence-sized chunks, because one long utterance exceeds the
 *   engine's input limit and is rejected outright;
 * - no language is forced, so the engine's own default voice is used instead of failing when that
 *   voice has no data for the phone's locale;
 * - the first utterance is watched, so an engine that accepts text but never starts reading says
 *   so instead of leaving the button stuck on "Pause".
 *
 * Music and other sound pause while it reads and go on afterwards. When something else needs the sound,
 * a call for instance, reading pauses, and goes on by itself if that was only for a while.
 */
class Speaker(context: Context) {

    /** Whether it is speaking right now: false while paused, and before and after an article. */
    var speaking by mutableStateOf(false)
        private set

    /** Whether an article is under way, speaking or paused. */
    var started by mutableStateOf(false)
        private set

    /** The article block being read, -1 for the title. */
    var block by mutableIntStateOf(-1)
        private set

    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var engine: TextToSpeech? = null
    private var ready = false
    private var passages: List<Passage> = emptyList()

    /** The passage being read, or to read next. */
    private var next = 0
    private var heard = false

    /** True while another app has the sound for a while, and reading goes on when it is done. */
    private var interrupted = false

    private val audio = appContext.getSystemService(AudioManager::class.java)
    private val voice = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(voice)
        .setOnAudioFocusChangeListener(::onFocusChange, main)
        .build()

    private val watchdog = Runnable {
        if (speaking && !heard) {
            stop()
            tell(R.string.tts_not_started)
        }
    }

    /** Reads [text] from the start, for a story without blocks to follow. */
    fun speak(text: String) = start(listOf(Passage(-1, text)))

    /** Reads an article's [passages] from the start. */
    fun start(passages: List<Passage>) {
        stop()
        this.passages = passages.flatMap { passage -> chunksOf(passage.text).map { Passage(passage.block, it) } }
        if (this.passages.isEmpty()) return
        block = this.passages.first().block
        started = true
        if (takeSound()) speakFromNext()
    }

    /** Falls silent, keeping its place. */
    fun pause() {
        if (!speaking) return
        interrupted = false
        fallSilent()
        audio.abandonAudioFocusRequest(focus)
    }

    private fun fallSilent() {
        speaking = false
        main.removeCallbacks(watchdog)
        engine?.stop()
    }

    /** Asks for the sound, so other apps pause theirs. Without it nothing is read: a call has it, say. */
    private fun takeSound(): Boolean {
        interrupted = false
        speaking = audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        if (!speaking) tell(R.string.tts_sound_taken)
        return speaking
    }

    private fun onFocusChange(change: Int) {
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                interrupted = false
                if (speaking) fallSilent()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> if (speaking) {
                interrupted = true
                fallSilent()
            }
            AudioManager.AUDIOFOCUS_GAIN -> if (interrupted) {
                interrupted = false
                speaking = true
                readOn()
            }
            // Something short, like a notification's sound, can play over the reading.
            else -> Unit
        }
    }

    /** Reads on from the start of the paragraph it was paused in. */
    fun resume() {
        if (!started || speaking) return
        if (takeSound()) readOn()
    }

    private fun readOn() {
        // Long paragraphs are read in several chunks; go back to this one's first.
        while (next > 0 && passages[next - 1].block == passages[next].block) next--
        speakFromNext()
    }

    /** Falls silent and forgets the article. */
    fun stop() {
        interrupted = false
        fallSilent()
        audio.abandonAudioFocusRequest(focus)
        started = false
        passages = emptyList()
        next = 0
        block = -1
    }

    /** Stops, and lets the engine go. */
    fun shutdown() {
        stop()
        engine?.shutdown()
        engine = null
        ready = false
    }

    private fun ensureEngine() {
        if (engine != null) return
        // No engine package given: the system default, as Loom asks for.
        engine = TextToSpeech(appContext) { status ->
            main.post {
                if (status != TextToSpeech.SUCCESS) {
                    shutdown()
                    tell(R.string.tts_missing)
                    runCatching {
                        appContext.startActivity(
                            Intent("com.android.settings.TTS_SETTINGS")
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                    return@post
                }
                ready = true
                engine?.setAudioAttributes(voice)
                engine?.setOnUtteranceProgressListener(progress)
                if (speaking) speakFromNext()
            }
        }
    }

    /**
     * Queues everything from [next] on, flushing the queue for the first. Waits for the engine if it
     * isn't up yet, which then calls this again. An utterance's id is its passage's index.
     */
    private fun speakFromNext() {
        val engine = engine?.takeIf { ready } ?: return ensureEngine()
        engine.stop()
        heard = false
        main.removeCallbacks(watchdog)
        main.postDelayed(watchdog, SILENCE_MS)
        for (index in next until passages.size) {
            val mode = if (index == next) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val result = engine.speak(passages[index].text, mode, Bundle(), index.toString())
            if (result == TextToSpeech.ERROR) {
                if (index == next) {
                    stop()
                    tell(R.string.tts_rejected)
                }
                return
            }
        }
    }

    private fun tell(message: Int) {
        Toast.makeText(appContext, appContext.getString(message), Toast.LENGTH_LONG).show()
    }

    private val progress = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {
            val index = utteranceId?.toIntOrNull() ?: return
            main.post {
                heard = true
                if (speaking && index in passages.indices) {
                    next = index
                    block = passages[index].block
                }
            }
        }

        override fun onDone(utteranceId: String?) {
            val index = utteranceId?.toIntOrNull() ?: return
            main.post { if (speaking && index == passages.lastIndex) stop() }
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
            main.post { if (speaking) stop() }
        }

        override fun onError(utteranceId: String?, errorCode: Int) {
            main.post { if (speaking) stop() }
        }

        // Interrupted by pause() or stop(): the place is kept or forgotten there.
        override fun onStop(utteranceId: String?, interrupted: Boolean) {}
    }

    private companion object {
        /** Loom's chunk ceiling; comfortably under TextToSpeech's own input limit. */
        const val MAX = 1500
        const val SILENCE_MS = 10_000L

        /** Whitespace-normalised text, cut at sentence ends and then at spaces. */
        fun chunksOf(raw: String): List<String> {
            val text = raw.replace(Regex("\\s+"), " ").trim()
            if (text.isEmpty()) return emptyList()
            val out = ArrayList<String>()
            var rest = text
            while (rest.length > MAX) {
                val window = rest.substring(0, MAX)
                var cut = maxOf(
                    window.lastIndexOf(". "),
                    window.lastIndexOf("? "),
                    window.lastIndexOf("! "),
                )
                if (cut < MAX / 3) cut = window.lastIndexOf(' ')
                if (cut <= 0) cut = MAX - 1
                out += rest.substring(0, cut + 1).trim()
                rest = rest.substring(cut + 1)
            }
            if (rest.isNotBlank()) out += rest.trim()
            return out
        }
    }
}
