package net.thunderbird.feature.mail.message.autocalendar.internal

import kotlinx.coroutines.flow.Flow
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
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarCategory
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarMode
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarSettings
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarSettingsRepository

internal interface AutoCalendarSettingsConfigStore : ConfigStore<AutoCalendarSettings>

/**
 * Uses its own backend, so it gets its own storage file: two stores on one backend file crash the app.
 */
internal class DefaultAutoCalendarSettingsConfigStore(
    provider: ConfigBackendProvider,
) : BaseConfigStore<AutoCalendarSettings>(provider, AutoCalendarSettingsConfigDefinition()),
    AutoCalendarSettingsConfigStore

internal class DefaultAutoCalendarSettingsRepository(
    private val configStore: AutoCalendarSettingsConfigStore,
) : AutoCalendarSettingsRepository {

    override val settings: Flow<AutoCalendarSettings> = configStore.config

    override suspend fun update(transform: (AutoCalendarSettings) -> AutoCalendarSettings) {
        configStore.update { current -> transform(current ?: AutoCalendarSettings()).sanitized() }
    }
}

private object Keys {
    val MODE = ConfigKey.StringKey("auto_calendar_mode")
    val CALENDAR_ID = ConfigKey.LongKey("auto_calendar_calendar_id")
    val REMINDER_MINUTES = ConfigKey.StringKey("auto_calendar_reminder_minutes")
    val REMINDER_HOUR = ConfigKey.IntKey("auto_calendar_reminder_hour")
    val MEETING_REMINDER_MINUTES = ConfigKey.StringKey("auto_calendar_meeting_reminder_minutes")
    val CATEGORIES = ConfigKey.StringKey("auto_calendar_categories")
    val INTERVAL_MINUTES = ConfigKey.IntKey("auto_calendar_interval_minutes")
    val INCLUDE_PAYMENT_CODE = ConfigKey.BooleanKey("auto_calendar_include_payment_code")
    val ENABLED = ConfigKey.BooleanKey("auto_calendar_enabled")
    val ALLOWED_SENDERS = ConfigKey.StringKey("auto_calendar_allowed_senders")
    val IGNORED_SENDERS = ConfigKey.StringKey("auto_calendar_ignored_senders")
}

private const val NO_CALENDAR = -1L
private const val SEPARATOR = ","

private class AutoCalendarSettingsConfigDefinition : ConfigDefinition<AutoCalendarSettings> {
    override val version: Int = 1
    override val id: ConfigId = ConfigId(backend = "auto_calendar_settings", feature = "settings")
    override val defaultValue: AutoCalendarSettings = AutoCalendarSettings()
    override val keys: List<ConfigKey<*>> = listOf(
        Keys.MODE,
        Keys.CALENDAR_ID,
        Keys.REMINDER_MINUTES,
        Keys.REMINDER_HOUR,
        Keys.MEETING_REMINDER_MINUTES,
        Keys.CATEGORIES,
        Keys.INTERVAL_MINUTES,
        Keys.INCLUDE_PAYMENT_CODE,
        Keys.ENABLED,
        Keys.ALLOWED_SENDERS,
        Keys.IGNORED_SENDERS,
    )
    override val mapper: ConfigMapper<AutoCalendarSettings> = object : ConfigMapper<AutoCalendarSettings> {
        override fun toConfig(obj: AutoCalendarSettings): Config = Config().apply {
            this[Keys.MODE] = obj.mode.key
            this[Keys.CALENDAR_ID] = obj.calendarId ?: NO_CALENDAR
            this[Keys.REMINDER_MINUTES] = obj.reminderMinutes.joinToString(SEPARATOR)
            this[Keys.REMINDER_HOUR] = obj.reminderHour
            this[Keys.MEETING_REMINDER_MINUTES] = obj.meetingReminderMinutes.joinToString(SEPARATOR)
            this[Keys.CATEGORIES] = obj.categories.joinToString(SEPARATOR) { it.key }
            this[Keys.INTERVAL_MINUTES] = obj.intervalMinutes
            this[Keys.INCLUDE_PAYMENT_CODE] = obj.includePaymentCode
            this[Keys.ENABLED] = obj.enabled
            this[Keys.ALLOWED_SENDERS] = obj.allowedSenders.joinToString(SEPARATOR)
            this[Keys.IGNORED_SENDERS] = obj.ignoredSenders.joinToString(SEPARATOR)
        }

        /** A key that was never written keeps its default; a key written empty stays empty. */
        override fun fromConfig(config: Config): AutoCalendarSettings {
            val default = AutoCalendarSettings()
            return AutoCalendarSettings(
                mode = AutoCalendarMode.fromKey(config[Keys.MODE]),
                calendarId = config[Keys.CALENDAR_ID]?.takeIf { it != NO_CALENDAR },
                reminderMinutes = config[Keys.REMINDER_MINUTES]?.splitToList { it.toIntOrNull() }
                    ?: default.reminderMinutes,
                reminderHour = config[Keys.REMINDER_HOUR] ?: default.reminderHour,
                meetingReminderMinutes = config[Keys.MEETING_REMINDER_MINUTES]?.splitToList { it.toIntOrNull() }
                    ?: default.meetingReminderMinutes,
                categories = config[Keys.CATEGORIES]?.splitToList { AutoCalendarCategory.fromKey(it) }?.toSet()
                    ?: default.categories,
                intervalMinutes = config[Keys.INTERVAL_MINUTES] ?: default.intervalMinutes,
                includePaymentCode = config[Keys.INCLUDE_PAYMENT_CODE] ?: default.includePaymentCode,
                enabled = config[Keys.ENABLED] ?: default.enabled,
                allowedSenders = config[Keys.ALLOWED_SENDERS]?.splitToList { it }?.toSet() ?: default.allowedSenders,
                ignoredSenders = config[Keys.IGNORED_SENDERS]?.splitToList { it }?.toSet() ?: default.ignoredSenders,
            ).sanitized()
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

private fun <T : Any> String.splitToList(parse: (String) -> T?): List<T> =
    split(SEPARATOR).mapNotNull { part -> part.trim().takeIf { it.isNotEmpty() }?.let(parse) }
