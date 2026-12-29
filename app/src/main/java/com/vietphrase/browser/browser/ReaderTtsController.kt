package com.vietphrase.browser.browser

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

class ReaderTtsController(
    context: Context,
    private val onParagraphChanged: (Int) -> Unit,
    private val onSpeakingChanged: (Boolean) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var ready = false
    private var paragraphs: List<String> = emptyList()
    private var currentIdx = 0
    private var isPlaying = false
    private var speechRate = 1.0f

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        if (status == TextToSpeech.SUCCESS) {
            val res = ttsRef?.setLanguage(Locale("vi", "VN"))
            ready = res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED
            if (!ready) {
                // Fallback to device default locale so button still speaks if vi-VN pack is missing
                ttsRef?.language = Locale.getDefault()
                ready = true
            }
            ttsRef?.setSpeechRate(speechRate)
        }
    }

    private var ttsRef: TextToSpeech? = null

    init {
        ttsRef = tts
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                val idx = utteranceId?.removePrefix("vp_p_")?.toIntOrNull() ?: return
                currentIdx = idx
                mainHandler.post { onParagraphChanged(idx) }
            }

            override fun onDone(utteranceId: String?) {
                if (!isPlaying) return
                val idx = utteranceId?.removePrefix("vp_p_")?.toIntOrNull() ?: return
                val next = idx + 1
                if (next < paragraphs.size) {
                    speakIndex(next)
                } else {
                    isPlaying = false
                    mainHandler.post {
                        onSpeakingChanged(false)
                        onParagraphChanged(-1)
                    }
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                isPlaying = false
                mainHandler.post { onSpeakingChanged(false) }
            }
        })
    }

    fun play(items: List<String>, startIndex: Int = 0) {
        if (!ready || items.isEmpty()) return
        paragraphs = items
        currentIdx = startIndex.coerceIn(0, items.lastIndex)
        isPlaying = true
        onSpeakingChanged(true)
        speakIndex(currentIdx)
    }

    fun stop() {
        isPlaying = false
        tts.stop()
        onSpeakingChanged(false)
    }

    fun cycleSpeed(): Float {
        speechRate = when {
            speechRate < 1.1f -> 1.25f
            speechRate < 1.4f -> 1.5f
            else -> 1.0f
        }
        tts.setSpeechRate(speechRate)
        return speechRate
    }

    fun release() {
        isPlaying = false
        tts.stop()
        tts.shutdown()
    }

    private fun speakIndex(idx: Int) {
        if (!isPlaying || idx !in paragraphs.indices) return
        val text = paragraphs[idx].trim()
        if (text.isEmpty()) {
            if (idx + 1 < paragraphs.size) speakIndex(idx + 1)
            return
        }
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "vp_p_$idx")
    }
}
