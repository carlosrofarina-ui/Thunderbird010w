package net.thunderbird.feature.ai.internal.backup

import assertk.assertThat
import assertk.assertions.isEqualTo
import kotlin.test.Test
import kotlin.test.assertFailsWith

class MandaiBackupSerializerTest {

    private val testSubject = MandaiBackupSerializer()

    @Test
    fun `should round trip the payload`() {
        val payload = samplePayload()

        val decoded = testSubject.decodePayload(testSubject.encodePayload(payload))

        assertThat(decoded).isEqualTo(payload)
    }

    @Test
    fun `should ignore unknown keys`() {
        val json = testSubject.encodePayload(samplePayload())
            .dropLast(1) + ""","unknownSection":{"value":1}}"""

        val decoded = testSubject.decodePayload(json)

        assertThat(decoded.ai).isEqualTo(sampleAiBackup())
    }

    @Test
    fun `should refuse a payload that is not a json object`() {
        val failure = assertFailsWith<BackupException> {
            testSubject.decodePayload("not a backup")
        }

        assertThat(failure.failure).isEqualTo(BackupFailure.InvalidFile)
    }

    @Test
    fun `should round trip the envelope`() {
        val envelope = BackupEnvelope(
            createdAtMillis = 123L,
            encrypted = false,
            payload = testSubject.encodePayload(samplePayload()),
        )

        val decoded = testSubject.decodeEnvelope(testSubject.encodeEnvelope(envelope))

        assertThat(decoded).isEqualTo(envelope)
    }

    @Test
    fun `should refuse an envelope from another app`() {
        val envelope = BackupEnvelope(
            format = "other-app",
            createdAtMillis = 123L,
            encrypted = false,
            payload = "{}",
        )

        val failure = assertFailsWith<BackupException> {
            testSubject.decodeEnvelope(testSubject.encodeEnvelope(envelope))
        }

        assertThat(failure.failure).isEqualTo(BackupFailure.UnsupportedVersion)
    }

    @Test
    fun `should refuse a newer envelope version`() {
        val envelope = BackupEnvelope(
            version = MandaiBackupFormat.VERSION + 1,
            createdAtMillis = 123L,
            encrypted = false,
            payload = "{}",
        )

        val failure = assertFailsWith<BackupException> {
            testSubject.decodeEnvelope(testSubject.encodeEnvelope(envelope))
        }

        assertThat(failure.failure).isEqualTo(BackupFailure.UnsupportedVersion)
    }

    @Test
    fun `should refuse text that is not an envelope`() {
        val failure = assertFailsWith<BackupException> {
            testSubject.decodeEnvelope("<xml/>")
        }

        assertThat(failure.failure).isEqualTo(BackupFailure.InvalidFile)
    }
}
