package com.teamrizz.campuswhellie

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

/** The robot's single voice. Sentences queue up and play one after another. */
class Mouth(
    ctx: Context,
    private val scope: CoroutineScope,
    private val onStart: () -> Unit,
    private val onIdle: () -> Unit,
    private val log: (String) -> Unit,
) {
    var talking = false
        private set

    private var ready = false
    private val waiting = ArrayList<String>()
    private val open = HashSet<String>()
    private var nextId = 0
    private var watchdog: Job? = null

    private val tts: TextToSpeech = TextToSpeech(ctx) { status -> scope.launch(Dispatchers.Main) { setup(status) } }

    private fun setup(status: Int) {
        if (status != TextToSpeech.SUCCESS) return log("Text-to-speech unavailable on this phone")
        val locale = Locale.forLanguageTag(Store.voiceLang)
        tts.setLanguage(locale)
        pickVoice(locale)?.let {
            tts.setVoice(it)
            Store.voiceName = it.name
        }
        tts.setSpeechRate(1.08f)
        tts.setPitch(1.05f)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                scope.launch { done(utteranceId) }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                scope.launch { done(utteranceId) }
            }
        })
        ready = true
        waiting.toList().also { waiting.clear() }.forEach { queue(it) }
    }

    /** Same voice every time; an offline one, so it starts without waiting for the internet. */
    private fun pickVoice(locale: Locale): Voice? {
        val all = runCatching { tts.voices }.getOrNull().orEmpty().filter {
            it.locale.language == locale.language &&
                !it.isNetworkConnectionRequired &&
                TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features
        }
        return all.firstOrNull { it.name == Store.voiceName }
            ?: all.sortedWith(
                compareByDescending<Voice> { it.locale.country == locale.country }
                    .thenByDescending { it.quality }
                    .thenBy { it.name }
            ).firstOrNull()
    }

    fun say(text: String) {
        if (!talking) {
            talking = true
            onStart()
        }
        if (ready) queue(text) else waiting.add(text)
        arm(text)
    }

    private fun queue(text: String) {
        val id = "w${nextId++}"
        open.add(id)
        if (tts.speak(text, TextToSpeech.QUEUE_ADD, Bundle(), id) != TextToSpeech.SUCCESS) done(id)
    }

    private var pendingChars = 0

    // some engines forget to report the end; never stay deaf because of that
    private fun arm(text: String) {
        pendingChars += text.length
        watchdog?.cancel()
        watchdog = scope.launch {
            delay(5000L + pendingChars * 100L)
            finish()
        }
    }

    private fun done(id: String?) {
        if (open.remove(id) && open.isEmpty() && waiting.isEmpty()) finish()
    }

    private fun finish() {
        if (!talking) return
        talking = false
        pendingChars = 0
        open.clear()
        watchdog?.cancel()
        onIdle()
    }

    /** Stop talking right now. */
    fun hush() {
        waiting.clear()
        runCatching { tts.stop() }
        finish()
    }

    fun close() {
        watchdog?.cancel()
        runCatching { tts.stop() }
        runCatching { tts.shutdown() }
    }
}
