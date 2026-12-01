package net.thunderbird.feature.ai.internal.voice

import java.text.Normalizer
import java.util.Locale

/** What the user asked by voice in the AssistAI. Only the action commands need confirmation before running. */
internal sealed interface VoiceCommand {
    /** Open the composer with the dictated reply. Nothing is sent. */
    data class Reply(val text: String) : VoiceCommand

    /** Add a task with the dictated description. */
    data class CreateTask(val description: String) : VoiceCommand

    /** Read the important unread messages aloud. */
    data object ReadImportant : VoiceCommand

    /** Tell what is on the agenda today. */
    data object TodayAgenda : VoiceCommand

    /** Anything else goes to the AI as a normal question. */
    data class Question(val text: String) : VoiceCommand
}

/**
 * Recognizes the spoken action commands in Brazilian Portuguese. Everything that is not an exact command stays a
 * normal question, so a misheard sentence never triggers an action.
 */
internal object VoiceCommandParser {
    private val MARKS = Regex("\\p{M}+")
    private val WHITESPACE = Regex("\\s+")
    private const val WORD_TRIM = ".,;:!?\"“”()[]"

    private val REPLY_VERBS = setOf("responda", "respondam", "responde", "responder")
    private val READ_VERBS = setOf("leia", "leiam", "leias", "ler", "leia-me")
    private val CREATE_VERBS = setOf(
        "crie",
        "criem",
        "cria",
        "criar",
        "adicione",
        "adicionar",
        "anote",
        "anotar",
        "agende",
        "agendar",
    )
    private val TASK_WORDS = setOf("tarefa", "tarefas", "lembrete", "todos", "to-do", "afazer", "afazeres")
    private val TASK_CONNECTORS = setOf("de", "para", "sobre", "que")
    private val READ_NOUNS = setOf("email", "emails", "e-mail", "e-mails", "mail", "mails", "mensagem", "mensagens")
    private val IMPORTANT_WORDS = setOf("importante", "importantes")
    private val AGENDA_WORDS = setOf(
        "agenda",
        "compromisso",
        "compromissos",
        "reuniao",
        "reunioes",
        "apontamento",
        "apontamentos",
    )
    private val TODAY_WORDS = setOf("hoje")
    private val HAVE_WORDS = setOf("tenho", "temos", "tem")

    @Suppress("ReturnCount")
    fun parse(text: String): VoiceCommand {
        val original = text.trim()
        if (original.isEmpty()) return VoiceCommand.Question(text)

        val words = original.split(WHITESPACE)
        val normalized = words.map(::normalizeWord)
        if (normalized.isEmpty()) return VoiceCommand.Question(text)

        replyCommand(words, normalized)?.let { return it }
        if (isReadImportant(normalized)) return VoiceCommand.ReadImportant
        if (isTodayAgenda(normalized)) return VoiceCommand.TodayAgenda
        createTaskCommand(original, words, normalized)?.let { return it }
        return VoiceCommand.Question(original)
    }

    @Suppress("ReturnCount")
    private fun replyCommand(words: List<String>, normalized: List<String>): VoiceCommand? {
        val verb = normalized.firstOrNull() ?: return null
        if (verb !in REPLY_VERBS) return null

        val start = when {
            normalized.getOrNull(1) == "que" -> 2
            normalized.getOrNull(1) == "dizendo" && normalized.getOrNull(2) == "que" -> 3
            normalized.getOrNull(1) == "dizendo" -> 2
            else -> 1
        }
        val text = payload(words, start)
        return text.takeIf { it.isNotEmpty() }?.let { VoiceCommand.Reply(it) }
    }

    @Suppress("ReturnCount")
    private fun isReadImportant(normalized: List<String>): Boolean {
        val verb = normalized.firstOrNull() ?: return false
        if (verb !in READ_VERBS) return false
        return normalized.any { it in IMPORTANT_WORDS || it in READ_NOUNS }
    }

    private fun isTodayAgenda(normalized: List<String>): Boolean {
        if (normalized.none { it in TODAY_WORDS }) return false
        return normalized.any { it in AGENDA_WORDS || it in HAVE_WORDS }
    }

    @Suppress("ReturnCount")
    private fun createTaskCommand(
        original: String,
        words: List<String>,
        normalized: List<String>,
    ): VoiceCommand? {
        val verb = normalized.firstOrNull() ?: return null
        if (verb !in CREATE_VERBS) return null

        val taskIndex = normalized.indexOfFirst { it in TASK_WORDS }
        if (taskIndex <= 0) return null

        var start = taskIndex + 1
        while (start < normalized.size && normalized[start] in TASK_CONNECTORS) {
            start++
        }
        val description = payload(words, start)
        return description.takeIf { it.isNotEmpty() }?.let { VoiceCommand.CreateTask(it) }
            ?: VoiceCommand.Question(original)
    }

    private fun payload(words: List<String>, from: Int): String = words
        .drop(from)
        .joinToString(" ")
        .trim(*WORD_TRIM.toCharArray())

    private fun normalizeWord(word: String): String = Normalizer.normalize(word, Normalizer.Form.NFD)
        .replace(MARKS, "")
        .lowercase(Locale.ROOT)
        .trim(*WORD_TRIM.toCharArray())
}
