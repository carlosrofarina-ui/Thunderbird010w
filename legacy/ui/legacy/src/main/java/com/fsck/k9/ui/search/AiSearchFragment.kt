package com.fsck.k9.ui.search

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
import com.fsck.k9.activity.MessageHomeActivity
import net.thunderbird.core.android.account.LegacyAccountManager
import net.thunderbird.core.ui.theme.api.FeatureThemeProvider
import net.thunderbird.feature.ai.search.AiSearchAssistant
import net.thunderbird.feature.mail.folder.api.OutboxFolderManager
import org.koin.android.ext.android.inject
import org.koin.compose.koinInject

/**
 * Hosts the natural-language search sheet on top of the message list and applies the understood filters to the
 * existing local search.
 */
class AiSearchFragment : Fragment() {
    private val themeProvider: FeatureThemeProvider by inject()
    private val accountManager: LegacyAccountManager by inject()
    private val outboxFolderManager: OutboxFolderManager by inject()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val initialQuestion = requireArguments().getString(ARG_QUESTION).orEmpty()

        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                themeProvider.WithTheme {
                    koinInject<AiSearchAssistant>().Content(
                        initialQuestion = initialQuestion,
                        onSearch = { request ->
                            val search = AiSearchLocalSearchFactory.create(
                                question = request.question,
                                filters = request.filters,
                                accounts = accountManager.findAll(),
                                outboxFolderManager = outboxFolderManager,
                            )
                            val context = requireContext()
                            closeNow()
                            MessageHomeActivity.actionDisplaySearch(
                                context = context,
                                search = search,
                                noThreading = true,
                                newTask = false,
                            )
                        },
                        onDismiss = { closeNow() },
                    )
                }
            }
        }
    }

    private fun closeNow() {
        if (isAdded) {
            parentFragmentManager.beginTransaction().remove(this).commitNowAllowingStateLoss()
        }
    }

    companion object {
        private const val FRAGMENT_TAG = "AiSearchFragment"
        private const val ARG_QUESTION = "AiSearchFragment_question"

        @JvmStatic
        fun show(
            fragmentManager: FragmentManager,
            @IdRes containerId: Int,
            initialQuestion: String,
        ) {
            if (fragmentManager.findFragmentByTag(FRAGMENT_TAG) != null || fragmentManager.isStateSaved) return

            val fragment = AiSearchFragment().apply {
                arguments = bundleOf(ARG_QUESTION to initialQuestion)
            }
            fragmentManager.beginTransaction().add(containerId, fragment, FRAGMENT_TAG).commit()
        }
    }
}
