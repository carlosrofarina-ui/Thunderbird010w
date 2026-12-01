package net.thunderbird.app.common.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlin.coroutines.cancellation.CancellationException
import net.thunderbird.feature.widget.mandai.MandaiWidget
import net.thunderbird.legacy.logging.Log

/**
 * Periodic refresh of the MandAI home screen widget. Only local data is read.
 *
 * IMPORTANT: K9WorkerFactory only builds workers from the `com.fsck.k9` or `net.thunderbird.app.common` packages.
 * Keep this class in that package; the name is stored in queued work.
 */
class MandaiWidgetRefreshWorker(
    context: Context,
    parameters: WorkerParameters,
) : CoroutineWorker(context, parameters) {

    @Suppress("TooGenericExceptionCaught")
    override suspend fun doWork(): Result {
        return try {
            MandaiWidget().updateAll(applicationContext)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "widget refresh failed: %s", e.javaClass.simpleName)
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "MandaiWidgetRefreshWorker"
    }
}
