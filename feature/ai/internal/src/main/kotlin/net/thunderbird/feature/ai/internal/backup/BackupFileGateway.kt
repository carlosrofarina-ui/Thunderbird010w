package net.thunderbird.feature.ai.internal.backup

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Reads and writes the backup file chosen by the user through the Storage Access Framework. Kept behind an interface so
 * the ViewModel can be tested without Android.
 */
internal interface BackupFileGateway {
    suspend fun read(uri: String): String

    suspend fun write(uri: String, content: String)
}

internal class AndroidBackupFileGateway(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : BackupFileGateway {

    private val contentResolver: ContentResolver = context.contentResolver

    override suspend fun read(uri: String): String = withContext(ioDispatcher) {
        try {
            val inputStream = contentResolver.openInputStream(Uri.parse(uri))
                ?: throw BackupException(BackupFailure.IoError)
            inputStream.use { readLimited(it) }.toString(Charsets.UTF_8)
        } catch (e: BackupException) {
            throw e
        } catch (e: IOException) {
            throw BackupException(BackupFailure.IoError, e)
        } catch (e: SecurityException) {
            throw BackupException(BackupFailure.IoError, e)
        }
    }

    override suspend fun write(uri: String, content: String) = withContext(ioDispatcher) {
        try {
            val outputStream = contentResolver.openOutputStream(Uri.parse(uri), "wt")
                ?: throw BackupException(BackupFailure.IoError)
            outputStream.use { it.write(content.toByteArray(Charsets.UTF_8)) }
        } catch (e: BackupException) {
            throw e
        } catch (e: IOException) {
            throw BackupException(BackupFailure.IoError, e)
        } catch (e: SecurityException) {
            throw BackupException(BackupFailure.IoError, e)
        }
    }

    private fun readLimited(inputStream: java.io.InputStream): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(BUFFER_BYTES)
        var total = 0
        while (true) {
            val read = inputStream.read(buffer)
            if (read < 0) break
            total += read
            if (total > MandaiBackupFormat.MAX_FILE_BYTES) {
                throw BackupException(BackupFailure.IoError)
            }
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private companion object {
        const val BUFFER_BYTES = 8192
    }
}
