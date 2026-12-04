package net.thunderbird.feature.ai.internal.contact

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import java.time.ZoneId
import net.thunderbird.components.ui.bolt.organism.ModalBottomSheet
import net.thunderbird.core.ui.contract.mvi.observe
import net.thunderbird.feature.ai.contact.AiContactPanel
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

internal class DefaultAiContactPanel : AiContactPanel {
    @Composable
    @Suppress("LongParameterList")
    override fun Content(
        address: String,
        displayName: String,
        logo: Bitmap?,
        onDismiss: () -> Unit,
        onCompose: () -> Unit,
        onSearch: () -> Unit,
        onAddToContacts: () -> Unit,
    ) {
        val viewModel: ContactPanelViewModel = koinViewModel(key = address) { parametersOf(address) }
        val (state, dispatch) = viewModel.observe { }
        ModalBottomSheet(onDismissRequest = onDismiss) {
            ContactPanelContent(
                state = state.value,
                address = address,
                displayName = displayName,
                logo = logo,
                zoneId = ZoneId.systemDefault(),
                onEvent = dispatch,
                onCompose = onCompose,
                onSearch = onSearch,
                onAddToContacts = onAddToContacts,
            )
        }
    }
}
