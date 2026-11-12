package com.fsck.k9.activity.compose

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.IdRes
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.setFragmentResult
import com.fsck.k9.mailstore.MessageViewInfo
import com.fsck.k9.message.html.HtmlConverter
import net.thunderbird.core.ui.theme.api.FeatureThemeProvider
import net.thunderbird.feature.ai.AiComposeAssistant
import org.koin.android.ext.android.inject
import org.koin.compose.koinInject

/**
 * Hosts the AI compose sheet on top of the message composer and hands the drafted text back as a fragment result.
 */
class AiComposeFragment : Fragment() {
    private val themeProvider: FeatureThemeProvider by inject()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val accountId = requireArguments().getString(ARG_ACCOUNT_ID).orEmpty()
        val originalMessage = requireArguments().getString(ARG_ORIGINAL_MESSAGE)

        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                themeProvider.WithTheme {
                    koinInject<AiComposeAssistant>().Content(
                        accountId = accountId,
                        originalMessage = originalMessage,
                        onInsert = { text ->
                            setFragmentResult(REQUEST_KEY, bundleOf(RESULT_TEXT to text))
                            close()
                        },
                        onDismiss = { close() },
                    )
                }
            }
        }
    }

    private fun close() {
        if (isAdded) {
            parentFragmentManager.beginTransaction().remove(this).commitAllowingStateLoss()
        }
    }

    companion object {
        const val REQUEST_KEY = "AiComposeFragment_request"
        const val RESULT_TEXT = "AiComposeFragment_text"
        private const val FRAGMENT_TAG = "AiComposeFragment"
        private const val ARG_ACCOUNT_ID = "AiComposeFragment_account_id"
        private const val ARG_ORIGINAL_MESSAGE = "AiComposeFragment_original_message"

        // Keeps the fragment arguments far below the size limit for saved state.
        private const val MAX_ORIGINAL_MESSAGE_LENGTH = 24_000

        /**
         * @param originalMessage The message being answered, if any. Encrypted and signed messages are left out so
         * their content is never handed to the AI provider.
         */
        @JvmStatic
        fun show(
            fragmentManager: FragmentManager,
            @IdRes containerId: Int,
            accountId: String,
            originalMessage: MessageViewInfo?,
        ) {
            if (fragmentManager.findFragmentByTag(FRAGMENT_TAG) != null || fragmentManager.isStateSaved) return

            val html = originalMessage?.takeIf { it.cryptoResultAnnotation == null }?.text
            val originalText = html
                ?.let { HtmlConverter.htmlToText(it).trim().take(MAX_ORIGINAL_MESSAGE_LENGTH) }
                ?.takeIf { it.isNotEmpty() }

            val fragment = AiComposeFragment().apply {
                arguments = bundleOf(ARG_ACCOUNT_ID to accountId, ARG_ORIGINAL_MESSAGE to originalText)
            }
            fragmentManager.beginTransaction().add(containerId, fragment, FRAGMENT_TAG).commit()
        }
    }
}
