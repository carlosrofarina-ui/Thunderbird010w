package net.thunderbird.feature.mail.message.signature.internal

import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import net.thunderbird.feature.mail.message.signature.SignatureCatalog
import net.thunderbird.feature.mail.message.signature.SignatureStore

internal class DefaultSignatureStore(
    private val configStore: SignatureConfigStore,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) : SignatureStore {

    override fun getCatalog(accountId: String): SignatureCatalog = runBlocking {
        configStore.config.first().catalogsByAccount[accountId] ?: SignatureCatalog()
    }

    override fun saveCatalog(accountId: String, catalog: SignatureCatalog) = runBlocking {
        configStore.update { current ->
            val catalogs = (current ?: SignatureConfig()).catalogsByAccount
            SignatureConfig(catalogsByAccount = catalogs + (accountId to catalog))
        }
    }

    override fun newId(): String = idGenerator()
}
