package net.thunderbird.feature.mail.message.replytemplate.internal

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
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
import net.thunderbird.feature.mail.message.replytemplate.ReplyTemplate

/**
 * @param isSeeded `false` until the default templates were written once, so deleting every template doesn't bring the
 * defaults back.
 */
internal data class ReplyTemplateConfig(
    val templates: List<ReplyTemplate> = emptyList(),
    val isSeeded: Boolean = false,
)

internal interface ReplyTemplateConfigStore : ConfigStore<ReplyTemplateConfig>

/**
 * Uses its own backend, so it gets its own storage file: two stores on one backend file crash the app.
 */
internal class DefaultReplyTemplateConfigStore(
    provider: ConfigBackendProvider,
) : BaseConfigStore<ReplyTemplateConfig>(provider, ReplyTemplateConfigDefinition()),
    ReplyTemplateConfigStore

private val TEMPLATES = ConfigKey.StringKey("reply_templates_json")

/** Turns the templates into JSON and back. Bodies have line breaks, so a plain separator won't do. */
internal object ReplyTemplateCodec {
    private const val ID = "id"
    private const val TITLE = "title"
    private const val BODY = "body"

    fun encode(templates: List<ReplyTemplate>): String = buildJsonArray {
        templates.forEach { template ->
            add(
                buildJsonObject {
                    put(ID, JsonPrimitive(template.id))
                    put(TITLE, JsonPrimitive(template.title))
                    put(BODY, JsonPrimitive(template.body))
                },
            )
        }
    }.toString()

    fun decode(raw: String): List<ReplyTemplate> {
        val array = runCatching { Json.parseToJsonElement(raw) as? JsonArray }.getOrNull().orEmpty()
        return array.mapNotNull { element -> (element as? JsonObject)?.toTemplate() }
    }

    private fun JsonObject.toTemplate(): ReplyTemplate? {
        val id = this[ID]?.jsonPrimitive?.contentOrNull
        val title = this[TITLE]?.jsonPrimitive?.contentOrNull
        val body = this[BODY]?.jsonPrimitive?.contentOrNull
        return if (id != null && title != null && body != null) ReplyTemplate(id, title, body) else null
    }
}

private class ReplyTemplateConfigDefinition : ConfigDefinition<ReplyTemplateConfig> {
    override val version: Int = 1
    override val id: ConfigId = ConfigId(backend = "message_reply_templates", feature = "templates")
    override val defaultValue: ReplyTemplateConfig = ReplyTemplateConfig()
    override val keys: List<ConfigKey<*>> = listOf(TEMPLATES)
    override val mapper: ConfigMapper<ReplyTemplateConfig> = object : ConfigMapper<ReplyTemplateConfig> {
        override fun toConfig(obj: ReplyTemplateConfig): Config = Config().apply {
            this[TEMPLATES] = ReplyTemplateCodec.encode(obj.templates)
        }

        override fun fromConfig(config: Config): ReplyTemplateConfig {
            val raw = config[TEMPLATES]
            return ReplyTemplateConfig(
                templates = raw?.let { ReplyTemplateCodec.decode(it) }.orEmpty(),
                isSeeded = raw != null,
            )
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
