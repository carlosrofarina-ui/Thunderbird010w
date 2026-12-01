package net.thunderbird.feature.ai.internal.backup

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import kotlin.test.Test

class BackupCipherTest {

    private val testSubject = Pbkdf2AesGcmBackupCipher()
    private val password = "correct horse battery staple".toCharArray()
    private val plainText = "the quick brown fox".toByteArray(Charsets.UTF_8)

    @Test
    fun `should decrypt what it encrypted`() {
        val encrypted = testSubject.encrypt(plainText, password)

        val decrypted = testSubject.decrypt(encrypted, password)

        assertThat(decrypted).isNotNull().isEqualTo(plainText)
    }

    @Test
    fun `should refuse a wrong password`() {
        val encrypted = testSubject.encrypt(plainText, password)

        val decrypted = testSubject.decrypt(encrypted, "wrong password".toCharArray())

        assertThat(decrypted).isNull()
    }

    @Test
    fun `should use a new salt and iv for every export`() {
        val first = testSubject.encrypt(plainText, password)
        val second = testSubject.encrypt(plainText, password)

        assertThat(first.salt.contentEquals(second.salt)).isFalse()
        assertThat(first.iv.contentEquals(second.iv)).isFalse()
        assertThat(first.cipherText.contentEquals(second.cipherText)).isFalse()
    }

    @Test
    fun `should refuse a changed cipher text`() {
        val encrypted = testSubject.encrypt(plainText, password)
        val changed = encrypted.cipherText.copyOf().also { it[0] = (it[0] + 1).toByte() }

        val decrypted = testSubject.decrypt(encrypted.copy(cipherText = changed), password)

        assertThat(decrypted).isNull()
    }

    @Test
    fun `should refuse a changed salt`() {
        val encrypted = testSubject.encrypt(plainText, password)
        val changed = encrypted.salt.copyOf().also { it[0] = (it[0] + 1).toByte() }

        val decrypted = testSubject.decrypt(encrypted.copy(salt = changed), password)

        assertThat(decrypted).isNull()
    }
}
