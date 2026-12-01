package net.thunderbird.feature.mail.message.rule

import kotlinx.coroutines.flow.Flow

/** Rules in the order the user created them. The first enabled rule that matches wins. */
interface MailRuleStore {
    val rules: Flow<List<MailRule>>

    suspend fun getAll(): List<MailRule>

    /** Adds a new rule or replaces the one with the same id, keeping its position. */
    suspend fun save(rule: MailRule)

    suspend fun setEnabled(id: String, enabled: Boolean)

    suspend fun delete(id: String)
}
