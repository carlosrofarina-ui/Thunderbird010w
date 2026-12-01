package net.thunderbird.feature.mail.message.signature.internal

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import net.thunderbird.feature.mail.message.signature.SignatureAiRequest
import net.thunderbird.feature.mail.message.signature.SignatureAiSuggester
import net.thunderbird.feature.mail.message.signature.SignatureCatalog
import net.thunderbird.feature.mail.message.signature.SignatureComposer
import net.thunderbird.feature.mail.message.signature.SignatureIdentity
import net.thunderbird.feature.mail.message.signature.SignatureOption
import net.thunderbird.feature.mail.message.signature.SignatureRequest
import net.thunderbird.feature.mail.message.signature.SignatureResolution
import net.thunderbird.feature.mail.message.signature.SignatureResolver
import net.thunderbird.feature.mail.message.signature.SignatureSource
import net.thunderbird.feature.mail.message.signature.SignatureStore

internal class DefaultSignatureComposer(
    private val store: SignatureStore,
    private val aiSuggester: SignatureAiSuggester?,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : SignatureComposer {

    override fun prepare(accountId: String, identities: List<SignatureIdentity>) {
        val catalog = store.getCatalog(accountId)
        val migrated = SignatureMigration.migrate(catalog, identities, store::newId)
        if (migrated != catalog) {
            store.saveCatalog(accountId, migrated)
        }
    }

    override fun catalog(accountId: String): SignatureCatalog = store.getCatalog(accountId)

    override fun resolve(
        accountId: String,
        identityEmail: String?,
        isReply: Boolean,
        recipients: List<String>,
        subject: String,
    ): SignatureResolution = SignatureResolver.resolve(
        catalog = store.getCatalog(accountId),
        request = SignatureRequest(
            isReply = isReply,
            identityEmail = identityEmail,
            recipients = recipients,
            subject = subject,
        ),
    )

    @Suppress("ReturnCount")
    override fun canSuggest(accountId: String): Boolean {
        val catalog = store.getCatalog(accountId)
        val suggester = aiSuggester ?: return false
        if (!catalog.aiSuggestEnabled || catalog.signatures.size < MIN_SIGNATURES_FOR_SUGGESTION) return false
        return runBlocking { runCatching { suggester.hasConsent(accountId) }.getOrDefault(false) }
    }

    @Suppress("ReturnCount", "LongMethod")
    override fun requestSuggestion(
        accountId: String,
        identityEmail: String?,
        isReply: Boolean,
        recipients: List<String>,
        subject: String,
        onResult: (SignatureResolution) -> Unit,
    ) {
        val catalog = store.getCatalog(accountId)
        val resolved = SignatureResolver.resolve(
            catalog = catalog,
            request = SignatureRequest(isReply, identityEmail, recipients, subject),
        )

        if (resolved is SignatureResolution.Resolved && resolved.source == SignatureSource.DomainRule) {
            onResult(SignatureResolution.None)
            return
        }

        val suggester = aiSuggester
        if (suggester == null || !catalog.aiSuggestEnabled || catalog.signatures.size < MIN_SIGNATURES_FOR_SUGGESTION) {
            onResult(SignatureResolution.None)
            return
        }

        val request = SignatureAiRequest(
            domains = recipients.mapNotNull { SignatureResolver.domainOf(it) }.distinct().sorted(),
            subject = subject.trim().take(MAX_SUBJECT_LENGTH),
            options = catalog.signatures.map { SignatureOption(id = it.id, name = it.name) },
        )

        scope.launch {
            val option = runCatching {
                if (!suggester.hasConsent(accountId)) {
                    null
                } else {
                    suggester.suggest(accountId, request)
                }
            }.getOrNull()

            val signature = option?.let { suggested -> catalog.signatures.firstOrNull { it.id == suggested.id } }
            onResult(
                if (signature == null) {
                    SignatureResolution.None
                } else {
                    SignatureResolution.Resolved(signature, SignatureSource.AiSuggestion)
                },
            )
        }
    }

    private companion object {
        const val MIN_SIGNATURES_FOR_SUGGESTION = 2
        const val MAX_SUBJECT_LENGTH = 200
    }
}
