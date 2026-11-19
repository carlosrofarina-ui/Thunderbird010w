package net.thunderbird.feature.mail.message.replytemplate.internal

import net.thunderbird.feature.mail.message.replytemplate.ReplyTemplateStore
import org.koin.dsl.module

val featureReplyTemplateModule = module {
    single<ReplyTemplateConfigStore> { DefaultReplyTemplateConfigStore(provider = get()) }
    single<ReplyTemplateStore> { DefaultReplyTemplateStore(configStore = get()) }
}
