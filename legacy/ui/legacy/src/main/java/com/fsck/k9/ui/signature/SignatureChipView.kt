package com.fsck.k9.ui.signature

import android.content.Context
import android.util.AttributeSet
import android.widget.FrameLayout
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import net.thunderbird.core.ui.theme.api.FeatureThemeProvider
import net.thunderbird.feature.mail.message.signature.SignatureChip
import net.thunderbird.feature.mail.message.signature.SignatureChipState
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Hosts the Compose signature chip inside the message composer, which is still a View.
 */
class SignatureChipView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr), KoinComponent {

    private val chip: SignatureChip by inject()
    private val themeProvider: FeatureThemeProvider by inject()
    private val state = mutableStateOf<SignatureChipState?>(null)

    var listener: Listener? = null

    init {
        val composeView = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                themeProvider.WithTheme {
                    state.value?.let { chipState ->
                        chip.Content(
                            state = chipState,
                            onSelect = { listener?.onSelect(it) },
                            onRequestSuggestion = { listener?.onRequestSuggestion() },
                        )
                    }
                }
            }
        }
        addView(composeView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    fun render(state: SignatureChipState) {
        this.state.value = state
    }

    interface Listener {
        fun onSelect(signatureId: String?)

        fun onRequestSuggestion()
    }
}
