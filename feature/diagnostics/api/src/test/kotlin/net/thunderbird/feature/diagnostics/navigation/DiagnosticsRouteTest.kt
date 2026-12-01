package net.thunderbird.feature.diagnostics.navigation

import assertk.assertThat
import assertk.assertions.isEqualTo
import org.junit.Test

class DiagnosticsRouteTest {

    @Test
    fun `route should use the diagnostics deep link`() {
        assertThat(DiagnosticsRoute.route()).isEqualTo("app://diagnostics")
        assertThat(DiagnosticsRoute.basePath).isEqualTo("app://diagnostics")
    }
}
