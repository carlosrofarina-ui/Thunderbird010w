package net.thunderbird.app.common.feature

import app.k9mail.feature.launcher.FeatureLauncherExternalContract
import app.k9mail.feature.launcher.di.featureLauncherModule
import net.thunderbird.app.common.feature.account.appCommonFeatureAccountModule
import net.thunderbird.app.common.feature.mail.appCommonFeatureMailModule
import net.thunderbird.feature.account.avatar.di.featureAccountAvatarModule
import net.thunderbird.feature.ai.internal.featureAiModule
import net.thunderbird.feature.diagnostics.internal.featureDiagnosticsModule
import net.thunderbird.feature.mail.message.autocalendar.internal.featureAutoCalendarModule
import net.thunderbird.feature.mail.message.composer.internal.featureMessageComposerModule
import net.thunderbird.feature.mail.message.followup.internal.featureMessageFollowUpModule
import net.thunderbird.feature.mail.message.pin.internal.featureMessagePinModule
import net.thunderbird.feature.mail.message.replytemplate.internal.featureReplyTemplateModule
import net.thunderbird.feature.mail.message.rule.internal.featureMailRuleModule
import net.thunderbird.feature.mail.message.senderlogo.internal.featureSenderLogoModule
import net.thunderbird.feature.mail.message.sendlater.internal.featureMessageSendLaterModule
import net.thunderbird.feature.mail.message.signature.internal.featureSignatureModule
import net.thunderbird.feature.mail.message.snooze.internal.featureMessageSnoozeModule
import net.thunderbird.feature.mail.message.subscription.internal.featureSubscriptionModule
import net.thunderbird.feature.navigation.drawer.api.NavigationDrawerExternalContract
import net.thunderbird.feature.thundermail.internal.common.inject.featureThundermailCommonModule
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

internal val appCommonFeatureModule = module {
    includes(appCommonFeatureMailModule)
    includes(appCommonFeatureAccountModule)
    includes(featureAccountAvatarModule)
    includes(featureAiModule)
    includes(featureDiagnosticsModule)
    includes(featureAutoCalendarModule)
    includes(featureMailRuleModule)
    includes(featureLauncherModule)
    includes(featureMessageComposerModule)
    includes(featureMessagePinModule)
    includes(featureReplyTemplateModule)
    includes(featureSignatureModule)
    includes(featureSenderLogoModule)
    includes(featureSubscriptionModule)
    includes(featureMessageSnoozeModule)
    includes(featureMessageSendLaterModule)
    includes(featureMessageFollowUpModule)
    includes(featureThundermailCommonModule)

    factory<FeatureLauncherExternalContract.MessageListLauncher> {
        MessageListLauncher(
            context = androidContext(),
        )
    }

    single<NavigationDrawerExternalContract.DrawerConfigLoader> {
        NavigationDrawerConfigLoader(drawerConfigManager = get(), featureFlagProvider = get())
    }

    single<NavigationDrawerExternalContract.DrawerConfigWriter> {
        NavigationDrawerConfigWriter(get())
    }
}
