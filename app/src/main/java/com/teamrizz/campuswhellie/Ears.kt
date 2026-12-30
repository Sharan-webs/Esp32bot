package com.teamrizz.campuswhellie

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * The phone's own speech recogniser: words appear while you are still talking, nothing is
 * uploaded by this app, and it has no daily limit. Call everything on the main thread.
 */
class Ears(
    private val ctx: Context,
    private val onPartial: (String) -> Unit,
    private val onFinal: (String) -> Unit,
    private val onActive: (Boolean) -> Unit,
    private val onBroken: (String) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var recognizer: SpeechRecognizer? = null
    private var onDevice = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx)
    private var wanted = false
    private var session = 0
    private var errors = 0
    private var muted = false

    private val restart = Runnable { begin() }
    private val unmute = Runnable { mute(false) }

    fun listen() {
        if (wanted) return
        wanted = true
        schedule(0)
    }

    fun pause() {
        wanted = false
        session++
        main.removeCallbacks(restart)
        runCatching { recognizer?.cancel() }
        main.removeCallbacks(unmute)
        mute(false)
        onActive(false)
    }

    fun close() {
        pause()
        runCatching { recognizer?.destroy() }
        recognizer = null
    }

    private fun schedule(ms: Long) {
        main.removeCallbacks(restart)
        main.postDelayed(restart, ms)
    }

    private fun create(): SpeechRecognizer? = when {
        onDevice && Build.VERSION.SDK_INT >= 31 -> SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx)
        SpeechRecognizer.isRecognitionAvailable(ctx) -> SpeechRecognizer.createSpeechRecognizer(ctx)
        else -> null
    }

    private fun begin() {
        if (!wanted) return
        val r = recognizer ?: create()?.also { recognizer = it }
        if (r == null) {
            wanted = false
            return onBroken("This phone has no speech recogniser")
        }
        val mine = ++session
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {
                if (mine == session) onActive(true)
            }
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                if (mine == session) onActive(false)
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}

            override fun onPartialResults(partialResults: Bundle?) {
                if (mine != session) return
                first(partialResults)?.let(onPartial)
            }

            override fun onResults(results: Bundle?) {
                if (mine != session) return
                errors = 0
                session++
                onActive(false)
                schedule(60)
                first(results)?.let(onFinal)
            }

            override fun onError(error: Int) {
                if (mine == session) failed(error)
            }
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Store.voiceLang)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 600)
        // hide the start beep
        mute(true)
        main.removeCallbacks(unmute)
        main.postDelayed(unmute, 500)
        runCatching { r.startListening(intent) }.onFailure { failed(SpeechRecognizer.ERROR_CLIENT) }
    }

    private fun first(b: Bundle?): String? =
        b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }

    private fun failed(error: Int) {
        session++
        onActive(false)
        // silence is normal
        if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
            errors = 0
            return schedule(100)
        }
        if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
            wanted = false
            return onBroken("Microphone permission is missing")
        }
        errors++
        runCatching { recognizer?.destroy() }
        recognizer = null
        // 12 / 13 = the offline language pack is missing: use the normal recogniser
        if (onDevice && (error == 12 || error == 13 || errors >= 3)) {
            onDevice = false
            errors = 0
        }
        if (errors >= 8) {
            wanted = false
            return onBroken("Speech recogniser keeps failing (error $error)")
        }
        schedule(300L * errors)
    }

    private fun mute(on: Boolean) {
        if (on == muted) return
        muted = on
        val way = if (on) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE
        for (stream in intArrayOf(AudioManager.STREAM_SYSTEM, AudioManager.STREAM_MUSIC)) {
            runCatching { audio.adjustStreamVolume(stream, way, 0) }
        }
    }
}
