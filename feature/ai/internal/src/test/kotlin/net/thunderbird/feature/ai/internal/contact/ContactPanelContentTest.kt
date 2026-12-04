package net.thunderbird.feature.ai.internal.contact

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.k9mail.core.ui.compose.testing.ComposeTest
import app.k9mail.core.ui.compose.testing.onNodeWithTag
import app.k9mail.core.ui.compose.testing.setContentWithTheme
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import java.time.ZoneId
import kotlin.test.Test
import net.thunderbird.feature.ai.contact.ContactStats
import net.thunderbird.feature.ai.internal.contact.ContactPanelContract.Event
import net.thunderbird.feature.ai.internal.contact.ContactPanelContract.State

internal class ContactPanelContentTest : ComposeTest() {

    private val stats = ContactStats(
        exchanged = 7,
        lastContactMillis = 1_700_000_000_000,
        myAverageResponseMillis = 3 * 60 * 60 * 1000L,
        theirAverageResponseMillis = null,
        waitingOnThem = 2,
        waitingOnMe = 0,
        overdueFollowUps = 1,
    )

    private fun show(
        state: State,
        events: MutableList<Event> = mutableListOf(),
        actions: MutableList<String> = mutableListOf(),
        address: String = "ana@empresa.com.br",
    ) = setContentWithTheme {
        ContactPanelContent(
            state = state,
            address = address,
            displayName = "Ana Souza",
            logo = null,
            zoneId = ZoneId.of("UTC"),
            onEvent = { events += it },
            onCompose = { actions += "compose" },
            onSearch = { actions += "search" },
            onAddToContacts = { actions += "add" },
        )
    }

    @Test
    fun `shows name, address and the company taken from the domain`() {
        show(State(isLoading = false, stats = stats))

        onNodeWithTag(ContactPanelTestTags.NAME).assertIsDisplayed()
        onNodeWithTag(ContactPanelTestTags.EMAIL).assertIsDisplayed()
        onNodeWithTag(ContactPanelTestTags.COMPANY).assertIsDisplayed()
        onNodeWithTag(ContactPanelTestTags.STATS).assertIsDisplayed()
    }

    @Test
    fun `a free mail provider has no company line`() {
        show(State(isLoading = false, stats = stats), address = "ana@gmail.com")

        onNodeWithTag(ContactPanelTestTags.COMPANY).assertDoesNotExist()
    }

    @Test
    fun `no history says so and offers no summary`() {
        show(State(isLoading = false, stats = ContactStatsEmpty))

        onNodeWithTag(ContactPanelTestTags.NO_HISTORY).assertIsDisplayed()
        onNodeWithTag(ContactPanelTestTags.SUMMARIZE).assertDoesNotExist()
    }

    @Test
    fun `summarize asks the view model for the summary`() {
        val events = mutableListOf<Event>()
        show(State(isLoading = false, stats = stats, canSummarize = true), events)

        onNodeWithTag(ContactPanelTestTags.SUMMARIZE).performScrollTo().assertIsDisplayed().performClick()

        assertThat(events).containsExactly(Event.OnSummarize)
    }

    @Test
    fun `a saved summary shows its text and a refresh button`() {
        val events = mutableListOf<Event>()
        val saved = ContactSummary("Parceira antiga", 5)
        show(State(isLoading = false, stats = stats, canSummarize = true, summary = saved), events)

        onNodeWithTag(ContactPanelTestTags.SUMMARY).performScrollTo().assertIsDisplayed()
        onNodeWithTag(ContactPanelTestTags.SUMMARIZE).assertDoesNotExist()
        onNodeWithTag(ContactPanelTestTags.REFRESH).performScrollTo().performClick()

        assertThat(events).containsExactly(Event.OnRefresh)
    }

    @Test
    fun `missing consent shows the allow button`() {
        val events = mutableListOf<Event>()
        show(State(isLoading = false, stats = stats, canSummarize = true, needsConsent = true), events)

        onNodeWithTag(ContactPanelTestTags.CONSENT).performScrollTo().assertIsDisplayed()
        onNodeWithTag(ContactPanelTestTags.CONSENT_ALLOW).performScrollTo().performClick()

        assertThat(events).containsExactly(Event.OnGrantConsent)
    }

    @Test
    fun `vip row shows the state and the toggle button`() {
        val events = mutableListOf<Event>()
        show(State(isLoading = false, stats = stats, isVip = false), events)

        onNodeWithTag(ContactPanelTestTags.VIP).performScrollTo().assertIsDisplayed()
        onNodeWithTag(ContactPanelTestTags.VIP_TOGGLE).performScrollTo().performClick()

        assertThat(events).containsExactly(Event.OnToggleVip)
    }

    @Test
    fun `no vip row when focus mode is off`() {
        show(State(isLoading = false, stats = stats, isVip = null))

        onNodeWithTag(ContactPanelTestTags.VIP).assertDoesNotExist()
    }

    @Test
    fun `quick actions call back`() {
        val actions = mutableListOf<String>()
        show(State(isLoading = false, stats = stats), actions = actions)

        onNodeWithTag(ContactPanelTestTags.COMPOSE).performScrollTo().performClick()
        onNodeWithTag(ContactPanelTestTags.SEARCH).performScrollTo().performClick()
        onNodeWithTag(ContactPanelTestTags.ADD).performScrollTo().performClick()

        assertThat(actions).containsExactly("compose", "search", "add")
    }

    @Test
    fun `durations are written in the largest whole unit`() {
        assertThat(ContactIdentity.durationParts(30 * 60_000L)).isEqualTo(30 to ContactIdentity.Unit.Minutes)
        assertThat(ContactIdentity.durationParts(5 * 3_600_000L)).isEqualTo(5 to ContactIdentity.Unit.Hours)
        assertThat(ContactIdentity.durationParts(49 * 3_600_000L)).isEqualTo(2 to ContactIdentity.Unit.Days)
    }

    private companion object {
        val ContactStatsEmpty = ContactStats(0, null, null, null, 0, 0, 0)
    }
}
