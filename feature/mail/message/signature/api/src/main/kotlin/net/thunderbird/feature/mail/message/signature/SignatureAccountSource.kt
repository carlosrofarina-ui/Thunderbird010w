package net.thunderbird.feature.mail.message.signature

/**
 * Reads the accounts and identities the signature screen lists. Implemented on top of the legacy account manager.
 */
interface SignatureAccountSource {
    suspend fun accounts(): List<SignatureAccount>
}
