package net.thunderbird.feature.mail.message.sendlater

/**
 * Holds outgoing messages in the Outbox until their scheduled time.
 *
 * All methods block while reading or writing storage; call them from background threads only.
 */
interface ScheduledSendStore {
    /**
     * @return `true` while the message identified by [key] must stay in the Outbox at [nowMillis].
     */
    fun isHeld(key: String, nowMillis: Long): Boolean

    fun hold(key: String, untilMillis: Long)

    fun release(key: String)
}

/**
 * Builds the key of an outgoing message from its account and its `Message-ID` header, which stays the same from the
 * moment the message is built until it is sent.
 */
object ScheduledSendKey {
    @JvmStatic
    fun of(accountId: String, messageIdHeader: String?): String? {
        val messageId = messageIdHeader?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return "$accountId|$messageId"
    }
}
