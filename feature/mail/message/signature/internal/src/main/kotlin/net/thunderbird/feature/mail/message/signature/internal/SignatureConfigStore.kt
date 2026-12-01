package net.thunderbird.feature.mail.message.signature.internal

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import net.thunderbird.core.configstore.BaseConfigStore
import net.thunderbird.core.configstore.Config
import net.thunderbird.core.configstore.ConfigDefinition
import net.thunderbird.core.configstore.ConfigId
import net.thunderbird.core.configstore.ConfigKey
import net.thunderbird.core.configstore.ConfigMapper
import net.thunderbird.core.configstore.ConfigMigration
import net.thunderbird.core.configstore.ConfigMigrationResult
import net.thunderbird.core.configstore.ConfigStore
import net.thunderbird.core.configstore.backend.ConfigBackendProvider
import net.thunderbird.feature.mail.message.signature.Signature
import net.thunderbird.feature.mail.message.signature.SignatureCatalog
import net.thunderbird.feature.mail.message.signature.SignatureRule

internal data class SignatureConfig(
    val catalogsByAccount: Map<String, SignatureCatalog> = emptyMap(),
)

internal interface SignatureConfigStore : ConfigStore<SignatureConfig>

/**
 * Uses its own backend, so it gets its own storage file: two stores on one backend file crash the app.
 */
internal class DefaultSignatureConfigStore(
    provider: ConfigBackendProvider,
) : BaseConfigStore<SignatureConfig>(provider, SignatureConfigDefinition()),
    SignatureConfigStore

private val CATALOGS = ConfigKey.StringKey("signatures_json")

/** Turns the per-account catalogues into JSON and back. HTML and line breaks must survive unchanged. */
internal object SignatureCatalogCodec {
    private const val ACCOUNTS = "accounts"
    private const val SIGNATURES = "signatures"
    private const val RULES = "rules"
    private const val NEW_MESSAGE = "newMessageSignatureId"
    private const val REPLY = "replySignatureId"
    private const val AI_SUGGEST = "aiSuggestEnabled"
    private const val MIGRATED = "migratedIdentityEmails"
    private const val ID = "id"
    private const val NAME = "name"
    private const val BODY = "body"
    private const val IS_HTML = "isHtml"
    private const val SOURCE_IDENTITY = "sourceIdentityEmail"
    private const val DOMAIN = "domain"
    private const val SIGNATURE_ID = "signatureId"

    fun encode(catalogs: Map<String, SignatureCatalog>): String = buildJsonObject {
        put(
            ACCOUNTS,
            buildJsonObject {
                catalogs.forEach { (accountId, catalog) -> put(accountId, catalog.toJson()) }
            },
        )
    }.toString()

    @Suppress("ReturnCount")
    fun decode(raw: String): Map<String, SignatureCatalog> {
        val root = runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return emptyMap()
        val accounts = root[ACCOUNTS] as? JsonObject ?: return emptyMap()
        return accounts.mapNotNull { (accountId, element) ->
            (element as? JsonObject)?.toCatalog()?.let { accountId to it }
        }.toMap()
    }

    private fun SignatureCatalog.toJson(): JsonObject = buildJsonObject {
        put(SIGNATURES, buildJsonArray { signatures.forEach { add(it.toJson()) } })
        put(RULES, buildJsonArray { rules.forEach { add(it.toJson()) } })
        put(NEW_MESSAGE, newMessageSignatureId.toJsonValue())
        put(REPLY, replySignatureId.toJsonValue())
        put(AI_SUGGEST, JsonPrimitive(aiSuggestEnabled))
        put(MIGRATED, buildJsonArray { migratedIdentityEmails.sorted().forEach { add(JsonPrimitive(it)) } })
    }

    private fun Signature.toJson(): JsonObject = buildJsonObject {
        put(ID, JsonPrimitive(id))
        put(NAME, JsonPrimitive(name))
        put(BODY, JsonPrimitive(body))
        put(IS_HTML, JsonPrimitive(isHtml))
        put(SOURCE_IDENTITY, sourceIdentityEmail.toJsonValue())
    }

    private fun SignatureRule.toJson(): JsonObject = buildJsonObject {
        put(ID, JsonPrimitive(id))
        put(DOMAIN, JsonPrimitive(domain))
        put(SIGNATURE_ID, JsonPrimitive(signatureId))
    }

    private fun JsonObject.toCatalog(): SignatureCatalog = SignatureCatalog(
        signatures = (this[SIGNATURES] as? JsonArray).toSignatureList(),
        rules = (this[RULES] as? JsonArray).toRuleList(),
        newMessageSignatureId = this[NEW_MESSAGE].stringOrNull(),
        replySignatureId = this[REPLY].stringOrNull(),
        aiSuggestEnabled = (this[AI_SUGGEST] as? JsonPrimitive)?.booleanOrNull ?: false,
        migratedIdentityEmails = (this[MIGRATED] as? JsonArray).toMigrations(),
    )

    private fun JsonArray?.toSignatureList(): List<Signature> = this.orEmpty().mapNotNull { element ->
        val obj = element as? JsonObject ?: return@mapNotNull null
        val id = obj[ID].stringOrNull() ?: return@mapNotNull null
        val name = obj[NAME].stringOrNull() ?: return@mapNotNull null
        val body = obj[BODY].stringOrNull() ?: return@mapNotNull null
        Signature(
            id = id,
            name = name,
            body = body,
            isHtml = (obj[IS_HTML] as? JsonPrimitive)?.booleanOrNull ?: false,
            sourceIdentityEmail = obj[SOURCE_IDENTITY].stringOrNull(),
        )
    }

    private fun JsonArray?.toRuleList(): List<SignatureRule> = this.orEmpty().mapNotNull { element ->
        val obj = element as? JsonObject ?: return@mapNotNull null
        val id = obj[ID].stringOrNull() ?: return@mapNotNull null
        val domain = obj[DOMAIN].stringOrNull() ?: return@mapNotNull null
        val signatureId = obj[SIGNATURE_ID].stringOrNull() ?: return@mapNotNull null
        SignatureRule(id = id, domain = domain, signatureId = signatureId)
    }

    private fun JsonArray?.toMigrations(): Set<String> =
        this.orEmpty().mapNotNull { it.stringOrNull() }.toSet()

    private fun JsonElement?.stringOrNull(): String? =
        (this as? JsonPrimitive)?.takeIf { it !== JsonNull }?.contentOrNull

    private fun String?.toJsonValue(): JsonElement = if (this == null) JsonNull else JsonPrimitive(this)
}

private class SignatureConfigDefinition : ConfigDefinition<SignatureConfig> {
    override val version: Int = 1
    override val id: ConfigId = ConfigId(backend = "message_signatures", feature = "signatures")
    override val defaultValue: SignatureConfig = SignatureConfig()
    override val keys: List<ConfigKey<*>> = listOf(CATALOGS)
    override val mapper: ConfigMapper<SignatureConfig> = object : ConfigMapper<SignatureConfig> {
        override fun toConfig(obj: SignatureConfig): Config = Config().apply {
            this[CATALOGS] = SignatureCatalogCodec.encode(obj.catalogsByAccount)
        }

        override fun fromConfig(config: Config): SignatureConfig {
            val raw = config[CATALOGS]
            return SignatureConfig(catalogsByAccount = raw?.let { SignatureCatalogCodec.decode(it) }.orEmpty())
        }
    }
    override val migration: ConfigMigration = object : ConfigMigration {
        override suspend fun migrate(
            currentVersion: Int,
            newVersion: Int,
            current: Config,
        ): ConfigMigrationResult = ConfigMigrationResult.NoOp
    }
}
