package app.k9mail.feature.launcher

import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import app.k9mail.feature.account.edit.navigation.AccountEditRoute
import app.k9mail.feature.account.setup.navigation.AccountSetupRoute
import app.k9mail.feature.onboarding.main.navigation.OnboardingRoute
import net.thunderbird.core.featureflag.navigation.RemoteFeatureFlagRoute
import net.thunderbird.feature.account.AccountId
import net.thunderbird.feature.account.settings.api.AccountSettingsRoute
import net.thunderbird.feature.ai.navigation.AiSettingsRoute
import net.thunderbird.feature.ai.navigation.AutoCalendarRoute
import net.thunderbird.feature.ai.navigation.CopilotRoute
import net.thunderbird.feature.ai.navigation.DailyBriefingRoute
import net.thunderbird.feature.ai.navigation.FocusRoute
import net.thunderbird.feature.ai.navigation.MandaiBackupRoute
import net.thunderbird.feature.ai.navigation.WeeklyReportRoute
import net.thunderbird.feature.debug.settings.navigation.SecretDebugSettingsRoute
import net.thunderbird.feature.diagnostics.navigation.DiagnosticsRoute
import net.thunderbird.feature.funding.api.FundingRoute
import net.thunderbird.feature.mail.message.signature.navigation.SignatureSettingsRoute
import net.thunderbird.feature.mail.message.subscription.navigation.SubscriptionsRoute
import net.thunderbird.feature.navigation.changelog.api.ChangeLogMode
import net.thunderbird.feature.navigation.changelog.api.ChangelogRoute

sealed class FeatureLauncherTarget(
    val deepLinkUri: Uri,
    val flags: Int? = null,
) {
    data class AccountEditIncomingSettings(val accountId: AccountId) : FeatureLauncherTarget(
        deepLinkUri = AccountEditRoute.IncomingServerSettings(accountId.toString()).route().toUri(),
    )

    data class AccountEditOutgoingSettings(val accountId: AccountId) : FeatureLauncherTarget(
        deepLinkUri = AccountEditRoute.OutgoingServerSettings(accountId.toString()).route().toUri(),
    )

    data object AccountSetup : FeatureLauncherTarget(
        deepLinkUri = AccountSetupRoute.AccountSetup().route().toUri(),
    )

    data class AccountSettings(val accountId: AccountId) : FeatureLauncherTarget(
        deepLinkUri = AccountSettingsRoute.GeneralSettings(accountId.toString()).route().toUri(),
    )

    data class AccountReadingMailSettings(val accountId: AccountId) : FeatureLauncherTarget(
        deepLinkUri = AccountSettingsRoute.ReadingMailSettings(accountId.toString()).route().toUri(),
    )

    data class AccountSyncAndNotifications(val accountId: AccountId) : FeatureLauncherTarget(
        deepLinkUri = AccountSettingsRoute.SyncAndNotificationSettings(accountId.toString()).route().toUri(),
    )

    data class AccountFetchingMailSettings(val accountId: AccountId) : FeatureLauncherTarget(
        deepLinkUri = AccountSettingsRoute.FetchingMailSettings(accountId.toString()).route().toUri(),
    )

    data class AccountSendingMailSettings(val accountId: AccountId) : FeatureLauncherTarget(
        deepLinkUri = AccountSettingsRoute.SendingMailSettings(accountId.toString()).route().toUri(),
    )

    data class AccountCompositionSettings(val accountUuid: String) : FeatureLauncherTarget(
        deepLinkUri = AccountSettingsRoute.CompositionSettings(accountUuid).route().toUri(),
    )

    data class AccountManageIdentities(val accountUuid: String) : FeatureLauncherTarget(
        deepLinkUri = AccountSettingsRoute.ManageIdentities(accountUuid).route().toUri(),
    )

    data class AccountAdvancedFetchingMailSettings(val accountId: AccountId) : FeatureLauncherTarget(
        deepLinkUri = AccountSettingsRoute.AdvancedFetchingMailSettings(accountId.toString()).route().toUri(),
    )

    data class AccountSearchSettings(val accountId: AccountId) : FeatureLauncherTarget(
        deepLinkUri = AccountSettingsRoute.SearchSettings(accountId.toString()).route().toUri(),
    )

    data object Funding : FeatureLauncherTarget(
        deepLinkUri = FundingRoute.Contribution.route().toUri(),
    )

    data class Changelog(val changeLogMode: ChangeLogMode) : FeatureLauncherTarget(
        deepLinkUri = ChangelogRoute(changeLogMode = changeLogMode).route().toUri(),
    )

    data object Onboarding : FeatureLauncherTarget(
        deepLinkUri = OnboardingRoute.Onboarding().route().toUri(),
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK,
    )

    data object SecretDebugSettingsNotification : FeatureLauncherTarget(
        deepLinkUri = SecretDebugSettingsRoute(tab = SecretDebugSettingsRoute.Tab.Notification).route().toUri(),
    )

    data object SecretDebugSettingsFeatureFlag : FeatureLauncherTarget(
        deepLinkUri = SecretDebugSettingsRoute(tab = SecretDebugSettingsRoute.Tab.FeatureFlag).route().toUri(),
    )

    data object RemoteFeatureFlag : FeatureLauncherTarget(deepLinkUri = RemoteFeatureFlagRoute.route().toUri())

    data object AiSettings : FeatureLauncherTarget(deepLinkUri = AiSettingsRoute.route().toUri())

    data object AutoCalendarSettings : FeatureLauncherTarget(deepLinkUri = AutoCalendarRoute.Settings.route().toUri())

    data object AutoCalendarHistory : FeatureLauncherTarget(deepLinkUri = AutoCalendarRoute.History.route().toUri())

    data object Copilot : FeatureLauncherTarget(deepLinkUri = CopilotRoute.route().toUri())

    data object DailyBriefing : FeatureLauncherTarget(deepLinkUri = DailyBriefingRoute.route().toUri())

    data object WeeklyReport : FeatureLauncherTarget(deepLinkUri = WeeklyReportRoute.route().toUri())

    data object Diagnostics : FeatureLauncherTarget(deepLinkUri = DiagnosticsRoute.route().toUri())

    data object FocusMode : FeatureLauncherTarget(deepLinkUri = FocusRoute.route().toUri())

    data object MandaiBackup : FeatureLauncherTarget(deepLinkUri = MandaiBackupRoute.route().toUri())

    data object Subscriptions : FeatureLauncherTarget(deepLinkUri = SubscriptionsRoute.basePath.toUri())

    data object SignatureSettings : FeatureLauncherTarget(deepLinkUri = SignatureSettingsRoute.basePath.toUri())
}
