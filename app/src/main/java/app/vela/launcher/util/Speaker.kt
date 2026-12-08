/**
 * Reading articles aloud with the phone's text-to-speech engine, a sentence or so at a time.
 */
package app.vela.launcher.util

import app.vela.launcher.R
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Reads an article aloud with the system's default text-to-speech engine (the one chosen in
 * Settings › Accessibility › Text-to-speech output), the way Loom's FeedSpeaker does.
 *
 * Three details make the difference between speaking and silence:
 * - the text is queued in sentence-sized chunks, because one long utterance exceeds the engine's
 *   input limit and is rejected outright;
 * - no language is forced, so the engine's own default voice is used instead of failing when that
 *   voice has no data for the phone's locale;
 * - the first utterance is watched, so an engine that accepts text but never starts reading says
 *   so instead of leaving the button stuck on "Stop reading".
 */
class Speaker(context: Context) {

    var speaking by mutableStateOf(false)
        private set

    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var engine: TextToSpeech? = null
    private var ready = false
    private var pending: List<String> = emptyList()
    private var unavailable: (() -> Unit)? = null
    private var heard = false

    private val watchdog = Runnable {
        if (!speaking || heard) return@Runnable
        stop()
        Toast.makeText(
            appContext,
            appContext.getString(R.string.tts_not_started),
            Toast.LENGTH_LONG,
        ).show()
    }

    fun speak(text: String, onUnavailable: () -> Unit = {}) {
        val chunks = chunksOf(text)
        if (chunks.isEmpty()) return
        unavailable = onUnavailable
        main.removeCallbacks(watchdog)
        engine?.stop()
        pending = chunks
        heard = false
        speaking = true
        if (ready) speakPending() else ensureEngine()
    }

    fun stop() {
        main.removeCallbacks(watchdog)
        pending = emptyList()
        speaking = false
        heard = false
        engine?.stop()
    }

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
                    engine?.shutdown()
                    engine = null
                    ready = false
                    speaking = false
                    pending = emptyList()
                    Toast.makeText(
                        appContext,
                        appContext.getString(R.string.tts_missing),
                        Toast.LENGTH_LONG,
                    ).show()
                    runCatching {
                        appContext.startActivity(
                            Intent("com.android.settings.TTS_SETTINGS")
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                    unavailable?.invoke()
                    return@post
                }
                ready = true
                engine?.setOnUtteranceProgressListener(progress)
                if (pending.isNotEmpty()) speakPending()
            }
        }
    }

    /** Queues every chunk: flush the queue for the first, add the rest behind it. */
    private fun speakPending() {
        val engine = engine ?: return
        val chunks = pending
        if (chunks.isEmpty()) return
        engine.stop()
        heard = false
        main.removeCallbacks(watchdog)
        main.postDelayed(watchdog, SILENCE_MS)
        chunks.forEachIndexed { index, chunk ->
            val mode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val result = engine.speak(chunk, mode, Bundle(), index.toString())
            if (result == TextToSpeech.ERROR && index == 0) {
                main.removeCallbacks(watchdog)
                speaking = false
                pending = emptyList()
                Toast.makeText(
                    appContext,
                    appContext.getString(R.string.tts_rejected),
                    Toast.LENGTH_LONG,
                ).show()
                unavailable?.invoke()
            }
        }
    }

    private val progress = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {
            main.post { heard = true }
        }

        override fun onDone(utteranceId: String?) {
            main.post {
                if (utteranceId?.toIntOrNull() != pending.lastIndex) return@post
                main.removeCallbacks(watchdog)
                speaking = false
                pending = emptyList()
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
            main.post { fail() }
        }

        override fun onError(utteranceId: String?, errorCode: Int) {
            main.post { fail() }
        }

        // Interrupted by stop(): nothing to add.
        override fun onStop(utteranceId: String?, interrupted: Boolean) {}
    }

    private fun fail() {
        main.removeCallbacks(watchdog)
        speaking = false
        pending = emptyList()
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
