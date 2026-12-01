package net.thunderbird.feature.ai.internal.attachment

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * Decodes the text of a plain text or CSV attachment. UTF-8 is tried first; when the bytes are not valid UTF-8,
 * Windows-1252 is used, which covers Portuguese accents from older systems.
 */
@Suppress("MagicNumber")
internal object TextDecoding {
    private val utf8 = Charsets.UTF_8
    private val windows1252 = Charset.forName("windows-1252")
    private const val BYTE_ORDER_MARK_SIZE = 3

    fun decode(bytes: ByteArray): String {
        val content = withoutByteOrderMark(bytes)
        val decoder = utf8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            decoder.decode(ByteBuffer.wrap(content)).toString()
        } catch (_: CharacterCodingException) {
            String(content, windows1252)
        }
    }

    private fun withoutByteOrderMark(bytes: ByteArray): ByteArray {
        val hasBom = bytes.size >= BYTE_ORDER_MARK_SIZE &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        return if (hasBom) bytes.copyOfRange(BYTE_ORDER_MARK_SIZE, bytes.size) else bytes
    }
}
