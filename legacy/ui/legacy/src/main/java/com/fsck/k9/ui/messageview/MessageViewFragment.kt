package com.fsck.k9.ui.messageview

import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.IntentSender.SendIntentException
import android.net.Uri
import android.os.Bundle
import android.os.Parcelable
import android.os.SystemClock
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.MenuHost
import androidx.core.view.MenuProvider
import androidx.core.view.isVisible
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.fragment.app.setFragmentResultListener
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import app.k9mail.core.android.common.activity.CreateDocumentResultContract
import app.k9mail.core.ui.legacy.designsystem.atom.icon.Icons
import app.k9mail.legacy.mailstore.MessageListRepository
import app.k9mail.legacy.message.controller.MessageReference
import com.eygraber.uri.toKmpUri
import com.fsck.k9.activity.MessageCompose
import com.fsck.k9.activity.MessageLoaderHelper
import com.fsck.k9.activity.MessageLoaderHelper.MessageLoaderCallbacks
import com.fsck.k9.activity.MessageLoaderHelperFactory
import com.fsck.k9.activity.compose.MessageActions
import com.fsck.k9.controller.MessagingController
import com.fsck.k9.fragment.AttachmentDownloadDialogFragment
import com.fsck.k9.fragment.ConfirmationDialogFragment
import com.fsck.k9.fragment.ConfirmationDialogFragment.ConfirmationDialogFragmentListener
import com.fsck.k9.helper.HttpsUnsubscribeUri
import com.fsck.k9.helper.MailtoUnsubscribeUri
import com.fsck.k9.helper.UnsubscribeUri
import com.fsck.k9.mail.Message
import com.fsck.k9.mail.Part
import com.fsck.k9.mailstore.AttachmentViewInfo
import com.fsck.k9.mailstore.LocalMessage
import com.fsck.k9.mailstore.MessageColumns
import com.fsck.k9.mailstore.MessageViewInfo
import com.fsck.k9.message.extractors.MessageFulltextCreator
import com.fsck.k9.message.html.HtmlConverter
import com.fsck.k9.provider.RawMessageProvider
import com.fsck.k9.ui.R
import com.fsck.k9.ui.base.extensions.withArguments
import com.fsck.k9.ui.choosefolder.ChooseFolderActivity
import com.fsck.k9.ui.choosefolder.ChooseFolderResultContract
import com.fsck.k9.ui.contact.ContactPanelHost
import com.fsck.k9.ui.contact.ContactTarget
import com.fsck.k9.ui.helper.SizeFormatter
import com.fsck.k9.ui.messagedetails.MessageDetailsFragment
import com.fsck.k9.ui.messagesource.MessageSourceActivity
import com.fsck.k9.ui.messageview.MessageCryptoPresenter.MessageCryptoMvpView
import com.fsck.k9.ui.settings.account.AccountSettingsActivity
import com.fsck.k9.ui.share.ShareIntentBuilder
import com.fsck.k9.ui.telegram.TelegramAlertForwarder
import com.fsck.k9.ui.snooze.SnoozeController
import com.fsck.k9.ui.snooze.SnoozeDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.Locale
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import net.thunderbird.core.android.account.LegacyAccount
import net.thunderbird.core.android.account.LegacyAccountManager
import net.thunderbird.core.common.mail.Flag
import net.thunderbird.core.common.provider.AppNameProvider
import net.thunderbird.core.featureflag.FeatureFlagProvider
import net.thunderbird.core.featureflag.keys.GeneratedFeatureFlagKey
import net.thunderbird.feature.mail.message.invite.InviteCard
import net.thunderbird.feature.mail.message.phishing.PhishingAlertCard
import net.thunderbird.feature.mail.message.phishing.PhishingDetector
import net.thunderbird.feature.mail.message.quickaction.PrimaryActionExtractor
import net.thunderbird.feature.mail.message.quickaction.QuickActionCard
import net.thunderbird.feature.mail.message.subscription.ListUnsubscribeParser
import net.thunderbird.feature.mail.message.subscription.UnsubscribeMethod
import net.thunderbird.feature.mail.message.subscription.UnsubscribeOutcome
import net.thunderbird.feature.mail.message.subscription.UnsubscribeSender
import net.thunderbird.feature.mail.message.subscription.R as SubscriptionR
import net.thunderbird.components.core.logging.Logger
import net.thunderbird.core.preference.GeneralSettingsManager
import net.thunderbird.core.preference.interaction.InteractionSettings
import net.thunderbird.core.ui.contract.mvi.observe
import net.thunderbird.core.ui.theme.api.FeatureThemeProvider
import net.thunderbird.core.ui.theme.api.Theme
import net.thunderbird.core.ui.theme.manager.ThemeManager
import net.thunderbird.feature.ai.AiFeature
import net.thunderbird.feature.ai.AiFeatureAvailability
import net.thunderbird.feature.ai.AiMessageSummary
import net.thunderbird.feature.ai.AiQuickReplySuggestions
import net.thunderbird.feature.ai.attachment.AiAttachmentSummary
import net.thunderbird.feature.ai.attachment.isSummarizableAttachment
import net.thunderbird.feature.ai.share.WhatsAppShare
import net.thunderbird.feature.ai.telegram.TelegramAlert
import net.thunderbird.feature.ai.telegram.TelegramAlertType
import net.thunderbird.feature.ai.AiThreadMessage
import net.thunderbird.feature.mail.folder.api.OutboxFolderManager
import net.thunderbird.feature.mail.message.pin.PinnedMessageStore
import net.thunderbird.feature.mail.message.pin.R as PinR
import net.thunderbird.feature.mail.message.export.MessageExporter
import net.thunderbird.feature.mail.message.export.MessageFileNameSuggester
import net.thunderbird.feature.mail.message.reader.api.domain.ReplyAction
import net.thunderbird.feature.mail.message.reader.api.strategy.ReplyActionStrategy
import net.thunderbird.feature.mail.message.reader.api.ui.MessageReaderViewContract
import net.thunderbird.feature.mail.message.reader.api.ui.MessageReaderViewContract.Effect
import net.thunderbird.feature.mail.message.reader.api.ui.MessageReaderViewContract.Event
import net.thunderbird.feature.mail.message.reader.api.ui.bridge.MessageReaderBottomSheet
import net.thunderbird.legacy.logging.Log
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel
import org.koin.compose.koinInject
import org.openintents.openpgp.util.OpenPgpIntentStarter
import net.thunderbird.feature.mail.message.reader.api.R as MessageReaderR

private const val TAG = "MessageViewFragment"
private const val MAX_ATTACHMENT_SUMMARY_BYTES = 24L * 1024 * 1024

