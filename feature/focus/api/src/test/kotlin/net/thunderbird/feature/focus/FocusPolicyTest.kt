package net.thunderbird.feature.focus

import assertk.assertThat
import assertk.assertions.isEqualTo
import kotlin.test.Test

class FocusPolicyTest {

    private val vips = setOf("boss@empresa.com")

    @Test
    fun `should normalize case and plus tags`() {
        assertThat(FocusPolicy.normalizeAddress("  Boss+news@Empresa.COM ")).isEqualTo("boss@empresa.com")
    }

    @Test
    fun `should deliver a vip regardless of case and tag`() {
        assertThat(FocusPolicy.decide("BOSS+x@empresa.com", vips, focusActive = true))
            .isEqualTo(FocusDecision.Deliver)
    }

    @Test
    fun `should hold other senders while focus is active`() {
        assertThat(FocusPolicy.decide("alguem@outro.com", vips, focusActive = true)).isEqualTo(FocusDecision.Hold)
    }

    @Test
    fun `should deliver everyone when focus is not active`() {
        assertThat(FocusPolicy.decide("alguem@outro.com", vips, focusActive = false))
            .isEqualTo(FocusDecision.Deliver)
    }

    @Test
    fun `should not match a display name as a vip`() {
        assertThat(FocusPolicy.decide("boss@empresa.com.evil.com", vips, focusActive = true))
            .isEqualTo(FocusDecision.Hold)
    }
}
