package net.thunderbird.feature.navigation.drawer.dropdown.ui.folder

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isLessThan
import assertk.assertions.isNull
import net.thunderbird.feature.mail.folder.FolderType
import org.junit.Test

class DrawerFolderPolishTest {

    private val testSubject = DrawerFolderPolish

    @Test
    fun `folders with a role map to their kind`() {
        assertThat(testSubject.kindOf(FolderType.SENT, "[Gmail]/Sent Mail", "/")).isEqualTo(PolishedFolderKind.SENT)
        assertThat(testSubject.kindOf(FolderType.DRAFTS, "Drafts", "/")).isEqualTo(PolishedFolderKind.DRAFTS)
        assertThat(testSubject.kindOf(FolderType.TRASH, "Trash", "/")).isEqualTo(PolishedFolderKind.TRASH)
        assertThat(testSubject.kindOf(FolderType.SPAM, "Spam", "/")).isEqualTo(PolishedFolderKind.SPAM)
        assertThat(testSubject.kindOf(FolderType.INBOX, "INBOX", "/")).isEqualTo(PolishedFolderKind.INBOX)
    }

    @Test
    fun `gmail all mail is told apart from a regular archive`() {
        assertThat(testSubject.kindOf(FolderType.ARCHIVE, "[Gmail]/All Mail", "/"))
            .isEqualTo(PolishedFolderKind.ALL_MAIL)
        assertThat(testSubject.kindOf(FolderType.ARCHIVE, "Archive", "/")).isEqualTo(PolishedFolderKind.ARCHIVE)
        assertThat(testSubject.kindOf(FolderType.REGULAR, "All Mail", "/")).isEqualTo(PolishedFolderKind.ALL_MAIL)
    }

    @Test
    fun `gmail starred and important are recognized by name`() {
        assertThat(testSubject.kindOf(FolderType.REGULAR, "[Gmail]/Starred", "/"))
            .isEqualTo(PolishedFolderKind.STARRED)
        assertThat(testSubject.kindOf(FolderType.REGULAR, "Important", "/")).isEqualTo(PolishedFolderKind.IMPORTANT)
        assertThat(testSubject.kindOf(FolderType.REGULAR, "[Gmail].Important", "."))
            .isEqualTo(PolishedFolderKind.IMPORTANT)
    }

    @Test
    fun `other regular folders keep no kind`() {
        assertThat(testSubject.kindOf(FolderType.REGULAR, "Projetos", "/")).isNull()
        assertThat(testSubject.kindOf(FolderType.REGULAR, "Important stuff", "/")).isNull()
    }

    @Test
    fun `special folders come before regular ones in the expected order`() {
        val order = listOf(
            PolishedFolderKind.INBOX,
            PolishedFolderKind.STARRED,
            PolishedFolderKind.IMPORTANT,
            PolishedFolderKind.SENT,
            PolishedFolderKind.DRAFTS,
            PolishedFolderKind.OUTBOX,
            PolishedFolderKind.ALL_MAIL,
            PolishedFolderKind.ARCHIVE,
            PolishedFolderKind.SPAM,
            PolishedFolderKind.TRASH,
        )
        order.zipWithNext().forEach { (first, second) ->
            assertThat(testSubject.rank(first)).isLessThan(testSubject.rank(second))
        }
        assertThat(testSubject.rank(PolishedFolderKind.TRASH)).isLessThan(testSubject.rank(null))
    }
}
