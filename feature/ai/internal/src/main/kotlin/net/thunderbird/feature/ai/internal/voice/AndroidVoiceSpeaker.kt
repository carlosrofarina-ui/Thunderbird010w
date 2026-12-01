package net.thunderbird.feature.ai.internal.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/** Reads text aloud on the device. */
internal interface VoiceSpeaker {
    fun speak(text: String)

    fun stop()
}

/**
 * Wraps the platform [TextToSpeech]. The spoken text is Portuguese because the dictated commands are recognized in
 * pt-BR; when the device has no Portuguese voice, the device language is used.
 */
internal class AndroidVoiceSpeaker(
    context: Context,
) : VoiceSpeaker {

    private var textToSpeech: TextToSpeech? = null
    private var isReady = false
    private var pendingText: String? = null

    init {
        textToSpeech = TextToSpeech(context.applicationContext) { status ->
            isReady = status == TextToSpeech.SUCCESS
            if (isReady) {
                val language = textToSpeech?.setLanguage(PORTUGUESE)
                if (language == TextToSpeech.LANG_MISSING_DATA || language == TextToSpeech.LANG_NOT_SUPPORTED) {
                    textToSpeech?.setLanguage(Locale.getDefault())
                }
                pendingText?.let(::speakNow)
                pendingText = null
            }
        }
    }

    override fun speak(text: String) {
        if (text.isBlank()) return
        if (isReady) {
            speakNow(text)
        } else {
            pendingText = text
        }
    }

    override fun stop() {
        pendingText = null
        textToSpeech?.stop()
    }

    private fun speakNow(text: String) {
        textToSpeech?.speak(text, TextToSpeech.QUEUE_FLUSH, null, UTTERANCE_ID)
    }

    private companion object {
        const val UTTERANCE_ID = "mandai_voice"
        val PORTUGUESE = Locale("pt", "BR")
    }
}
