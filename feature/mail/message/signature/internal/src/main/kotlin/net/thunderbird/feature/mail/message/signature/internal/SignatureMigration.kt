package net.thunderbird.feature.mail.message.signature.internal

import net.thunderbird.feature.mail.message.signature.Signature
import net.thunderbird.feature.mail.message.signature.SignatureCatalog
import net.thunderbird.feature.mail.message.signature.SignatureIdentity

/**
 * Copies the signature that already exists in each identity into the account catalogue, so the user does not lose
 * it when the new screen takes over. Running it again changes nothing.
 */
internal object SignatureMigration {
    private const val DEFAULT_NAME = "Padrão"

    fun migrate(
        catalog: SignatureCatalog,
        identities: List<SignatureIdentity>,
        newId: () -> String,
    ): SignatureCatalog {
        val migrated = catalog.migratedIdentityEmails.toMutableSet()
        val signatures = catalog.signatures.toMutableList()
        val names = signatures.map { it.name }.toMutableSet()

        identities.forEach { identity ->
            val email = identity.email.trim().lowercase()
            if (email.isEmpty() || email in migrated) return@forEach
            migrated += email

            val body = identity.signature
            if (!identity.isUsed || body.isNullOrEmpty()) return@forEach

            val name = uniqueName(
                baseName = if (DEFAULT_NAME in
                    names
                ) {
                    "$DEFAULT_NAME ($email)"
                } else {
                    DEFAULT_NAME
                },
                names,
            )
            names += name
            signatures += Signature(
                id = newId(),
                name = name,
                body = body,
                isHtml = identity.isHtml,
                sourceIdentityEmail = email,
            )
        }

        return catalog.copy(signatures = signatures, migratedIdentityEmails = migrated)
    }

    private fun uniqueName(baseName: String, used: Set<String>): String {
        if (baseName !in used) return baseName
        var index = 2
        while ("$baseName $index" in used) {
            index++
        }
        return "$baseName $index"
    }
}
