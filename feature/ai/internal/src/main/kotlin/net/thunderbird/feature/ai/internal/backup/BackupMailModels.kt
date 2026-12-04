package net.thunderbird.feature.ai.internal.backup

import kotlinx.serialization.Serializable
import net.thunderbird.feature.mail.message.rule.MailRule
import net.thunderbird.feature.mail.message.rule.RuleAction
import net.thunderbird.feature.mail.message.rule.RuleConditions
import net.thunderbird.feature.mail.message.signature.Signature
import net.thunderbird.feature.mail.message.signature.SignatureCatalog
import net.thunderbird.feature.mail.message.signature.SignatureRule
import net.thunderbird.feature.mail.message.subscription.CancelledSubscription

/** An automatic rule (PR-83). The action is stored as [actionType] plus [actionFolder] for "move". */
@Serializable
internal data class MailRuleBackup(
    val id: String,
    val title: String,
    val description: String,
    val senders: List<String> = emptyList(),
    val subjectWords: List<String> = emptyList(),
    val hasAttachment: Boolean? = null,
    val semanticCategory: String? = null,
    val actionType: String,
    val actionFolder: String? = null,
    val isEnabled: Boolean = true,
    val createdAtMillis: Long,
)

/** The signature catalog of one account (PR-86). Account ids only match when the same account is added again. */
@Serializable
internal data class SignatureCatalogBackup(
    val accountId: String,
    val signatures: List<SignatureBackup> = emptyList(),
    val rules: List<SignatureRuleBackup> = emptyList(),
    val newMessageSignatureId: String? = null,
    val replySignatureId: String? = null,
    val aiSuggestEnabled: Boolean = false,
    val migratedIdentityEmails: List<String> = emptyList(),
)

@Serializable
internal data class SignatureBackup(
    val id: String,
    val name: String,
    val body: String,
    val isHtml: Boolean = false,
    val sourceIdentityEmail: String? = null,
)

@Serializable
internal data class SignatureRuleBackup(val id: String, val domain: String, val signatureId: String)

/** A sender the user unsubscribed from (PR-82). */
@Serializable
internal data class CancelledSubscriptionBackup(
    val accountId: String,
    val address: String,
    val cancelledAtMillis: Long,
)

internal object BackupActionTypes {
    const val MOVE = "move"
    const val MARK_AS_READ = "mark_as_read"
    const val STAR = "star"
    const val ARCHIVE = "archive"
}

internal fun MailRule.toBackup(): MailRuleBackup {
    val (type, folder) = when (val current = action) {
        is RuleAction.MoveToFolder -> BackupActionTypes.MOVE to current.folder
        RuleAction.MarkAsRead -> BackupActionTypes.MARK_AS_READ to null
        RuleAction.Star -> BackupActionTypes.STAR to null
        RuleAction.Archive -> BackupActionTypes.ARCHIVE to null
    }
    return MailRuleBackup(
        id = id,
        title = title,
        description = description,
        senders = conditions.senders,
        subjectWords = conditions.subjectWords,
        hasAttachment = conditions.hasAttachment,
        semanticCategory = conditions.semanticCategory,
        actionType = type,
        actionFolder = folder,
        isEnabled = isEnabled,
        createdAtMillis = createdAtMillis,
    )
}

/** @throws InvalidBackupContentException when the action is unknown, a move has no folder or nothing is matched. */
internal fun MailRuleBackup.toRule(): MailRule {
    val conditions = RuleConditions(
        senders = senders,
        subjectWords = subjectWords,
        hasAttachment = hasAttachment,
        semanticCategory = semanticCategory,
    )
    if (id.isBlank() || !conditions.isUsable) throw InvalidBackupContentException()
    val ruleAction = when (actionType) {
        BackupActionTypes.MOVE -> RuleAction.MoveToFolder(
            actionFolder?.takeIf { it.isNotBlank() } ?: throw InvalidBackupContentException(),
        )

        BackupActionTypes.MARK_AS_READ -> RuleAction.MarkAsRead
        BackupActionTypes.STAR -> RuleAction.Star
        BackupActionTypes.ARCHIVE -> RuleAction.Archive
        else -> throw InvalidBackupContentException()
    }
    return MailRule(
        id = id,
        title = title,
        description = description,
        conditions = conditions,
        action = ruleAction,
        isEnabled = isEnabled,
        createdAtMillis = createdAtMillis,
    )
}

internal fun SignatureCatalog.toBackup(accountId: String) = SignatureCatalogBackup(
    accountId = accountId,
    signatures = signatures.map { SignatureBackup(it.id, it.name, it.body, it.isHtml, it.sourceIdentityEmail) },
    rules = rules.map { SignatureRuleBackup(it.id, it.domain, it.signatureId) },
    newMessageSignatureId = newMessageSignatureId,
    replySignatureId = replySignatureId,
    aiSuggestEnabled = aiSuggestEnabled,
    migratedIdentityEmails = migratedIdentityEmails.toList(),
)

/** @throws InvalidBackupContentException when a default or a rule points to a signature the file does not have. */
internal fun SignatureCatalogBackup.toCatalog(): SignatureCatalog {
    if (accountId.isBlank()) throw InvalidBackupContentException()
    val ids = signatures.map { it.id }.toSet()
    val referenced = listOfNotNull(newMessageSignatureId, replySignatureId) + rules.map { it.signatureId }
    if (referenced.any { it !in ids }) throw InvalidBackupContentException()
    return SignatureCatalog(
        signatures = signatures.map { Signature(it.id, it.name, it.body, it.isHtml, it.sourceIdentityEmail) },
        rules = rules.map { SignatureRule(it.id, it.domain, it.signatureId) },
        newMessageSignatureId = newMessageSignatureId,
        replySignatureId = replySignatureId,
        aiSuggestEnabled = aiSuggestEnabled,
        migratedIdentityEmails = migratedIdentityEmails.toSet(),
    )
}

internal fun CancelledSubscription.toBackup() = CancelledSubscriptionBackup(accountId, address, cancelledAtMillis)

internal fun CancelledSubscriptionBackup.validate() {
    if (accountId.isBlank() || address.isBlank()) throw InvalidBackupContentException()
}
