package net.thunderbird.feature.ai

import kotlinx.coroutines.flow.Flow

/**
 * Generates text with the AI provider the user configured.
 *
 * Message content passed in [AiTextRequest] leaves the device. Callers must only invoke this after the user
 * explicitly asked for an AI action.
 */
interface AiTextGenerator {
    /**
     * Starts a generation. The returned flow emits [AiTextResult.Delta] for each piece of text as it arrives and
     * ends with either [AiTextResult.Completed] or [AiTextResult.Failed].
     */
    fun generate(request: AiTextRequest): Flow<AiTextResult>
}

/**
 * @param instruction What the assistant should do, e.g. "Summarize this conversation".
 * @param content The text the instruction applies to, if any.
 */
data class AiTextRequest(
    val instruction: String,
    val content: String? = null,
)

sealed interface AiTextResult {
    data class Delta(val text: String) : AiTextResult
    data object Completed : AiTextResult
    data class Failed(val error: AiError) : AiTextResult
}

enum class AiError {
    /** The assistant is disabled or its settings are incomplete. */
    NotConfigured,

    /** The provider rejected the API key. */
    Unauthorized,

    /** The provider refused the request because of rate or spending limits. */
    RateLimited,

    /** The provider could not be reached. */
    Network,

    /** The provider answered with an error. */
    Server,

    /** The provider answered with something that could not be understood. */
    InvalidResponse,

    /** Something unexpected went wrong on the device. */
    Unknown,
}
