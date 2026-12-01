package net.thunderbird.feature.mail.message.rule.internal

import net.thunderbird.feature.mail.message.rule.MailRuleStore
import net.thunderbird.feature.mail.message.rule.RuleEngine
import net.thunderbird.feature.mail.message.rule.RuleHistoryStore
import net.thunderbird.feature.mail.message.rule.RuleScanStore
import org.koin.dsl.module

val featureMailRuleModule = module {
    single<MailRuleConfigStore> { DefaultMailRuleConfigStore(provider = get()) }
    single<MailRuleStore> { DefaultMailRuleStore(configStore = get()) }

    single<RuleHistoryConfigStore> { DefaultRuleHistoryConfigStore(provider = get()) }
    single<RuleHistoryStore> { DefaultRuleHistoryStore(configStore = get()) }

    single<RuleScanConfigStore> { DefaultRuleScanConfigStore(provider = get()) }
    single<RuleScanStore> { DefaultRuleScanStore(configStore = get()) }

    single {
        RuleEngine(
            mailbox = get(),
            ruleStore = get(),
            scanStore = get(),
            historyStore = get(),
            executor = get(),
            classifier = get(),
        )
    }
}
