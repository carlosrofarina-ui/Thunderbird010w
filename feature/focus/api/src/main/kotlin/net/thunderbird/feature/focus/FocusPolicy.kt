package net.thunderbird.feature.focus

enum class FocusDecision { Deliver, Hold }

object FocusPolicy {
    /** Lower-cases, trims and drops a `+tag` from the local part. Only the address is ever compared. */
    fun normalizeAddress(address: String): String {
        val trimmed = address.trim().lowercase()
        val at = trimmed.lastIndexOf('@')
        if (at <= 0) return trimmed
        val local = trimmed.substring(0, at).substringBefore('+')
        return local + trimmed.substring(at)
    }

    /** VIP senders always get through; everyone else is held while focus is active. */
    fun decide(senderAddress: String, vips: Set<String>, focusActive: Boolean): FocusDecision = when {
        !focusActive -> FocusDecision.Deliver
        normalizeAddress(senderAddress) in vips.map(::normalizeAddress) -> FocusDecision.Deliver
        else -> FocusDecision.Hold
    }
}
