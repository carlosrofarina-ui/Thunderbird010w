package net.thunderbird.feature.ai.internal.usage

import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

internal interface AiUsageRepository {
    suspend fun record(entry: AiUsageEntry)

    suspend fun totals(nowMillis: Long, zoneId: ZoneId): AiUsageTotals

    suspend fun clear()

    /** Every stored call, oldest first. Read-only; the weekly report sums them by week. */
    suspend fun entries(): List<AiUsageEntry> = emptyList()

    suspend fun warnedMonth(): String?

    suspend fun markWarnedMonth(month: String)
}

internal class DefaultAiUsageRepository(
    private val configStore: AiUsageConfigStore,
) : AiUsageRepository {

    private val json = Json {
        ignoreUnknownKeys = true
    }
    private val serializer = ListSerializer(AiUsageEntry.serializer())

    override suspend fun record(entry: AiUsageEntry) {
        configStore.update { current ->
            val config = current ?: AiUsageConfig()
            val entries = decode(config.recordsJson)
            val updated = (entries + entry).takeLast(MAX_ENTRIES)
            config.copy(recordsJson = json.encodeToString(serializer, updated))
        }
    }

    override suspend fun totals(nowMillis: Long, zoneId: ZoneId): AiUsageTotals {
        val month = YearMonth.from(Instant.ofEpochMilli(nowMillis).atZone(zoneId))
        val entries = decode(configStore.config.first().recordsJson)
            .filter { YearMonth.from(Instant.ofEpochMilli(it.timestampMillis).atZone(zoneId)) == month }

        val byPurpose = entries
            .groupBy { it.purpose }
            .map { (purpose, purposeEntries) ->
                AiUsagePurposeTotal(
                    purpose = purpose,
                    costUsd = purposeEntries.sumOf { it.costUsd },
                    calls = purposeEntries.size,
                )
            }
            .sortedByDescending { it.costUsd }

        val byDay = entries
            .groupBy { Instant.ofEpochMilli(it.timestampMillis).atZone(zoneId).toLocalDate().toEpochDay() }
            .map { (epochDay, dayEntries) -> AiUsageDayTotal(epochDay, dayEntries.sumOf { it.costUsd }) }
            .sortedByDescending { it.epochDay }

        return AiUsageTotals(
            totalUsd = entries.sumOf { it.costUsd },
            byPurpose = byPurpose,
            byDay = byDay,
        )
    }

    override suspend fun entries(): List<AiUsageEntry> = decode(configStore.config.first().recordsJson)

    override suspend fun clear() {
        configStore.update { current ->
            (current ?: AiUsageConfig()).copy(recordsJson = "[]")
        }
    }

    override suspend fun warnedMonth(): String? {
        return configStore.config.first().warnedMonth.takeIf { it.isNotEmpty() }
    }

    override suspend fun markWarnedMonth(month: String) {
        configStore.update { current ->
            (current ?: AiUsageConfig()).copy(warnedMonth = month)
        }
    }

    private fun decode(recordsJson: String): List<AiUsageEntry> {
        return try {
            json.decodeFromString(serializer, recordsJson)
        } catch (_: SerializationException) {
            emptyList()
        } catch (_: IllegalArgumentException) {
            emptyList()
        }
    }

    private companion object {
        const val MAX_ENTRIES = 2000
    }
}
