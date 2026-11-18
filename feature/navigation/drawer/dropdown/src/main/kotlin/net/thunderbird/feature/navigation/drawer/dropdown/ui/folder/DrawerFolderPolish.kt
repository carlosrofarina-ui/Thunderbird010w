package net.thunderbird.feature.navigation.drawer.dropdown.ui.folder

import net.thunderbird.feature.mail.folder.FolderType

/** Special folders that get a localized name, a dedicated icon and a fixed position in the drawer. */
internal enum class PolishedFolderKind {
    INBOX,
    STARRED,
    IMPORTANT,
    SENT,
    DRAFTS,
    OUTBOX,
    ALL_MAIL,
    ARCHIVE,
    SPAM,
    TRASH,
}

/**
 * Fork MandAI (flag `drawer_polish`): servers such as Gmail report special folders with English names ("Sent Mail",
 * "All Mail", "[Gmail]/Starred"). This maps them to a kind so the drawer can show a localized name and order them.
 */
internal object DrawerFolderPolish {

    fun kindOf(type: FolderType, name: String, pathDelimiter: String): PolishedFolderKind? {
        val lastSegment = name.split(pathDelimiter).last().trim().lowercase()
        return when (type) {
            FolderType.INBOX -> PolishedFolderKind.INBOX

            FolderType.OUTBOX -> PolishedFolderKind.OUTBOX

            FolderType.SENT -> PolishedFolderKind.SENT

            FolderType.DRAFTS -> PolishedFolderKind.DRAFTS

            FolderType.SPAM -> PolishedFolderKind.SPAM

            FolderType.TRASH -> PolishedFolderKind.TRASH

            FolderType.ARCHIVE -> {
                val isAllMail = lastSegment in ALL_MAIL_NAMES
                if (isAllMail) PolishedFolderKind.ALL_MAIL else PolishedFolderKind.ARCHIVE
            }

            FolderType.REGULAR -> when (lastSegment) {
                in STARRED_NAMES -> PolishedFolderKind.STARRED
                in IMPORTANT_NAMES -> PolishedFolderKind.IMPORTANT
                in ALL_MAIL_NAMES -> PolishedFolderKind.ALL_MAIL
                else -> null
            }
        }
    }

    /** Position in the drawer; regular folders keep their relative order after the special ones. */
    fun rank(kind: PolishedFolderKind?): Int = kind?.ordinal ?: PolishedFolderKind.entries.size

    private val STARRED_NAMES = setOf("starred", "com estrela")
    private val IMPORTANT_NAMES = setOf("important", "importante", "importantes")
    private val ALL_MAIL_NAMES = setOf("all mail", "todos os e-mails")
}
