package com.fsck.k9.ui.focus

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/**
 * Posts the exit summary once focus is over. It does nothing while focus is still active.
 *
 * IMPORTANT: K9WorkerFactory only builds workers from the `com.fsck.k9` package. Keep this class there, and keep
 * its name: queued work refers to it by name.
 */
class FocusEndWorker(
    context: Context,
    parameters: WorkerParameters,
    private val exitNotifier: FocusExitNotifier,
) : CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result {
        exitNotifier.notifyIfEnded(System.currentTimeMillis())
        return Result.success()
    }
}