@Suppress("LargeClass", "TooManyFunctions")
class MessageViewFragment :
    Fragment(),
    ConfirmationDialogFragmentListener,
    AttachmentDisplayController,
    AttachmentViewCallback {

    private val themeManager: ThemeManager by inject()
    private val themeProvider: FeatureThemeProvider by inject()
    private val messageLoaderHelperFactory: MessageLoaderHelperFactory by inject()
    private val accountManager: LegacyAccountManager by inject()
    private val lastSelectedFolderStore: LastSelectedFolderStore by inject()
    private val messagingController: MessagingController by inject()
    private val attachmentLoadingController: AttachmentLoadingController by inject()
    private val shareIntentBuilder: ShareIntentBuilder by inject()
    private val aiFeatureAvailability: AiFeatureAvailability by inject()
    private val telegramAlertForwarder: TelegramAlertForwarder by inject()
    private val generalSettingsManager: GeneralSettingsManager by inject()
    private val outboxFolderManager: OutboxFolderManager by inject()
    private val featureFlagProvider: FeatureFlagProvider by inject()
    private val pinnedMessageStore: PinnedMessageStore by inject()
    private val snoozeController: SnoozeController by inject()
    private val messageListRepository: MessageListRepository by inject()
    private val unsubscribeSender: UnsubscribeSender by inject()
    private var isMessagePinned = false
    private val appNameProvider: AppNameProvider by inject()
    private val messageReaderViewModel: MessageReaderViewContract.ViewModel<Part> by viewModel()
    private val logger: Logger by inject()
    private val replyAllStrategy: ReplyActionStrategy<LegacyAccount, Message> by inject()

    private val createDocumentLauncher: ActivityResultLauncher<CreateDocumentResultContract.Input> =
        registerForActivityResult(CreateDocumentResultContract()) { documentUri ->
            onCreateDocumentResult(documentUri)
        }
    private val openDocumentTreeLauncher: ActivityResultLauncher<Uri?> =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { directoryUri ->
            onOpenDocumentTreeResult(directoryUri)
        }
    private val chooseFolderForCopyLauncher: ActivityResultLauncher<ChooseFolderResultContract.Input> =
        registerForActivityResult(ChooseFolderResultContract(ChooseFolderActivity.Action.COPY)) { result ->
            onChooseFolderCopyResult(result)
        }
    private val chooseFolderForMoveLauncher: ActivityResultLauncher<ChooseFolderResultContract.Input> =
        registerForActivityResult(ChooseFolderResultContract(ChooseFolderActivity.Action.MOVE)) { result ->
            onChooseFolderMoveResult(result)
        }

    private lateinit var messageTopView: MessageTopView

    private var message: LocalMessage? = null
    private lateinit var messageLoaderHelper: MessageLoaderHelper
    private lateinit var messageCryptoPresenter: MessageCryptoPresenter
    private var showProgressThreshold: Long? = null
    private var mMessageViewInfo: MessageViewInfo? = null
    private var preferredUnsubscribeUri: UnsubscribeUri? = null
    private var subscriptionMethod: UnsubscribeMethod? = null

    private val messageExporter: MessageExporter by inject()

    private val fileNameSuggester: MessageFileNameSuggester by inject()

    /**
     * Used to temporarily store the destination folder for refile operations if a confirmation
     * dialog is shown.
     */
    private var destinationFolderId: Long? = null
    private lateinit var fragmentListener: MessageViewFragmentListener

    private lateinit var account: LegacyAccount
    lateinit var messageReference: MessageReference
    private var showAccountIndicator: Boolean = true

    private var currentAttachmentViewInfo: AttachmentViewInfo? = null
    private var isDeleteMenuItemDisabled: Boolean = false
    private var wasMessageMarkedAsOpened: Boolean = false

    // Tracks whether the current Create Document flow is for exporting EML (and not for attachments)
    private var pendingEmlExport: Boolean = false

    private var isActive: Boolean = false

    private val attachmentListBottomSheetState = MutableStateFlow(persistentListOf<AttachmentListItemModel>())
    private val contactPanelState = MutableStateFlow<ContactTarget?>(null)

    private val interactionSettings: InteractionSettings
        get() = generalSettingsManager.getConfig().interaction

    override fun onAttach(context: Context) {
        super.onAttach(context)

        fragmentListener = try {
            activity as MessageViewFragmentListener
        } catch (_: ClassCastException) {
            throw ClassCastException("This fragment must be attached to a MessageViewFragmentListener")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Hide the toolbar menu when first creating this fragment. The menu will be set to visible once this fragment
        // becomes the active page of the view pager in MessageViewContainerFragment.
        if (savedInstanceState == null) {
            setMenuVisibility(false)
        }

        messageReference = MessageReference.parse(arguments?.getString(ARG_REFERENCE))
            ?: error("Invalid argument '$ARG_REFERENCE'")

        showAccountIndicator = arguments?.getBoolean(ARG_SHOW_ACCOUNT_INDICATOR)
            ?: error("Missing argument: '$ARG_SHOW_ACCOUNT_INDICATOR'")

        if (savedInstanceState != null) {
            wasMessageMarkedAsOpened = savedInstanceState.getBoolean(STATE_WAS_MESSAGE_MARKED_AS_OPENED)
            isActive = savedInstanceState.getBoolean(STATE_IS_ACTIVE)
        }

        messageCryptoPresenter = MessageCryptoPresenter(messageCryptoMvpView)
        messageLoaderHelper = messageLoaderHelperFactory.createForMessageView(
            context = requireContext().applicationContext,
            loaderManager = loaderManager,
            fragmentManager = parentFragmentManager,
            callback = messageLoaderCallbacks,
        )

        setFragmentResultListener(MessageDetailsFragment.FRAGMENT_RESULT_KEY, ::onMessageDetailsResult)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        val messageViewThemeResourceId = themeManager.messageViewThemeResourceId
        val themedContext = ContextThemeWrapper(inflater.context, messageViewThemeResourceId)
        val layoutInflater = LayoutInflater.from(themedContext)

        val view = layoutInflater.inflate(R.layout.message, container, false)
        messageTopView = view.findViewById(R.id.message_view)

        initializeMessageTopView(messageTopView)

        return view
    }

    @Suppress("LongMethod")
    private fun initializeMessageTopView(messageTopView: MessageTopView) {
        messageTopView.setShowAccountIndicator(showAccountIndicator)

        val sizeFormatter = SizeFormatter(resources)
        val composeView = messageTopView.findViewById<ComposeView>(R.id.bottom_sheet_compose_view)
        composeView.apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                themeProvider.WithTheme {
                    val attachments by attachmentListBottomSheetState.collectAsState()
                    val contactTarget by contactPanelState.collectAsState()
                    val (stateHolder, dispatch) = messageReaderViewModel.observe { effect ->
                        when (effect) {
                            Effect.TriggerOnReplyAllListener -> onReplyAll()
                            Effect.TriggerOnReplyListener -> onReply(forceReplyAction = true)
                        }
                    }
                    val state by stateHolder
                    val messageReaderBottomSheetContent = koinInject<MessageReaderBottomSheet>()

                    when {
                        attachments.isNotEmpty() -> {
                            AttachmentListModalBottomSheet(
                                attachments = attachments,
                                sizeFormatter = sizeFormatter,
                                aiSummarizeEnabled = mMessageViewInfo?.cryptoResultAnnotation == null &&
                                    featureFlagProvider
                                        .provide(GeneratedFeatureFlagKey.AI_ATTACHMENTS)
                                        .isEnabled(),
                                onDismissRequest = {
                                    attachmentListBottomSheetState.update { persistentListOf() }
                                },
                                onAttachmentClick = { attachment ->
                                    attachmentListBottomSheetState.update { persistentListOf() }
                                    onViewAttachment(attachment)
                                },
                                onSaveClick = { attachment ->
                                    onSaveAttachment(attachment)
                                },
                                onSaveAllClick = { onSaveAllAttachments() },
                                onSummarizeClick = { attachment ->
                                    attachmentListBottomSheetState.update { persistentListOf() }
                                    showAttachmentSummary(attachment)
                                },
                            )
                        }

                        contactTarget != null -> ContactPanelHost(
                            target = contactTarget!!,
                            context = requireContext(),
                            onDismiss = { contactPanelState.update { null } },
                        )

                        state.showReaderActionsBottomSheet -> messageReaderBottomSheetContent.Content(
                            actions = state.messageReaderActions,
                            onClick = { action -> dispatch(Event.OnMessageReaderBottomSheetActionClick(action)) },
                            onDismiss = { dispatch(Event.CloseMessageReaderBottomSheet()) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }

        messageTopView.setAttachmentCallback(this)
        messageTopView.setMessageReaderViewModel(messageReaderViewModel)
        messageTopView.setMessageCryptoPresenter(messageCryptoPresenter)

        messageTopView.setOnToggleFlagClickListener {
            onToggleFlagged()
        }

        messageTopView.setMessageHeaderClickListener(messageHeaderClickListener)
        messageTopView.messageHeaderView.setShowWhatsAppShare(aiFeatureAvailability.isAvailable(AiFeature.Messaging))

        messageTopView.setOnDownloadButtonClickListener {
            onDownloadButtonClicked()
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val menuHost: MenuHost = requireActivity()
        menuHost.addMenuProvider(
            object : MenuProvider {
                override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
                    if (!isActive) return
                    menuInflater.inflate(R.menu.message_view_option_menu, menu)
                }

                override fun onPrepareMenu(menu: Menu) {
                    if (!isActive) return
                    prepareMenu(menu)
                }

                override fun onMenuItemSelected(menuItem: MenuItem): Boolean {
                    if (!isActive) return false
                    return selectMenuItem(menuItem)
                }
            },
            viewLifecycleOwner,
            Lifecycle.State.RESUMED,
        )

        loadMessage(messageReference)
    }

    private fun loadMessage(messageReference: MessageReference) {
        Log.d(TAG, "MessageViewFragment displaying message %s", messageReference)

        account = accountManager.findById(messageReference.accountId)
            ?: error("Account ${messageReference.accountId} not found")

        messageLoaderHelper.asyncStartOrResumeLoadingMessage(messageReference, null)

        invalidateMenu()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_WAS_MESSAGE_MARKED_AS_OPENED, wasMessageMarkedAsOpened)
        outState.putBoolean(STATE_IS_ACTIVE, isActive)
    }

    override fun setMenuVisibility(menuVisible: Boolean) {
        isActive = menuVisible

        super.setMenuVisibility(menuVisible)

        if (menuVisible) {
            messageLoaderHelper.resumeCryptoOperationIfNecessary()
        } else {
            // When the menu is hidden, the message associated with this fragment is no longer active. If the user
            // returns to it, we want to mark the message as opened again.
            wasMessageMarkedAsOpened = false
        }
    }

    override fun onResume() {
        super.onResume()
        markMessageAsOpened()
        messageCryptoPresenter.onResume()
    }

    override fun onDestroy() {
        super.onDestroy()

        if (requireActivity().isChangingConfigurations) {
            messageLoaderHelper.onDestroyChangingConfigurations()
        } else {
            messageLoaderHelper.onDestroy()
        }
    }

    @Suppress("LongMethod", "CyclomaticComplexMethod")
    private fun prepareMenu(menu: Menu) {
        menu.findItem(R.id.delete).apply {
            isVisible = generalSettingsManager.getConfig()
                .display.visualSettings.isMessageViewDeleteActionVisible
            isEnabled = !isDeleteMenuItemDisabled
        }

        val showToggleUnread = !isOutbox
        menu.findItem(R.id.toggle_unread).isVisible = showToggleUnread

        if (showToggleUnread) {
            // Set title of menu item to toggle the read state of the currently displayed message
            if (isMessageRead) {
                menu.findItem(R.id.toggle_unread).setTitle(R.string.mark_as_unread_action)
            } else {
                menu.findItem(R.id.toggle_unread).setTitle(R.string.mark_as_read_action)
            }

            val drawableId = if (isMessageRead) {
                Icons.Outlined.MarkEmailUnread
            } else {
                Icons.Outlined.MarkEmailRead
            }

            val drawable = ContextCompat.getDrawable(requireContext(), drawableId)
            menu.findItem(R.id.toggle_unread).icon = drawable
        }

        if (isMoveCapable) {
            val canMessageBeArchived = canMessageBeArchived()
            val canMessageBeMovedToSpam = canMessageBeMovedToSpam()
            menu.findItem(R.id.move).isVisible =
                generalSettingsManager.getConfig().display.visualSettings.isMessageViewMoveActionVisible

            menu.findItem(R.id.archive).isVisible =
                canMessageBeArchived &&
                    generalSettingsManager.getConfig()
                        .display
                        .visualSettings
                        .isMessageViewArchiveActionVisible

            menu.findItem(R.id.spam).isVisible =
                canMessageBeMovedToSpam &&
                    generalSettingsManager.getConfig()
                        .display
                        .visualSettings
                        .isMessageViewSpamActionVisible

            menu.findItem(R.id.refile_move).isVisible = true
            menu.findItem(R.id.refile_archive).isVisible = canMessageBeArchived
            menu.findItem(R.id.refile_spam).isVisible = canMessageBeMovedToSpam

            menu.findItem(R.id.refile).isVisible = true
        } else {
            menu.findItem(R.id.move).isVisible = false
            menu.findItem(R.id.archive).isVisible = false
            menu.findItem(R.id.spam).isVisible = false

            menu.findItem(R.id.refile).isVisible = false
        }

        menu.findItem(R.id.set_format_plain).isVisible = !isRenderPlainFormat()
        menu.findItem(R.id.set_format_html).isVisible = isRenderPlainFormat()

        if (isCopyCapable) {
            menu.findItem(R.id.copy).isVisible = generalSettingsManager.getConfig()
                .display.visualSettings.isMessageViewCopyActionVisible
            menu.findItem(R.id.refile_copy).isVisible = true
        } else {
            menu.findItem(R.id.copy).isVisible = false
            menu.findItem(R.id.refile_copy).isVisible = false
        }

        menu.findItem(R.id.move_to_drafts).isVisible = isOutbox
        menu.findItem(R.id.unsubscribe).apply {
            isVisible = canMessageBeUnsubscribed()
            if (isSubscriptionManagerEnabled()) {
                setTitle(SubscriptionR.string.subscription_action)
            }
        }
        menu.findItem(R.id.show_headers).isVisible = true
        menu.findItem(R.id.export_eml).isVisible =
            featureFlagProvider.provide(GeneratedFeatureFlagKey.MESSAGE_VIEW_ACTION_EXPORT_EML).isEnabled()
        menu.findItem(R.id.snooze_message)?.isVisible = isMessageSnoozeEnabled() && !isOutbox
        menu.findItem(R.id.pin_message)?.let { item ->
            item.isVisible = isMessagePinEnabled()
            item.setTitle(
                if (isMessagePinned) PinR.string.message_pin_action_unpin else PinR.string.message_pin_action_pin,
            )
        }
        menu.findItem(R.id.print)?.isVisible = true
        menu.findItem(R.id.view_compose).isVisible = true

        val toggleTheme = menu.findItem(R.id.toggle_message_view_theme)
        if (generalSettingsManager.getConfig().display.coreSettings.fixedMessageViewTheme) {
            toggleTheme.isVisible = false
        } else {
            // Set title of menu item to switch to dark/light theme
            if (themeManager.messageViewTheme === Theme.DARK) {
                toggleTheme.setTitle(R.string.message_view_theme_action_light)
            } else {
                toggleTheme.setTitle(R.string.message_view_theme_action_dark)
            }
            toggleTheme.isVisible = true
        }
    }

    @Suppress("CyclomaticComplexMethod", "ReturnCount")
    private fun selectMenuItem(item: MenuItem): Boolean {
        if (message == null) return false

        when (item.itemId) {
            R.id.toggle_message_view_theme -> onToggleTheme()
            R.id.delete -> onDelete()
            R.id.reply -> onReply()
            R.id.reply_all -> onReplyAll()
            R.id.forward -> onForward()
            R.id.forward_as_attachment -> onForwardAsAttachment()
            R.id.edit_as_new_message -> onEditAsNewMessage()
            R.id.share -> onSendAlternate()
            R.id.share_whatsapp -> onShareToWhatsApp()
            R.id.toggle_unread -> onToggleRead()
            R.id.archive, R.id.refile_archive -> onArchive()
            R.id.spam, R.id.refile_spam -> onSpam()
            R.id.move, R.id.refile_move -> onMove()
            R.id.copy, R.id.refile_copy -> onCopy()
            R.id.move_to_drafts -> onMoveToDrafts()
            R.id.unsubscribe -> onUnsubscribe()
            R.id.show_headers -> onShowHeaders()
            R.id.print -> {
                printMessage()
                return true
            }

            R.id.snooze_message -> if (isMessageSnoozeEnabled()) {
                onSnooze()
            } else {
                return true
            }

            R.id.pin_message -> if (isMessagePinEnabled()) {
                togglePinned()
            } else {
                return true
            }

            R.id.export_eml -> if (
                featureFlagProvider.provide(GeneratedFeatureFlagKey.MESSAGE_VIEW_ACTION_EXPORT_EML).isEnabled()
            ) {
                onExportEml()
            } else {
                return true
            }

            R.id.set_format_plain -> onDisplayPlainText()
            R.id.set_format_html -> onDisplayHTML()
            R.id.view_compose -> MessageActions.actionCompose(requireActivity(), account.id)
            else -> return false
        }

        return true
    }

    private fun printMessage() {
        val messageViewInfo = mMessageViewInfo ?: return
        MessagePrinter(
            context = requireContext(),
            appName = appNameProvider.appName,
            noSubjectText = getString(R.string.general_no_subject),
        ).print(messageViewInfo)
    }

    private fun onShowHeaders() {
        val launchIntent = MessageSourceActivity.createLaunchIntent(requireActivity(), messageReference)
        startActivity(launchIntent)
    }

    private fun onToggleTheme() {
        themeManager.toggleMessageViewTheme()
        ActivityCompat.recreate(requireActivity())
    }

    /**
     * Offers the smart attachments card for one attachment. The file is read on the device and only the extracted
     * text is sent to the AI provider. Encrypted and signed messages are left out.
     */
    @Suppress("ReturnCount")
    private fun showAttachmentSummary(attachment: AttachmentViewInfo) {
        val composeView = messageTopView.findViewById<ComposeView>(R.id.ai_attachment_compose_view) ?: return
        val viewInfo = mMessageViewInfo ?: return
        if (viewInfo.cryptoResultAnnotation != null ||
            !featureFlagProvider.provide(GeneratedFeatureFlagKey.AI_ATTACHMENTS).isEnabled() ||
            !isSummarizableAttachment(attachment.displayName, attachment.mimeType)
        ) {
            composeView.isVisible = false
            return
        }

        val messageKey = messageReference.toIdentityString()
        val attachmentKey = "$messageKey/${attachment.displayName ?: attachment.internalUri}"
        composeView.isVisible = true
        composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        composeView.setContent {
            themeProvider.WithTheme {
                koinInject<AiAttachmentSummary>().Content(
                    accountId = messageReference.accountId.toString(),
                    messageKey = messageKey,
                    attachmentKey = attachmentKey,
                    fileName = attachment.displayName.orEmpty(),
                    mimeType = attachment.mimeType,
                    contentProvider = {
                        createAttachmentController(attachment).readContent(MAX_ATTACHMENT_SUMMARY_BYTES)
                    },
                    onClose = { composeView.isVisible = false },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    /**
     * Offers an AI summary for the message. Encrypted and signed messages are left out so their content is never
     * handed to the AI provider.
     */
    private fun showAiSummary(messageViewInfo: MessageViewInfo) {
        val composeView = messageTopView.findViewById<ComposeView>(R.id.ai_summary_compose_view) ?: return
        val html = messageViewInfo.text
        if (html.isNullOrEmpty() || messageViewInfo.cryptoResultAnnotation != null) {
            composeView.isVisible = false
            return
        }

        val localMessage = messageViewInfo.message as? LocalMessage
        val threadRootId = localMessage?.let { message ->
            message.rootId.takeIf { it > 0 } ?: message.threadId.takeIf { it > 0 }
        }
        val threadKey = threadRootId?.let { "${messageReference.accountId}:$it" }.orEmpty()

        composeView.isVisible = true
        composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        composeView.setContent {
            themeProvider.WithTheme {
                koinInject<AiMessageSummary>().Content(
                    accountId = messageReference.accountId.toString(),
                    messageKey = messageReference.toIdentityString(),
                    subject = messageViewInfo.subject,
                    textProvider = { HtmlConverter.htmlToText(html) },
                    threadKey = threadKey,
                    threadMessagesProvider = { loadAiThreadMessages(threadRootId) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    /**
     * Offers short AI replies at the end of the message. Encrypted and signed messages are left out so their content
     * never reaches the AI provider. Tapping a suggestion opens the composer as a reply with the text filled in; it
     * never sends.
     */
    private fun showAiQuickReplies(messageViewInfo: MessageViewInfo) {
        val composeView = messageTopView.findViewById<ComposeView>(R.id.ai_quick_reply_compose_view) ?: return
        val html = messageViewInfo.text
        if (!aiFeatureAvailability.isAvailable(AiFeature.QuickReply) ||
            html.isNullOrEmpty() ||
            messageViewInfo.cryptoResultAnnotation != null
        ) {
            composeView.isVisible = false
            return
        }

        val senderAddress = messageViewInfo.message.from?.firstOrNull()?.address
        val selfAddresses = account.identities.mapNotNull { it.email }

        composeView.isVisible = true
        composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        composeView.setContent {
            themeProvider.WithTheme {
                koinInject<AiQuickReplySuggestions>().Content(
                    accountId = messageReference.accountId.toString(),
                    messageKey = messageReference.toIdentityString(),
                    subject = messageViewInfo.subject,
                    senderAddress = senderAddress,
                    selfAddresses = selfAddresses,
                    textProvider = { HtmlConverter.htmlToText(html) },
                    onReplyClick = { text ->
                        MessageActions.actionReply(
                            context = requireContext(),
                            messageReference = messageReference,
                            replyAll = false,
                            decryptionResult = null,
                            initialText = text,
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    /**
     * Loads the messages of the conversation for the AI conversation summary, newest first and limited in number.
     * Only local data is read. Encrypted and signed messages are left out so their content never reaches the
     * AI provider.
     */
    @Suppress("TooGenericExceptionCaught", "SwallowedException")
    private suspend fun loadAiThreadMessages(threadRootId: Long?): List<AiThreadMessage> {
        if (threadRootId == null) return emptyList()
        val accountId = messageReference.accountId
        return withContext(Dispatchers.IO) {
            val headers = messageListRepository.getThread(
                accountId = accountId,
                threadId = threadRootId,
                sortOrder = "${MessageColumns.DATE} DESC LIMIT $MAX_AI_THREAD_MESSAGES",
            ) { message ->
                val sender = message.fromAddresses.firstOrNull()
                AiThreadHeader(
                    folderId = message.folderId,
                    uid = message.messageServerId,
                    sender = sender?.personal?.takeIf { it.isNotBlank() } ?: sender?.address,
                    date = message.messageDate,
                    subject = message.subject,
                )
            }
            headers.mapNotNull { header ->
                try {
                    val message = messagingController.loadMessage(accountId, header.folderId, header.uid)
                    if (isEncryptedOrSigned(message)) return@mapNotNull null
                    val text = MessageFulltextCreator.newInstance().createFulltext(message)?.trim()
                    if (text.isNullOrEmpty() || text.contains(PGP_MARKER)) return@mapNotNull null
                    AiThreadMessage(sender = header.sender, date = header.date, subject = header.subject, text = text)
                } catch (e: Exception) {
                    null
                }
            }
        }
    }

    private fun isEncryptedOrSigned(message: LocalMessage): Boolean {
        val mimeType = message.mimeType.orEmpty().lowercase()
        return mimeType.startsWith("multipart/encrypted") ||
            mimeType.startsWith("multipart/signed") ||
            mimeType.startsWith("application/pkcs7-mime")
    }

    private data class AiThreadHeader(
        val folderId: Long,
        val uid: String,
        val sender: String?,
        val date: Long,
        val subject: String?,
    )

    /**
     * Warns about signs of a scam found by local heuristics. A failure here never breaks the message screen.
     */
    @Suppress("TooGenericExceptionCaught", "SwallowedException", "ReturnCount")
    private fun showPhishingAlert(messageViewInfo: MessageViewInfo) {
        val composeView = messageTopView.findViewById<ComposeView>(R.id.phishing_alert_compose_view) ?: return
        composeView.isVisible = false
        if (!featureFlagProvider.provide(GeneratedFeatureFlagKey.PHISHING_ALERT).isEnabled()) return
        val message = messageViewInfo.message ?: return

        val reasons = try {
            val from = message.from?.firstOrNull()
            PhishingDetector.analyze(
                fromName = from?.personal,
                fromAddress = from?.address,
                replyToAddresses = message.replyTo.orEmpty().map { it.address },
                html = messageViewInfo.text,
            )
        } catch (e: Exception) {
            emptyList()
        }
        if (reasons.isEmpty()) return

        // Only the subject and the number of warning signs leave the device, never the body.
        telegramAlertForwarder.forward(
            TelegramAlert(
                type = TelegramAlertType.Phishing,
                title = messageViewInfo.subject ?: getString(R.string.general_no_subject),
                body = getString(R.string.telegram_phishing_alert_body, reasons.size),
                messageKey = messageReference.toIdentityString(),
            ),
        )

        composeView.isVisible = true
        composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        composeView.setContent {
            themeProvider.WithTheme {
                PhishingAlertCard(
                    reasons = reasons,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
        }
    }

    /**
     * Shows a card for a calendar invitation (`.ics`) found in the message, with a button that opens the calendar
     * app pre-filled. Encrypted messages are left out.
     */
    @Suppress("ReturnCount")
    private fun showCalendarInvite(messageViewInfo: MessageViewInfo) {
        val composeView = messageTopView.findViewById<ComposeView>(R.id.calendar_invite_compose_view) ?: return
        composeView.isVisible = false
        if (!featureFlagProvider.provide(GeneratedFeatureFlagKey.CALENDAR_INVITES).isEnabled()) return
        if (messageViewInfo.cryptoResultAnnotation != null) return
        val rootPart = messageViewInfo.rootPart ?: return

        viewLifecycleOwner.lifecycleScope.launch {
            val invite = withContext(Dispatchers.IO) { CalendarInviteFinder.find(rootPart) } ?: return@launch
            composeView.isVisible = true
            composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            composeView.setContent {
                themeProvider.WithTheme {
                    InviteCard(
                        invite = invite,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }

    /**
     * Shows a card with the main button of a system e-mail ("View details"), opening its link in the browser.
     * Encrypted and signed messages are left out.
     */
    @Suppress("ReturnCount")
    private fun showQuickAction(messageViewInfo: MessageViewInfo) {
        val composeView = messageTopView.findViewById<ComposeView>(R.id.quick_action_compose_view) ?: return
        composeView.isVisible = false
        if (!featureFlagProvider.provide(GeneratedFeatureFlagKey.QUICK_ACTIONS).isEnabled()) return
        if (messageViewInfo.cryptoResultAnnotation != null) return
        val html = messageViewInfo.text
        if (html.isNullOrEmpty()) return

        viewLifecycleOwner.lifecycleScope.launch {
            val action = withContext(Dispatchers.Default) { PrimaryActionExtractor.extract(html) } ?: return@launch
            composeView.isVisible = true
            composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            composeView.setContent {
                themeProvider.WithTheme {
                    QuickActionCard(
                        action = action,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }

    private fun showMessage(messageViewInfo: MessageViewInfo) {
        hideKeyboard()

        val handledByCryptoPresenter = messageCryptoPresenter.maybeHandleShowMessage(
            messageTopView,
            account,
            messageViewInfo,
        )

        if (!handledByCryptoPresenter) {
            messageTopView.showMessage(account, messageViewInfo)

            if (account.isOpenPgpProviderConfigured()) {
                messageTopView.messageHeaderView.setCryptoStatusDisabled()
            } else {
                messageTopView.messageHeaderView.hideCryptoStatus()
            }
        }

        if (messageViewInfo.subject != null) {
            displaySubject(messageViewInfo.subject)
        }
    }

    private fun hideKeyboard() {
        val activity = activity ?: return

        val inputMethodManager = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val decorView = activity.window.decorView
        inputMethodManager.hideSoftInputFromWindow(decorView.applicationWindowToken, 0)
    }

    private fun displayHeaderForLoadingMessage(message: LocalMessage) {
        val showStar = !isOutbox
        messageTopView.setHeaders(message, account, showStar)

        if (account.isOpenPgpProviderConfigured()) {
            messageTopView.messageHeaderView.setCryptoStatusLoading()
        }

        displaySubject(message.subject)
        invalidateMenu()
    }

    private fun displaySubject(subject: String) {
        val displaySubject = subject.ifEmpty { getString(R.string.general_no_subject) }
        messageTopView.setSubject(displaySubject)
    }

    private val messageHeaderClickListener = object : MessageHeaderClickListener {
        override fun onParticipantsContainerClick() {
            val messageDetailsFragment = MessageDetailsFragment.create(messageReference)
            messageDetailsFragment.cryptoResult = messageCryptoPresenter.cryptoResultAnnotation
            messageDetailsFragment.show(parentFragmentManager, "message_details")
        }

        override fun onContactClick(address: String, displayName: String): Boolean {
            if (!featureFlagProvider.provide(GeneratedFeatureFlagKey.CONTACT_PANEL).isEnabled()) return false
            contactPanelState.update { ContactTarget(address, displayName, messageReference.accountId.toString()) }
            return true
        }

        override fun onMenuItemClick(itemId: Int) {
            when (itemId) {
                R.id.reply -> onReply()
                R.id.reply_all -> onReplyAll()
                R.id.forward -> onForward()
                R.id.forward_as_attachment -> onForwardAsAttachment()
                R.id.edit_as_new_message -> onEditAsNewMessage()
                R.id.share -> onSendAlternate()
                R.id.share_whatsapp -> onShareToWhatsApp()
                else -> error("Missing handler for reply menu item $itemId")
            }
        }

        override fun onViewAllAttachmentsClick() {
            showAttachmentListBottomSheet()
        }
    }

    private fun showAttachmentListBottomSheet() {
        val messageViewInfo = mMessageViewInfo ?: return

        val nonInlineAttachments = messageViewInfo.attachments
            ?.filter { !it.inlineAttachment }
            ?.map { AttachmentListItemModel(attachment = it, isLocked = false) }
            .orEmpty()

        val extraNonInlineAttachments = messageViewInfo.extraAttachments
            ?.filter { !it.inlineAttachment }
            ?.map { AttachmentListItemModel(attachment = it, isLocked = true) }
            .orEmpty()

        val allAttachments = nonInlineAttachments + extraNonInlineAttachments
        if (allAttachments.isEmpty()) return

        attachmentListBottomSheetState.update { allAttachments.toPersistentList() }
    }

    private fun onDownloadButtonClicked() {
        messageTopView.disableDownloadButton()
        messageLoaderHelper.downloadCompleteMessage()
    }

    /**
     * Called from UI thread when user select Delete
     */
    fun onDelete() {
        val message = checkNotNull(message)

        if (interactionSettings.isConfirmDelete ||
            interactionSettings.isConfirmDeleteStarred &&
            message.isSet(Flag.FLAGGED)
        ) {
            showDialog(R.id.dialog_confirm_delete)
        } else {
            delete()
        }
    }

    private fun onDisplayPlainText() {
        messageTopView.renderPlainFormat = true
        mMessageViewInfo?.let { showMessage(it) }
    }

    private fun onDisplayHTML() {
        messageTopView.renderPlainFormat = false
        mMessageViewInfo?.let { showMessage(it) }
    }

    private fun isRenderPlainFormat(): Boolean {
        return messageTopView.renderPlainFormat
    }

    private fun delete() {
        disableDeleteMenuItem()

        fragmentListener.performNavigationAfterMessageRemoval()

        messagingController.deleteMessage(messageReference)
    }

    private fun disableDeleteMenuItem() {
        isDeleteMenuItemDisabled = true
        invalidateMenu()
    }

    private fun onRefile(destinationFolderId: Long?) {
        if (destinationFolderId == null || !messagingController.isMoveCapable(account.id)) {
            return
        }

        if (!messagingController.isMoveCapable(messageReference)) {
            Toast.makeText(activity, R.string.move_copy_cannot_copy_unsynced_message, Toast.LENGTH_LONG).show()
            return
        }

        if (destinationFolderId == account.spamFolderId && interactionSettings.isConfirmSpam) {
            this.destinationFolderId = destinationFolderId
            showDialog(R.id.dialog_confirm_spam)
        } else {
            refileMessage(destinationFolderId)
        }
    }

    private fun refileMessage(destinationFolderId: Long) {
        fragmentListener.performNavigationAfterMessageRemoval()

        val sourceFolderId = messageReference.folderId
        messagingController.moveMessage(account.id, sourceFolderId, messageReference, destinationFolderId)
    }

    fun onReply(forceReplyAction: Boolean = false) {
        val message = this.message ?: return

        val additionalActions = replyAllStrategy.getReplyActions(account, message).additionalActions
        if (!forceReplyAction && ReplyAction.REPLY_ALL in additionalActions) {
            messageReaderViewModel.event(Event.OpenMessageReaderBottomSheet())
        } else {
            fragmentListener.onReply(
                messageReference = message.makeMessageReference(),
                decryptionResultForReply = messageCryptoPresenter.decryptionResultForReply,
            )
        }
    }

    fun onReplyAll() {
        val message = checkNotNull(this.message)

        fragmentListener.onReplyAll(
            messageReference = message.makeMessageReference(),
            decryptionResultForReply = messageCryptoPresenter.decryptionResultForReply,
        )
    }

    fun onForward() {
        val message = checkNotNull(this.message)

        fragmentListener.onForward(
            messageReference = message.makeMessageReference(),
            decryptionResultForReply = messageCryptoPresenter.decryptionResultForReply,
        )
    }

    private fun onForwardAsAttachment() {
        val message = checkNotNull(this.message)

        fragmentListener.onForwardAsAttachment(
            messageReference = message.makeMessageReference(),
            decryptionResultForReply = messageCryptoPresenter.decryptionResultForReply,
        )
    }

    private fun onEditAsNewMessage() {
        val message = checkNotNull(this.message)

        fragmentListener.onEditAsNewMessage(message.makeMessageReference())
    }

    fun onMove() {
        check(messagingController.isMoveCapable(account.id))
        checkNotNull(message)

        if (!messagingController.isMoveCapable(messageReference)) {
            Toast.makeText(activity, R.string.move_copy_cannot_copy_unsynced_message, Toast.LENGTH_LONG).show()
            return
        }

        chooseFolderForMoveLauncher.launch(
            input = ChooseFolderResultContract.Input(
                accountId = account.id,
                currentFolderId = messageReference.folderId,
                scrollToFolderId = lastSelectedFolderStore.get(account.id),
                messageReference = messageReference,
            ),
        )
    }

    fun onCopy() {
        check(messagingController.isCopyCapable(account.id))
        checkNotNull(message)

        if (!messagingController.isCopyCapable(messageReference)) {
            Toast.makeText(activity, R.string.move_copy_cannot_copy_unsynced_message, Toast.LENGTH_LONG).show()
            return
        }

        chooseFolderForCopyLauncher.launch(
            input = ChooseFolderResultContract.Input(
                accountId = account.id,
                currentFolderId = messageReference.folderId,
                scrollToFolderId = lastSelectedFolderStore.get(account.id),
                messageReference = messageReference,
            ),
        )
    }

    private fun onMoveToDrafts() {
        fragmentListener.performNavigationAfterMessageRemoval()

        val account = account
        val folderId = messageReference.folderId
        val messages = listOf(messageReference)
        messagingController.moveToDraftsFolder(account.id, folderId, messages)
    }

    fun onArchive() {
        if (!account.hasArchiveFolder()) return

        if (!messagingController.isMoveCapable(messageReference)) {
            Toast.makeText(activity, R.string.move_copy_cannot_copy_unsynced_message, Toast.LENGTH_LONG).show()
            return
        }

        fragmentListener.performNavigationAfterMessageRemoval()
        messagingController.archiveMessage(messageReference)
    }

    private fun onSpam() {
        onRefile(account.spamFolderId)
    }

    @Deprecated("Switch to Activity Result API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode and REQUEST_MASK_LOADER_HELPER == REQUEST_MASK_LOADER_HELPER) {
            val maskedRequestCode = requestCode xor REQUEST_MASK_LOADER_HELPER
            messageLoaderHelper.onActivityResult(maskedRequestCode, resultCode, data)
        } else if (requestCode and REQUEST_MASK_CRYPTO_PRESENTER == REQUEST_MASK_CRYPTO_PRESENTER) {
            val maskedRequestCode = requestCode xor REQUEST_MASK_CRYPTO_PRESENTER
            messageCryptoPresenter.onActivityResult(maskedRequestCode, resultCode, data)
        }
    }

    private fun onMessageDetailsResult(requestKey: String, result: Bundle) {
        when (val action = result.getString(MessageDetailsFragment.RESULT_ACTION)) {
            MessageDetailsFragment.ACTION_SEARCH_KEYS -> {
                messageCryptoPresenter.onClickSearchKey()
            }

            MessageDetailsFragment.ACTION_SHOW_WARNING -> {
                messageCryptoPresenter.onClickShowCryptoWarningDetails()
            }

            else -> {
                error("Unsupported action: $action")
            }
        }
    }

    private fun onCreateDocumentResult(uri: Uri?) {
        if (uri == null) return
        require(uri.scheme == ContentResolver.SCHEME_CONTENT) { "content: URI required" }

        if (pendingEmlExport) {
            // Handle EML export via exporter and reset flag regardless of outcome
            val exportUri = uri
            pendingEmlExport = false
            viewLifecycleOwner.lifecycleScope.launch {
                val ctx = requireContext()
                val rawUri = RawMessageProvider.getRawMessageUri(messageReference)
                val result = messageExporter.export(
                    sourceUri = rawUri.toKmpUri(),
                    destinationUri = exportUri.toKmpUri(),
                )
                if (result.isFailure) {
                    Toast.makeText(ctx, R.string.message_view_status_attachment_not_saved, Toast.LENGTH_LONG).show()
                }
            }
            return
        }

        currentAttachmentViewInfo?.let {
            createAttachmentController(it).saveAttachmentTo(lifecycleScope, uri)
        }
    }

    private fun onOpenDocumentTreeResult(directoryUri: Uri?) {
        if (directoryUri == null) return

        val messageView = mMessageViewInfo ?: return
        val attachments = messageView.attachments.filter { !it.inlineAttachment }
        attachments.forEach {
            currentAttachmentViewInfo = it
            createAttachmentController(it)
                .saveAttachmentToDirectory(lifecycleScope, directoryUri)
        }
    }

    private fun onChooseFolderMoveResult(result: ChooseFolderResultContract.Result?) {
        if (result == null) return

        val destinationFolderId = result.folderId
        val messageReferenceString = result.messageReference
        val messageReference = MessageReference.parse(messageReferenceString)
        if (this.messageReference != messageReference) return

        setLastSelectedFolderId(destinationFolderId)

        fragmentListener.performNavigationAfterMessageRemoval()

        moveMessage(messageReference, destinationFolderId)
    }

    private fun onChooseFolderCopyResult(result: ChooseFolderResultContract.Result?) {
        if (result == null) return

        val destinationFolderId = result.folderId
        val messageReferenceString = result.messageReference
        val messageReference = MessageReference.parse(messageReferenceString)
        if (this.messageReference != messageReference) return

        setLastSelectedFolderId(destinationFolderId)

        copyMessage(messageReference, destinationFolderId)
    }

    private fun setLastSelectedFolderId(folderId: Long) {
        lastSelectedFolderStore.set(account.id, folderId)
    }

    @OptIn(ExperimentalTime::class)
    private fun onExportEml() {
        // Mark this flow as an EML export so the result handler doesn't touch attachment logic
        pendingEmlExport = true
        val subject = message?.subject ?: ""
        val dateMillis = (message?.sentDate ?: message?.internalDate)?.time
        val localDateTime = if (dateMillis != null) {
            Instant.fromEpochMilliseconds(dateMillis)
                .toLocalDateTime(TimeZone.UTC)
        } else {
            // Fallback to current local time if message has no dates
            Instant.fromEpochMilliseconds(System.currentTimeMillis())
                .toLocalDateTime(TimeZone.currentSystemDefault())
        }
        val suggestedName = fileNameSuggester.suggestFileName(subject, localDateTime, "eml")
        try {
            createDocumentLauncher.launch(
                input = CreateDocumentResultContract.Input(
                    title = suggestedName,
                    mimeType = "message/rfc822",
                ),
            )
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(requireContext(), R.string.error_activity_not_found, Toast.LENGTH_LONG).show()
        }
    }

    private fun onSendAlternate() {
        val message = checkNotNull(message)

        val shareIntent = shareIntentBuilder.createShareIntent(message)
        val shareTitle = getString(R.string.send_alternate_chooser_title)
        val chooserIntent = Intent.createChooser(shareIntent, shareTitle)

        startActivity(chooserIntent)
    }

    private fun onShareToWhatsApp() {
        val message = this.message ?: return
        try {
            startActivity(WhatsAppShare.createIntent(shareIntentBuilder.createShareText(message)))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(requireContext(), R.string.share_whatsapp_not_installed, Toast.LENGTH_LONG).show()
        }
    }

    fun onToggleRead() {
        val message = checkNotNull(this.message)
        val isMarkAsUnreadAction = message.isSet(Flag.SEEN)

        toggleFlag(Flag.SEEN)

        if (isMarkAsUnreadAction) {
            fragmentListener.performNavigationAfterMarkAsUnread()
        }
    }

    fun onToggleFlagged() {
        toggleFlag(Flag.FLAGGED)
    }

    private fun toggleFlag(flag: Flag) {
        check(!isOutbox)
        val message = checkNotNull(this.message)

        val newState = !message.isSet(flag)
        messagingController.setFlag(account.id, message.folder.databaseId, listOf(message), flag, newState)

        messageTopView.setHeaders(message, account, true)

        invalidateMenu()
    }

    private fun moveMessage(reference: MessageReference?, folderId: Long) {
        messagingController.moveMessage(account.id, messageReference.folderId, reference, folderId)
    }

    private fun copyMessage(reference: MessageReference?, folderId: Long) {
        messagingController.copyMessage(account.id, messageReference.folderId, reference, folderId)
    }

    private fun showDialog(dialogId: Int) {
        val fragment = when (dialogId) {
            R.id.dialog_confirm_delete -> {
                val title = getString(R.string.dialog_confirm_delete_title)
                val message = getString(R.string.dialog_confirm_delete_message)
                val confirmText = getString(R.string.dialog_confirm_delete_confirm_button)
                val cancelText = getString(R.string.dialog_confirm_delete_cancel_button)
                ConfirmationDialogFragment.newInstance(
                    dialogId,
                    title,
                    message,
                    confirmText,
                    cancelText,
                )
            }

            R.id.dialog_confirm_spam -> {
                val title = getString(R.string.dialog_confirm_spam_title)
                val message = resources.getQuantityString(R.plurals.dialog_confirm_spam_message, 1)
                val confirmText = getString(R.string.dialog_confirm_spam_confirm_button)
                val cancelText = getString(R.string.dialog_confirm_spam_cancel_button)
                ConfirmationDialogFragment.newInstance(
                    dialogId,
                    title,
                    message,
                    confirmText,
                    cancelText,
                )
            }

            R.id.dialog_attachment_progress -> {
                val currentAttachmentViewInfo = checkNotNull(this.currentAttachmentViewInfo)

                val message = getString(R.string.dialog_attachment_progress_title)
                val size = currentAttachmentViewInfo.size
                AttachmentDownloadDialogFragment.newInstance(size, message)
            }

            else -> {
                throw RuntimeException("Called showDialog(int) with unknown dialog id.")
            }
        }

        fragment.setTargetFragment(this, dialogId)
        fragment.show(parentFragmentManager, getDialogTag(dialogId))
    }

    private fun removeDialog(dialogId: Int) {
        if (!isAdded) return

        val fragmentManager = parentFragmentManager

        // Make sure the "show dialog" transaction has been processed when we call  findFragmentByTag() below.
        // Otherwise the fragment won't be found and the dialog will never be dismissed.
        fragmentManager.executePendingTransactions()

        val fragment = fragmentManager.findFragmentByTag(getDialogTag(dialogId)) as DialogFragment?
        fragment?.dismissAllowingStateLoss()
    }

    private fun getDialogTag(dialogId: Int): String {
        return String.format(Locale.US, "dialog-%d", dialogId)
    }

    override fun doPositiveClick(dialogId: Int) {
        if (dialogId == R.id.dialog_confirm_delete) {
            delete()
        } else if (dialogId == R.id.dialog_confirm_spam) {
            val destinationFolderId = checkNotNull(this.destinationFolderId)

            refileMessage(destinationFolderId)
            this.destinationFolderId = null
        }
    }

    override fun doNegativeClick(dialogId: Int) = Unit

    override fun dialogCancelled(dialogId: Int) = Unit

    private val isOutbox: Boolean
        get() = messageReference.folderId == outboxFolderManager.getOutboxFolderIdSync(account.id)

    private val isMessageRead: Boolean
        get() = message?.isSet(Flag.SEEN) == true

    private val isCopyCapable: Boolean
        get() = !isOutbox && messagingController.isCopyCapable(account.id)

    private val isMoveCapable: Boolean
        get() = !isOutbox && messagingController.isMoveCapable(account.id)

    private fun canMessageBeArchived(): Boolean {
        val archiveFolderId = account.archiveFolderId ?: return false
        return messageReference.folderId != archiveFolderId
    }

    private fun canMessageBeMovedToSpam(): Boolean {
        val spamFolderId = account.spamFolderId ?: return false
        return messageReference.folderId != spamFolderId
    }

    private fun canMessageBeUnsubscribed(): Boolean {
        return if (isSubscriptionManagerEnabled()) {
            subscriptionMethod != null
        } else {
            preferredUnsubscribeUri != null
        }
    }

    private fun onUnsubscribe() {
        if (!isSubscriptionManagerEnabled()) {
            onLegacyUnsubscribe()
            return
        }

        val method = subscriptionMethod ?: return
        val confirmationText = when (method) {
            is UnsubscribeMethod.OneClick -> SubscriptionR.string.subscription_confirm_one_click
            is UnsubscribeMethod.Mailto -> SubscriptionR.string.subscription_confirm_mail
            is UnsubscribeMethod.Link -> SubscriptionR.string.subscription_confirm_link
        }

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(SubscriptionR.string.subscription_action)
            .setMessage(confirmationText)
            .setPositiveButton(SubscriptionR.string.subscription_action) { _, _ -> executeUnsubscribe(method) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun onLegacyUnsubscribe() {
        val intent = when (val unsubscribeUri = preferredUnsubscribeUri) {
            is MailtoUnsubscribeUri -> {
                Intent(requireContext(), MessageCompose::class.java).apply {
                    action = Intent.ACTION_VIEW
                    data = unsubscribeUri.uri
                    putExtra(MessageCompose.EXTRA_ACCOUNT, messageReference.accountId.toString())
                }
            }

            is HttpsUnsubscribeUri -> {
                Intent(Intent.ACTION_VIEW, unsubscribeUri.uri)
            }

            else -> error("Unknown UnsubscribeUri - $unsubscribeUri")
        }

        startActivity(intent)
    }

    private fun executeUnsubscribe(method: UnsubscribeMethod) {
        viewLifecycleOwner.lifecycleScope.launch {
            when (val outcome = unsubscribeSender.send(messageReference.accountId.toString(), method)) {
                UnsubscribeOutcome.Done -> {
                    Toast.makeText(requireContext(), SubscriptionR.string.subscription_done, Toast.LENGTH_SHORT).show()
                }

                UnsubscribeOutcome.Failed -> {
                    Toast.makeText(requireContext(), SubscriptionR.string.subscription_failed, Toast.LENGTH_LONG).show()
                }

                is UnsubscribeOutcome.OpenLink -> openUnsubscribeLink(outcome.url)
            }
        }
    }

    private fun openUnsubscribeLink(url: String) {
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure {
            Toast.makeText(requireContext(), SubscriptionR.string.subscription_failed, Toast.LENGTH_LONG).show()
        }
    }

    private fun findSubscriptionMethod(message: Message): UnsubscribeMethod? = ListUnsubscribeParser.parse(
        listUnsubscribe = message.getHeader("List-Unsubscribe").toList(),
        listUnsubscribePost = message.getHeader("List-Unsubscribe-Post").toList(),
    )

    private fun isSubscriptionManagerEnabled(): Boolean {
        return featureFlagProvider.provide(GeneratedFeatureFlagKey.SUBSCRIPTION_MANAGER).isEnabled()
    }

    fun runOnMainThread(runnable: Runnable) {
        requireActivity().runOnUiThread(runnable)
    }

    override fun showAttachmentLoadingDialog() {
        showDialog(R.id.dialog_attachment_progress)
    }

    override fun hideAttachmentLoadingDialogOnMainThread() {
        runOnMainThread {
            removeDialog(R.id.dialog_attachment_progress)
        }
    }

    override fun refreshAttachmentThumbnail(attachment: AttachmentViewInfo) {
        messageTopView.refreshAttachmentThumbnail(attachment)
    }

    private fun markMessageAsOpened() {
        val message = message ?: return

        if (!wasMessageMarkedAsOpened) {
            messagingController.markMessageAsOpened(account.id, message)
            wasMessageMarkedAsOpened = true
        }
    }

    private val messageCryptoMvpView: MessageCryptoMvpView = object : MessageCryptoMvpView {
        override fun redisplayMessage() {
            messageLoaderHelper.asyncReloadMessage()
        }

        @Throws(SendIntentException::class)
        override fun startPendingIntentForCryptoPresenter(intentSender: IntentSender, requestCode: Int) {
            val maskedRequestCode = requestCode or REQUEST_MASK_CRYPTO_PRESENTER
            OpenPgpIntentStarter.startIntentSenderForResult(this@MessageViewFragment, intentSender, maskedRequestCode)
        }

        override fun restartMessageCryptoProcessing() {
            messageTopView.setToLoadingState()
            messageLoaderHelper.asyncRestartMessageCryptoProcessing()
        }

        override fun showCryptoConfigDialog() {
            AccountSettingsActivity.startCryptoSettings(requireActivity(), account.id.toString())
        }
    }

    interface MessageViewFragmentListener {
        fun onForward(messageReference: MessageReference, decryptionResultForReply: Parcelable?)
        fun onForwardAsAttachment(messageReference: MessageReference, decryptionResultForReply: Parcelable?)
        fun onEditAsNewMessage(messageReference: MessageReference)
        fun onReplyAll(messageReference: MessageReference, decryptionResultForReply: Parcelable?)
        fun onReply(messageReference: MessageReference, decryptionResultForReply: Parcelable?)
        fun setProgress(enable: Boolean)
        fun performNavigationAfterMessageRemoval()
        fun performNavigationAfterMarkAsUnread()
    }

    private val messageLoaderCallbacks: MessageLoaderCallbacks = object : MessageLoaderCallbacks {
        override fun onMessageDataLoadFinished(message: LocalMessage) {
            this@MessageViewFragment.message = message

            displayHeaderForLoadingMessage(message)
            messageTopView.setToLoadingState()
            showProgressThreshold = null

            // Only mark the message as opened when the fragment is resumed, i.e. when this is the active message.
            if (isResumed) {
                markMessageAsOpened()
            }
        }

        override fun onMessageDataLoadFailed() {
            Toast.makeText(activity, R.string.status_loading_error, Toast.LENGTH_LONG).show()
            showProgressThreshold = null
        }

        override fun onMessageViewInfoLoadFinished(messageViewInfo: MessageViewInfo) {
            mMessageViewInfo = messageViewInfo
            messageTopView.findViewById<ComposeView>(R.id.ai_attachment_compose_view)?.isVisible = false
            showMessage(messageViewInfo)
            loadPinnedState()
            showPhishingAlert(messageViewInfo)
            showCalendarInvite(messageViewInfo)
            showQuickAction(messageViewInfo)
            showAiSummary(messageViewInfo)
            showAiQuickReplies(messageViewInfo)
            preferredUnsubscribeUri = messageViewInfo.preferredUnsubscribeUri
            subscriptionMethod = if (isSubscriptionManagerEnabled()) {
                findSubscriptionMethod(messageViewInfo.message)
            } else {
                null
            }
            showProgressThreshold = null
        }

        override fun onMessageViewInfoLoadFailed(messageViewInfo: MessageViewInfo) {
            showMessage(messageViewInfo)
            preferredUnsubscribeUri = null
            subscriptionMethod = null
            showProgressThreshold = null
        }

        override fun setLoadingProgress(current: Int, max: Int) {
            val oldShowProgressThreshold = showProgressThreshold

            if (oldShowProgressThreshold == null) {
                showProgressThreshold = SystemClock.elapsedRealtime() + PROGRESS_THRESHOLD_MILLIS
            } else if (oldShowProgressThreshold == 0L || SystemClock.elapsedRealtime() > oldShowProgressThreshold) {
                showProgressThreshold = 0L
                messageTopView.setLoadingProgress(current, max)
            }
        }

        override fun onDownloadErrorMessageNotFound() {
            messageTopView.enableDownloadButton()
            Toast.makeText(requireContext(), R.string.status_invalid_id_error, Toast.LENGTH_LONG).show()
        }

        override fun onDownloadErrorNetworkError() {
            messageTopView.enableDownloadButton()
            Toast.makeText(requireContext(), R.string.status_network_error, Toast.LENGTH_LONG).show()
        }

        override fun startIntentSenderForMessageLoaderHelper(intentSender: IntentSender, requestCode: Int): Boolean {
            if (!isActive) return false

            showProgressThreshold = null
            try {
                val maskedRequestCode = requestCode or REQUEST_MASK_LOADER_HELPER
                OpenPgpIntentStarter.startIntentSenderForResult(
                    this@MessageViewFragment,
                    intentSender,
                    maskedRequestCode,
                )
            } catch (e: SendIntentException) {
                Log.e(TAG, e, "Irrecoverable error calling PendingIntent!")
            }

            return true
        }
    }

    override fun onViewAttachment(attachment: AttachmentViewInfo) {
        currentAttachmentViewInfo = attachment

        createAttachmentController(attachment).viewAttachment(lifecycleScope)
    }

    fun onSaveAllAttachments() {
        try {
            openDocumentTreeLauncher.launch(null)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(requireContext(), R.string.error_activity_not_found, Toast.LENGTH_LONG).show()
        }
    }

    override fun onSaveAttachment(attachment: AttachmentViewInfo) {
        currentAttachmentViewInfo = attachment

        val mimeType = requireNotNull(attachment.mimeType) {
            "Invalid attachment type. The mimeType is null. Attachment = $attachment"
        }

        try {
            createDocumentLauncher.launch(
                input = CreateDocumentResultContract.Input(
                    title = attachment.displayName ?: getString(MessageReaderR.string.unnamed_attachment_title),
                    mimeType = getSaveAttachmentMimeType(attachment.displayName, mimeType),
                ),
            )
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(requireContext(), R.string.error_activity_not_found, Toast.LENGTH_LONG).show()
        }
    }

    private fun createAttachmentController(attachment: AttachmentViewInfo): AttachmentController {
        return AttachmentController(
            context = requireContext(),
            controller = attachmentLoadingController,
            attachmentDisplayController = this,
            attachment = attachment,
            logger = logger,
        )
    }

    private fun isMessageSnoozeEnabled(): Boolean =
        featureFlagProvider.provide(GeneratedFeatureFlagKey.MESSAGE_SNOOZE).isEnabled()

    private fun onSnooze() {
        val reference = messageReference
        SnoozeDialog.show(this) { untilMillis ->
            fragmentListener.performNavigationAfterMessageRemoval()
            snoozeController.snooze(listOf(reference), untilMillis)
        }
    }

    private fun isMessagePinEnabled(): Boolean =
        featureFlagProvider.provide(GeneratedFeatureFlagKey.MESSAGE_PIN).isEnabled()

    private fun loadPinnedState() {
        if (!isMessagePinEnabled()) return
        val key = messageReference.toIdentityString()
        lifecycleScope.launch {
            isMessagePinned = pinnedMessageStore.isPinned(key)
            invalidateMenu()
        }
    }

    private fun togglePinned() {
        val key = messageReference.toIdentityString()
        val accountId = messageReference.accountId
        val pin = !isMessagePinned
        lifecycleScope.launch {
            pinnedMessageStore.setPinned(key, pin)
            isMessagePinned = pin
            invalidateMenu()
            messageListRepository.notifyMessageListChanged(accountId)
            context?.let {
                Toast.makeText(
                    it,
                    if (pin) PinR.string.message_pin_pinned else PinR.string.message_pin_unpinned,
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    private fun invalidateMenu() {
        activity?.invalidateMenu()
    }

    companion object {
        const val REQUEST_MASK_LOADER_HELPER = 1 shl 8
        const val REQUEST_MASK_CRYPTO_PRESENTER = 1 shl 9
        const val PROGRESS_THRESHOLD_MILLIS = 500 * 1000

        private const val ARG_REFERENCE = "reference"
        private const val ARG_SHOW_ACCOUNT_INDICATOR = "showAccountIndicator"

        private const val STATE_WAS_MESSAGE_MARKED_AS_OPENED = "wasMessageMarkedAsOpened"
        private const val STATE_IS_ACTIVE = "isActive"

        private const val MAX_AI_THREAD_MESSAGES = 30
        private const val PGP_MARKER = "-----BEGIN PGP"

        fun newInstance(reference: MessageReference, showAccountIndicator: Boolean): MessageViewFragment {
            return MessageViewFragment().withArguments {
                putString(ARG_REFERENCE, reference.toIdentityString())
                putBoolean(ARG_SHOW_ACCOUNT_INDICATOR, showAccountIndicator)
            }
        }
    }
}
