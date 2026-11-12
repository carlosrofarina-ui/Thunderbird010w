package net.thunderbird.feature.mail.message.snooze

/**
 * Remembers which messages the user snoozed and until when.
 *
 * Messages are identified by a stable key, e.g. `MessageReference.toIdentityString()`. Snoozes are kept on this
 * device only. A snooze whose time has passed no longer counts, even if nothing removed it.
 */
interface SnoozedMessageStore {
    /**
     * Returns the keys of messages still snoozed at [nowMillis]. Blocks while reading storage, so never call it on
     * the main thread.
     */
    fun getSnoozedKeys(nowMillis: Long): Set<String>

    suspend fun snooze(key: String, untilMillis: Long)

    suspend fun unsnooze(key: String)
}
