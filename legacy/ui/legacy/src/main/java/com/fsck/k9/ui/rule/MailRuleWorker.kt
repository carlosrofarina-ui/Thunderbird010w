package com.fsck.k9.ui.rule

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlin.coroutines.cancellation.CancellationException
import net.thunderbird.feature.ai.AiFeature
import net.thunderbird.feature.ai.AiFeatureAvailability
import net.thunderbird.feature.mail.message.rule.MailRuleStore
import net.thunderbird.feature.mail.message.rule.RuleEngine
import net.thunderbird.legacy.logging.Log

private const val TAG = "MailRuleWorker"

/**
 * Periodic check that applies the enabled rules to new Inbox messages. Reads the local database only; only a rule
 * with a semantic category uses the network, and only after the account consent.
 *
 * IMPORTANT: K9WorkerFactory only builds workers from the `com.fsck.k9` package. Keep this class there, and keep
 * its name: queued work refers to it by name.
 */
class MailRuleWorker(
    context: Context,
    parameters: WorkerParameters,
    private val availability: AiFeatureAvailability,
    private val ruleStore: MailRuleStore,
    private val engine: RuleEngine,
) : CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result {
        if (!availability.isAvailable(AiFeature.Rules)) return Result.success()
        return runScanIfNeeded()
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun runScanIfNeeded(): Result {
        val rules = ruleStore.getAll()
        if (rules.none { it.isEnabled && it.conditions.isUsable }) return Result.success()
        return try {
            val summary = engine.applyNew()
            // Counts only, never message data.
            Log.v(TAG, "scanned=%d applied=%d", summary.scanned, summary.applied)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "rule scan failed: %s", e.javaClass.simpleName)
            Result.retry()
        }
    }

    companion object {
        const val WORK_NAME = "mail_rule_scan"
    }
}
