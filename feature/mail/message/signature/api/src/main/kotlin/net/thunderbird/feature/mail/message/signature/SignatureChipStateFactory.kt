package net.thunderbird.feature.mail.message.signature

/** Builds the state of the composer chip from the current resolution. */
object SignatureChipStateFactory {
    fun from(
        resolution: SignatureResolution,
        catalog: SignatureCatalog,
        canSuggest: Boolean,
        isSuggesting: Boolean,
    ): SignatureChipState {
        val signature = (resolution as? SignatureResolution.Resolved)?.signature
        val source = (resolution as? SignatureResolution.Resolved)?.source
        return SignatureChipState(
            currentName = signature?.name,
            isAutomatic = signature != null && source != SignatureSource.Manual,
            isAiSuggested = source == SignatureSource.AiSuggestion,
            options = catalog.signatures.map { SignatureOption(id = it.id, name = it.name) },
            canSuggest = canSuggest,
            isSuggesting = isSuggesting,
        )
    }
}
