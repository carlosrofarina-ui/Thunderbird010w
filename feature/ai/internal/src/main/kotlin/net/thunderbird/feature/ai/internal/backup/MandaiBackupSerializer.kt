package net.thunderbird.feature.ai.internal.backup

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

internal class BackupException(
    val failure: BackupFailure,
    cause: Throwable? = null,
) : Exception(failure.toString(), cause)

@OptIn(ExperimentalEncodingApi::class)
internal object BackupEncoding {
    fun encode(bytes: ByteArray): String = Base64.Default.encode(bytes)

    fun decode(text: String): ByteArray? = try {
        Base64.Default.decode(text)
    } catch (_: IllegalArgumentException) {
        null
    }
}

/**
 * Converts between the file/envelope JSON and the backup model. Unknown keys are ignored so a newer app can still
 * read an older file; the version check decides whether the app understands the whole file.
 */
internal class MandaiBackupSerializer(
    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    },
) {

    fun encodePayload(payload: BackupPayload): String = json.encodeToString(BackupPayload.serializer(), payload)

    fun decodePayload(text: String): BackupPayload = decode {
        json.decodeFromString(BackupPayload.serializer(), text)
    }

    fun encodeEnvelope(envelope: BackupEnvelope): String = json.encodeToString(BackupEnvelope.serializer(), envelope)

    fun decodeEnvelope(text: String): BackupEnvelope {
        val envelope = decode {
            json.decodeFromString(BackupEnvelope.serializer(), text)
        }

        if (envelope.format != MandaiBackupFormat.ID) {
            throw BackupException(BackupFailure.UnsupportedVersion)
        }
        if (envelope.version !in 1..MandaiBackupFormat.VERSION) {
            throw BackupException(BackupFailure.UnsupportedVersion)
        }

        return envelope
    }

    private fun <T> decode(block: () -> T): T = try {
        block()
    } catch (e: SerializationException) {
        throw BackupException(BackupFailure.InvalidFile, e)
    } catch (e: IllegalArgumentException) {
        throw BackupException(BackupFailure.InvalidFile, e)
    }
}
