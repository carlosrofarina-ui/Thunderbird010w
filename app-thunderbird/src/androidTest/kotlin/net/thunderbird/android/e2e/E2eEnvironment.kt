package net.thunderbird.android.e2e

/**
 * Valores fixos dos testes de ponta a ponta. Os "servidores" são falsos e não existe nenhum segredo real: o
 * GreenMail aceita estes usuários e o servidor de IA devolve sempre a mesma resposta.
 */
object E2eEnvironment {
    const val HOST = "10.0.2.2"
    const val IMAP_PORT = 3143
    const val SMTP_PORT = 3025

    const val AI_BASE_URL = "http://10.0.2.2:8099/v1"
    const val AI_MODEL = "fake-model"
    const val AI_API_KEY = "e2e-key"
    const val AI_SUMMARY_MARKER = "Resumo falso do MandAI"
    const val AI_CONSENT_ACCEPT = "Allow for this account"

    const val EMAIL = "mandai@exemplo.com.br"
    const val PASSWORD = "senha-mandai"
    const val SUBJECT = "Bem-vindo ao MandAI"
    const val REPLY_BODY = "Resposta automática do teste E2E."

    const val STARTUP_PREFERENCES = "mandai_startup_permissions"
}
