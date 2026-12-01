package net.thunderbird.feature.ai.internal.thread

/**
 * A conversation summary split into its sections. Empty strings mean the section was not given.
 */
internal data class ParsedThreadSummary(
    val summary: String,
    val decisions: String,
    val pending: String,
    val owners: String,
)

/**
 * Reads the `[SECTION]` format asked in [ThreadSummaryPrompt.INSTRUCTION]. Models sometimes translate the markers,
 * so the Portuguese names are accepted too. An answer without markers becomes the summary as is.
 */
internal object ThreadSummaryParser {

    private enum class Section { Summary, Decisions, Pending, Owners }

    private val markerRegex = Regex("""^\s*\[([^\]]+)]\s*(.*)$""")

    private val sectionNames = mapOf(
        "SUMMARY" to Section.Summary,
        "RESUMO" to Section.Summary,
        "DECISIONS" to Section.Decisions,
        "DECISÕES" to Section.Decisions,
        "DECISOES" to Section.Decisions,
        "PENDING" to Section.Pending,
        "PENDÊNCIAS" to Section.Pending,
        "PENDENCIAS" to Section.Pending,
        "OWNERS" to Section.Owners,
        "RESPONSÁVEIS" to Section.Owners,
        "RESPONSAVEIS" to Section.Owners,
    )

    fun parse(raw: String): ParsedThreadSummary {
        val sections = Section.entries.associateWith { StringBuilder() }
        var current = Section.Summary
        var foundMarker = false

        for (line in raw.lines()) {
            val match = markerRegex.matchEntire(line)
            val section = match?.groupValues?.get(1)?.trim()?.uppercase()?.let(sectionNames::get)
            if (section != null) {
                foundMarker = true
                current = section
                val rest = match.groupValues[2]
                if (rest.isNotBlank()) sections.getValue(current).appendLine(rest)
            } else {
                sections.getValue(current).appendLine(line)
            }
        }

        if (!foundMarker) {
            return ParsedThreadSummary(summary = raw.trim(), decisions = "", pending = "", owners = "")
        }

        return ParsedThreadSummary(
            summary = sections.getValue(Section.Summary).toString().trim(),
            decisions = sections.getValue(Section.Decisions).toString().trim(),
            pending = sections.getValue(Section.Pending).toString().trim(),
            owners = sections.getValue(Section.Owners).toString().trim(),
        )
    }
}
