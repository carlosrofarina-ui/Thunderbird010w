package net.thunderbird.feature.mail.message.pin

/**
 * Remembers which messages the user pinned to the top of their folder.
 *
 * Messages are identified by a stable key, e.g. `MessageReference.toIdentityString()`. Pins are kept on this device
 * only.
 */
interface PinnedMessageStore {
    /**
     * Returns the keys of all pinned messages. Blocks while reading storage, so never call it on the main thread.
     */
    fun getPinnedKeys(): Set<String>

    suspend fun isPinned(key: String): Boolean

    suspend fun setPinned(key: String, pinned: Boolean)
}
