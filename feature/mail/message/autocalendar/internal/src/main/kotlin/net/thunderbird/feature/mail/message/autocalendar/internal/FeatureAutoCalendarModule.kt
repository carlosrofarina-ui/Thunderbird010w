package net.thunderbird.feature.mail.message.autocalendar.internal

import android.content.Context
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntryStore
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarScanStore
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarSettingsRepository
import net.thunderbird.feature.mail.message.autocalendar.CalendarPermission
import net.thunderbird.feature.mail.message.autocalendar.CalendarWriter
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStore
import net.thunderbird.feature.mail.message.autocalendar.TaskScanStore
import net.thunderbird.feature.mail.message.autocalendar.TaskSettingsRepository
import org.koin.dsl.module

val featureAutoCalendarModule = module {
    single<AutoCalendarSettingsConfigStore> { DefaultAutoCalendarSettingsConfigStore(provider = get()) }
    single<AutoCalendarSettingsRepository> { DefaultAutoCalendarSettingsRepository(configStore = get()) }

    single<AutoCalendarEntryConfigStore> { DefaultAutoCalendarEntryConfigStore(provider = get()) }
    single<AutoCalendarEntryStore> { DefaultAutoCalendarEntryStore(configStore = get()) }

    single<AutoCalendarScanConfigStore> { DefaultAutoCalendarScanConfigStore(provider = get()) }
    single<AutoCalendarScanStore> { DefaultAutoCalendarScanStore(configStore = get()) }

    single<CalendarPermission> { AndroidCalendarPermission(context = get<Context>()) }
    single<CalendarWriter> { AndroidCalendarWriter(context = get<Context>(), permission = get()) }

    single<TaskSettingsConfigStore> { DefaultTaskSettingsConfigStore(provider = get()) }
    single<TaskSettingsRepository> { DefaultTaskSettingsRepository(configStore = get()) }

    single<TaskScanConfigStore> { DefaultTaskScanConfigStore(provider = get()) }
    single<TaskScanStore> { DefaultTaskScanStore(configStore = get()) }

    single<EmailTaskConfigStore> { DefaultEmailTaskConfigStore(provider = get()) }
    single<EmailTaskStore> { DefaultEmailTaskStore(configStore = get()) }
}
