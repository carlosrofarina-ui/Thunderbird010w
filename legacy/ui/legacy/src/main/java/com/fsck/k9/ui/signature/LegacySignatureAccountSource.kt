package com.fsck.k9.ui.signature

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.thunderbird.core.android.account.LegacyAccountManager
import net.thunderbird.feature.mail.message.signature.SignatureAccount
import net.thunderbird.feature.mail.message.signature.SignatureAccountSource
import net.thunderbird.feature.mail.message.signature.SignatureIdentity

/**
 * Lists the accounts and identities the signature screen works with. Only local account data is read.
 */
class LegacySignatureAccountSource(
    private val accountManager: LegacyAccountManager,
) : SignatureAccountSource {

    override suspend fun accounts(): List<SignatureAccount> = withContext(Dispatchers.IO) {
        accountManager.findAll().map { account ->
            SignatureAccount(
                id = account.id.toString(),
                name = account.name ?: account.email,
                identities = account.identities.map { identity ->
                    SignatureIdentity(
                        email = identity.email.orEmpty(),
                        signature = identity.signature,
                        isHtml = identity.signatureIsHtml,
                        isUsed = identity.signatureUse,
                    )
                },
            )
        }
    }
}
