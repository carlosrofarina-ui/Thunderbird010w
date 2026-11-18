package net.thunderbird.feature.mail.message.senderlogo.internal

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * Keeps downloaded logos in the app's cache directory, and remembers domains without a logo so the network isn't
 * asked again for a while. Android may clear this cache at any time; it's rebuilt on demand.
 */
internal class SenderLogoDiskCache(
    private val directory: File,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    sealed interface Entry {
        data class Logo(val bitmap: Bitmap) : Entry
        data object NoLogo : Entry
    }

    @Suppress("ReturnCount")
    fun get(domain: String): Entry? {
        val logoFile = logoFile(domain)
        if (logoFile.exists() && isFresh(logoFile, LOGO_MAX_AGE_MILLIS)) {
            BitmapFactory.decodeFile(logoFile.path)?.let { return Entry.Logo(it) }
        }

        val missFile = missFile(domain)
        if (missFile.exists() && isFresh(missFile, NO_LOGO_MAX_AGE_MILLIS)) return Entry.NoLogo

        return null
    }

    fun putLogo(domain: String, bitmap: Bitmap) {
        try {
            directory.mkdirs()
            val temp = File(directory, "${key(domain)}.tmp")
            temp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, it) }
            temp.renameTo(logoFile(domain))
            missFile(domain).delete()
        } catch (ignored: IOException) {
            // Caching is best effort.
        }
    }

    fun putNoLogo(domain: String) {
        try {
            directory.mkdirs()
            missFile(domain).writeText("")
            missFile(domain).setLastModified(clock())
        } catch (ignored: IOException) {
            // Caching is best effort.
        }
    }

    private fun isFresh(file: File, maxAgeMillis: Long) = clock() - file.lastModified() < maxAgeMillis

    private fun logoFile(domain: String) = File(directory, "${key(domain)}.png")

    private fun missFile(domain: String) = File(directory, "${key(domain)}.none")

    private fun key(domain: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(domain.toByteArray())
        return digest.take(KEY_BYTES).joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val DAY_MILLIS = 24L * 60 * 60 * 1000
        const val LOGO_MAX_AGE_MILLIS = 30 * DAY_MILLIS
        const val NO_LOGO_MAX_AGE_MILLIS = 7 * DAY_MILLIS
        const val PNG_QUALITY = 100
        const val KEY_BYTES = 16
    }
}
