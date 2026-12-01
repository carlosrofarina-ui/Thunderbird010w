package net.thunderbird.feature.ai.internal.voice

/** Asks the AI provider to turn the dictated note into a short reply. */
internal object VoiceReplyPrompt {
    const val INSTRUCTION = "Write a short, natural e-mail reply in Brazilian Portuguese, in the first person, using " +
        "only the information the user dictated. Do not invent names, dates or promises. Return only the reply " +
        "text, without a subject, greeting or signature."
}
