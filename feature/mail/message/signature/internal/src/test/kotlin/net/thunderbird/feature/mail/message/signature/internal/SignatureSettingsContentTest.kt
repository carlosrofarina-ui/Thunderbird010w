package net.thunderbird.feature.mail.message.signature.internal

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.k9mail.core.ui.compose.testing.ComposeTest
import app.k9mail.core.ui.compose.testing.onNodeWithTag
import app.k9mail.core.ui.compose.testing.onNodeWithText
import app.k9mail.core.ui.compose.testing.setContentWithTheme
import assertk.assertThat
import assertk.assertions.isEqualTo
import kotlin.test.Test
import net.thunderbird.feature.mail.message.signature.Signature
import net.thunderbird.feature.mail.message.signature.SignatureAccount
import net.thunderbird.feature.mail.message.signature.SignatureCatalog
import net.thunderbird.feature.mail.message.signature.SignatureIdentity
import net.thunderbird.feature.mail.message.signature.SignatureRule

internal class SignatureSettingsContentTest : ComposeTest() {

    private val state = SignatureSettingsContract.State(
        accounts = listOf(
            SignatureAccount(
                id = "account-1",
                name = "Ana",
                identities = listOf(SignatureIdentity("ana@x.com", "Ana", false)),
            ),
        ),
        selectedAccountId = "account-1",
        catalog = SignatureCatalog(
            signatures = listOf(
                Signature("padrao", "Padrão", "Ana"),
                Signature("interna", "Interna", "Ana - Empresa"),
            ),
            rules = listOf(SignatureRule("rule", "empresa.com.br", "interna")),
        ),
        isLoading = false,
    )

    @Test
    fun `should show the signatures and ask for a new one`() {
        val events = mutableListOf<SignatureSettingsContract.Event>()
        setContentWithTheme {
            SignatureSettingsContent(state = state, onEvent = { events += it })
        }

        onNodeWithText("Padrão").performScrollTo().assertIsDisplayed()
        onNodeWithText("Interna").performScrollTo().assertIsDisplayed()
        onNodeWithTag(SignatureTestTags.NEW_SIGNATURE).performScrollTo().assertIsDisplayed().performClick()

        assertThat(events).isEqualTo(listOf(SignatureSettingsContract.Event.OnNewSignature))
    }

    @Test
    fun `should show the rule with its signature`() {
        setContentWithTheme {
            SignatureSettingsContent(state = state, onEvent = {})
        }

        onNodeWithText("empresa.com.br → Interna").performScrollTo().assertIsDisplayed()
        onNodeWithTag(SignatureTestTags.NEW_RULE).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `should show the ai switch`() {
        setContentWithTheme {
            SignatureSettingsContent(state = state, onEvent = {})
        }

        onNodeWithTag(SignatureTestTags.AI_SWITCH).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `should show the editor when editing a signature`() {
        val editing = state.copy(
            signatureDraft = SignatureSettingsContract.SignatureDraft(
                id = "interna",
                name = "Interna",
                body = "Ana - Empresa",
                isHtml = true,
            ),
        )
        setContentWithTheme {
            SignatureSettingsContent(state = editing, onEvent = {})
        }

        onNodeWithTag(SignatureTestTags.SAVE_SIGNATURE).performScrollTo().assertIsDisplayed()
    }
}
