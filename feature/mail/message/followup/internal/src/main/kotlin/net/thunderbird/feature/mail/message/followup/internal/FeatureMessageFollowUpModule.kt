package net.thunderbird.feature.mail.message.followup.internal

import net.thunderbird.feature.mail.message.followup.FollowUpReminderStore
import org.koin.dsl.module

val featureMessageFollowUpModule = module {
    single<FollowUpConfigStore> { DefaultFollowUpConfigStore(provider = get()) }
    single<FollowUpReminderStore> { DefaultFollowUpReminderStore(configStore = get()) }
}
