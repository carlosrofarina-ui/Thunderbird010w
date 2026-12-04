package net.thunderbird.feature.ai.internal.focus

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import kotlin.test.Test
import net.thunderbird.feature.ai.copilot.FrequentCorrespondent

class VipSuggesterTest {

    private fun person(email: String, count: Int) = FrequentCorrespondent(email, "", count)

    @Test
    fun `should rank by count and skip current vips and one-off senders`() {
        val result = VipSuggester.suggest(
            correspondents = listOf(
                person("a@x.com", 3),
                person("boss@x.com", 9),
                person("b@x.com", 1),
                person("c@x.com", 5),
            ),
            currentVips = setOf("Boss@X.com"),
        )

        assertThat(result.map { it.email }).containsExactly("c@x.com", "a@x.com")
    }

    @Test
    fun `should respect the limit and return nothing for an empty list`() {
        val many = (1..20).map { person("p$it@x.com", 10 + it) }

        assertThat(VipSuggester.suggest(many, emptySet(), limit = 3).map { it.email })
            .containsExactly("p20@x.com", "p19@x.com", "p18@x.com")
        assertThat(VipSuggester.suggest(emptyList(), emptySet())).isEmpty()
    }
}
