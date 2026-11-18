package com.fsck.k9.ui.messageview

import com.fsck.k9.mail.Multipart
import com.fsck.k9.mail.Part
import com.fsck.k9.mail.internet.MimeUtility
import net.thunderbird.feature.mail.message.invite.CalendarInvite
import net.thunderbird.feature.mail.message.invite.IcsParser

/**
 * Finds a calendar invitation (`text/calendar` part or `.ics` attachment) in a message and reads its first event.
 * Only parts whose body is already on the device are read; nothing is downloaded.
 */
internal object CalendarInviteFinder {
    private const val MAX_ICS_BYTES = 256 * 1024

    @Suppress("TooGenericExceptionCaught", "SwallowedException")
    @Suppress("ReturnCount")
    fun find(rootPart: Part): CalendarInvite? {
        val part = findCalendarPart(rootPart, depth = 0) ?: return null
        return try {
            val body = part.body ?: return null
            val bytes = MimeUtility.decodeBody(body).use { input ->
                input.readNBytesCompat(MAX_ICS_BYTES)
            }
            IcsParser.parse(String(bytes, Charsets.UTF_8))
        } catch (e: Exception) {
            null
        }
    }

    @Suppress("ReturnCount")
    private fun findCalendarPart(part: Part, depth: Int): Part? {
        if (depth > MAX_DEPTH) return null
        val body = part.body
        if (body is Multipart) {
            for (child in body.bodyParts) {
                findCalendarPart(child, depth + 1)?.let { return it }
            }
            return null
        }
        return part.takeIf { isCalendarPart(it) }
    }

    private fun isCalendarPart(part: Part): Boolean {
        val mimeType = part.mimeType?.lowercase().orEmpty()
        if (mimeType == "text/calendar" || mimeType == "application/ics") return true
        val fileName = MimeUtility.getHeaderParameter(part.disposition, "filename")
            ?: MimeUtility.getHeaderParameter(part.contentType, "name")
        return fileName?.lowercase()?.endsWith(".ics") == true
    }

    private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
        val buffer = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(BUFFER_SIZE)
        while (buffer.size() < limit) {
            val read = read(chunk, 0, minOf(chunk.size, limit - buffer.size()))
            if (read < 0) break
            buffer.write(chunk, 0, read)
        }
        return buffer.toByteArray()
    }

    private const val MAX_DEPTH = 10
    private const val BUFFER_SIZE = 8 * 1024
}
