package net.thunderbird.feature.mail.message.signature

/**
 * Keeps the signature catalog of every account on this device. The functions block while reading or writing storage;
 * the data is small.
 */
interface SignatureStore {
    fun getCatalog(accountId: String): SignatureCatalog

    fun saveCatalog(accountId: String, catalog: SignatureCatalog)

    /** A new unique id for a signature or rule that is about to be saved. */
    fun newId(): String
}
