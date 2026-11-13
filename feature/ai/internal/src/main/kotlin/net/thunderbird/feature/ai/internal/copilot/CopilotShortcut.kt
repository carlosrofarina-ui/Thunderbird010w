package net.thunderbird.feature.ai.internal.copilot

/**
 * The shortcuts offered on the Copilot hub. Each one is filled in by its own change; until then it is shown as
 * coming soon.
 */
internal enum class CopilotShortcut(val isAvailable: Boolean) {
    ImportantMail(isAvailable = false),
    PendingReplies(isAvailable = false),
    Unsubscribe(isAvailable = false),
    ReadReceipts(isAvailable = false),
}
