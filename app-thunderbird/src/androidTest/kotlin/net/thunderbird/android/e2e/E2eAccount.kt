package net.thunderbird.android.e2e

import android.content.Context
import app.k9mail.feature.account.common.domain.entity.Account
import app.k9mail.feature.account.common.domain.entity.AccountOptions
import app.k9mail.feature.account.setup.AccountSetupExternalContract
import com.fsck.k9.mail.AuthType
import com.fsck.k9.mail.ConnectionSecurity
import com.fsck.k9.mail.ServerSettings
import kotlinx.coroutines.runBlocking
import net.thunderbird.core.android.account.LegacyAccountManager
import net.thunderbird.feature.account.AccountId
import net.thunderbird.feature.account.AccountIdFactory
import net.thunderbird.feature.account.usecase.GetDefaultAccountId
import org.koin.core.context.GlobalContext

/**
 * Cria a conta uma única vez, pelo mesmo caso de uso que a tela de configuração de conta usa. Assim o app fala
 * IMAP e SMTP de verdade com o GreenMail, sem precisar percorrer o assistente de conta (que é coberto pelos testes
 * de tela existentes).
 */
fun ensureE2eAccount(): AccountId {
    val koin = GlobalContext.get()
    koin.get<GetDefaultAccountId>()()?.let { existingAccountId ->
        koin.get<LegacyAccountManager>().updateSync(existingAccountId) { it.copy(isUploadSentMessages = false) }
        return existingAccountId
    }

    val creator = koin.get<AccountSetupExternalContract.AccountCreator>()
    val account = Account(
        id = AccountIdFactory.create(),
        emailAddress = E2eEnvironment.EMAIL,
        incomingServerSettings = ServerSettings(
            type = "imap",
            host = E2eEnvironment.HOST,
            port = E2eEnvironment.IMAP_PORT,
            connectionSecurity = ConnectionSecurity.NONE,
            authenticationType = AuthType.PLAIN,
            username = E2eEnvironment.EMAIL,
            password = E2eEnvironment.PASSWORD,
            clientCertificateAlias = null,
        ),
        outgoingServerSettings = ServerSettings(
            type = "smtp",
            host = E2eEnvironment.HOST,
            port = E2eEnvironment.SMTP_PORT,
            connectionSecurity = ConnectionSecurity.NONE,
            authenticationType = AuthType.PLAIN,
            username = E2eEnvironment.EMAIL,
            password = E2eEnvironment.PASSWORD,
            clientCertificateAlias = null,
        ),
        authorizationState = null,
        specialFolderSettings = null,
        options = AccountOptions(
            accountName = "MandAI E2E",
            displayName = "MandAI E2E",
            emailSignature = null,
            // -1 dispara uma checagem de e-mail assim que a conta termina de ser criada.
            checkFrequencyInMinutes = -1,
            messageDisplayCount = 25,
            showNotification = false,
        ),
    )

    val accountId = when (val result = runBlocking { creator.createAccount(account) }) {
        is AccountSetupExternalContract.AccountCreator.AccountCreatorResult.Success -> result.accountId

        is AccountSetupExternalContract.AccountCreator.AccountCreatorResult.Error ->
            error("Could not create the E2E account: ${result.message}")
    }

    // O GreenMail não recebe o papel de "Enviados" automático; sem desligar o upload o app abre o aviso de pasta
    // de enviados ausente e não manda a mensagem. O teste verifica a entrega por SMTP, não a cópia em Enviados.
    koin.get<LegacyAccountManager>().updateSync(accountId) { it.copy(isUploadSentMessages = false) }

    return accountId
}

/**
 * O app pede notificação e isenção de bateria uma vez por instalação. Os diálogos do sistema atrapalham o teste,
 * então marcamos as duas perguntas como já feitas antes de abrir a tela principal.
 */
fun skipStartupDialogs(context: Context) {
    context.getSharedPreferences(E2eEnvironment.STARTUP_PREFERENCES, Context.MODE_PRIVATE)
        .edit()
        .putBoolean("asked_notifications", true)
        .putBoolean("asked_battery", true)
        .apply()
}
