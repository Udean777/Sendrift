package id.sendrift.com.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferRecordStatus
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.SendriftTransferStore
import id.sendrift.com.features.transfer.presentation.SendriftUiEvent
import id.sendrift.com.features.transfer.presentation.SendriftUiState
import id.sendrift.com.features.transfer.presentation.isActiveTransferSession
import id.sendrift.com.features.update.UpdateChecker
import id.sendrift.com.features.update.UpdatePlatform
import id.sendrift.com.ui.components.ConfirmSendSheet
import id.sendrift.com.ui.components.IncomingApprovalSheet
import id.sendrift.com.ui.components.SettingsSheet
import id.sendrift.com.ui.components.SettingsTab
import id.sendrift.com.ui.components.TransferPrompt
import id.sendrift.com.ui.components.UpdateSheet
import id.sendrift.com.ui.platform.LocalPlatformBridges
import id.sendrift.com.ui.platform.PlatformBridges
import id.sendrift.com.ui.shell.StationShell
import id.sendrift.com.ui.theme.LocalTransferPromptVisible
import id.sendrift.com.ui.theme.SendriftMessage
import id.sendrift.com.ui.theme.SendriftMessageTone
import id.sendrift.com.ui.theme.SendriftSnackbarHost
import id.sendrift.com.ui.theme.SendriftTheme
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.receiveAsFlow

enum class SendriftTab(
    val tag: String,
    val title: String,
) {
    NEARBY("tab_nearby", "Share"),
    QUEUE("tab_queue", "Transfers"),
    HISTORY("tab_history", "History"),
}

@Composable
fun SendriftApp(
    store: SendriftTransferStore,
    bridges: PlatformBridges,
    updatePlatform: UpdatePlatform,
    initialDeviceName: String,
    onSaveDeviceName: (String) -> Unit,
    updateChecker: UpdateChecker = remember { UpdateChecker() },
    onAction: (SendriftAction) -> Unit = store::dispatch,
    darkTheme: Boolean? = null,
    onToggleTheme: (() -> Unit)? = null,
    updateSheetOpen: Boolean? = null,
    onUpdateSheetOpenChange: ((Boolean) -> Unit)? = null,
    externalStagedItemsFlow: Flow<List<TransferItem>> = emptyFlow(),
) {
    val uiState by store.uiState.collectAsState()
    var currentTab by rememberSaveable { mutableStateOf(SendriftTab.NEARBY) }
    var draftResetKey by rememberSaveable { mutableIntStateOf(0) }
    var stagedItems by remember { mutableStateOf<List<TransferItem>>(emptyList()) }
    var internalUpdateSheetOpen by rememberSaveable { mutableStateOf(false) }
    val resolvedUpdateSheetOpen = updateSheetOpen ?: internalUpdateSheetOpen
    val setUpdateSheetOpen: (Boolean) -> Unit = { next ->
        onUpdateSheetOpenChange?.invoke(next) ?: run { internalUpdateSheetOpen = next }
    }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var settingsTab by rememberSaveable { mutableStateOf(SettingsTab.DEVICE) }
    val systemDark = isSystemInDarkTheme()
    var internalDarkTheme by rememberSaveable { mutableStateOf(systemDark) }
    val resolvedDarkTheme = darkTheme ?: internalDarkTheme
    val resolvedToggleTheme: () -> Unit = onToggleTheme ?: { internalDarkTheme = !internalDarkTheme }
    var deviceName by rememberSaveable(initialDeviceName) { mutableStateOf(initialDeviceName) }

    LaunchedEffect(initialDeviceName) {
        if (initialDeviceName.isNotBlank()) {
            onAction(SendriftAction.UpdateDeviceName(initialDeviceName))
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val messages = remember(store) { Channel<SendriftMessage>(Channel.CONFLATED) }
    val windowInfo = LocalWindowInfo.current
    val canShowSnackbar = windowInfo.isWindowFocused && !uiState.transferState.hasApprovalPrompt()
    val showMessage: (SendriftMessage) -> Unit =
        remember(messages, store, windowInfo) {
            { message ->
                if (windowInfo.isWindowFocused &&
                    !store.uiState.value.transferState
                        .hasApprovalPrompt()
                ) {
                    messages.trySend(message)
                }
            }
        }

    LaunchedEffect(messages, canShowSnackbar) {
        if (canShowSnackbar) {
            messages.receiveAsFlow().collectLatest { message ->
                snackbarHostState.showSnackbar(message)
            }
        } else {
            messages.tryReceive()
        }
    }

    LaunchedEffect(store, showMessage) {
        store.events.collect { event ->
            when (event) {
                is SendriftUiEvent.Message -> showMessage(SendriftMessage(event.text))
            }
        }
    }

    LaunchedEffect(externalStagedItemsFlow) {
        externalStagedItemsFlow.collect { incoming ->
            if (incoming.isNotEmpty()) {
                stagedItems = stagedItems + incoming
                currentTab = SendriftTab.NEARBY
            }
        }
    }

    LaunchedEffect(uiState.transferState::class) {
        val activeOrDone =
            uiState.transferState is TransferState.WaitingForPeerApproval ||
                uiState.transferState is TransferState.Transferring ||
                uiState.transferState is TransferState.Completed
        if (activeOrDone) {
            currentTab = SendriftTab.QUEUE
        }
    }

    CompositionLocalProvider(LocalPlatformBridges provides bridges) {
        SendriftAppContent(
            uiState = uiState,
            currentTab = currentTab,
            stagedItems = stagedItems,
            onStagedItemsChange = { stagedItems = it },
            darkTheme = resolvedDarkTheme,
            deviceName = deviceName,
            snackbarHostState = snackbarHostState,
            onSelectTab = { currentTab = it },
            onToggleTheme = resolvedToggleTheme,
            onAction = onAction,
            onShowMessage = showMessage,
            draftResetKey = draftResetKey,
            onResetDraft = {
                stagedItems = emptyList()
                draftResetKey += 1
            },
            settingsOpen = settingsOpen,
            settingsTab = settingsTab,
            onOpenSettings = { tab ->
                settingsTab = tab
                settingsOpen = true
            },
            onDismissSettings = { settingsOpen = false },
            onSaveDeviceName = { updated ->
                deviceName = updated
                onAction(SendriftAction.UpdateDeviceName(updated))
                onSaveDeviceName(updated)
                showMessage(SendriftMessage("Device name saved", SendriftMessageTone.SUCCESS))
            },
            onCheckUpdates = { setUpdateSheetOpen(true) },
            updateSheetOpen = resolvedUpdateSheetOpen,
            installedVersion = bridges.capabilities.appVersion,
            updatePlatform = updatePlatform,
            updateChecker = updateChecker,
            onDismissUpdateSheet = { setUpdateSheetOpen(false) },
        )
    }
}

@Composable
internal fun SendriftAppContent(
    uiState: SendriftUiState,
    currentTab: SendriftTab,
    stagedItems: List<TransferItem>,
    onStagedItemsChange: (List<TransferItem>) -> Unit,
    darkTheme: Boolean,
    deviceName: String,
    snackbarHostState: SnackbarHostState,
    onSelectTab: (SendriftTab) -> Unit,
    onToggleTheme: () -> Unit,
    onAction: (SendriftAction) -> Unit,
    onShowMessage: (SendriftMessage) -> Unit,
    modifier: Modifier = Modifier,
    draftResetKey: Int = 0,
    onResetDraft: () -> Unit = {},
    settingsOpen: Boolean = false,
    settingsTab: SettingsTab = SettingsTab.DEVICE,
    onOpenSettings: (SettingsTab) -> Unit = {},
    onDismissSettings: () -> Unit = {},
    onSaveDeviceName: (String) -> Unit = {},
    onCheckUpdates: () -> Unit = {},
    updateSheetOpen: Boolean = false,
    installedVersion: String = "unknown",
    updatePlatform: UpdatePlatform = UpdatePlatform.ANDROID,
    updateChecker: UpdateChecker? = null,
    onDismissUpdateSheet: () -> Unit = {},
) {
    SendriftTheme(darkTheme = darkTheme) {
        val isTransferActive by remember(uiState.transferState) {
            derivedStateOf { uiState.transferState.isActiveTransferSession() }
        }
        val recentCompleted by remember(uiState.historyRecords) {
            derivedStateOf {
                uiState.historyRecords.firstOrNull { it.status == TransferRecordStatus.COMPLETED }
            }
        }
        val networkLabel =
            remember(uiState.relayInvite, uiState.relayRoomCode) {
                when {
                    uiState.relayInvite != null -> "Private room"
                    !uiState.relayRoomCode.isNullOrBlank() -> "Room ${uiState.relayRoomCode}"
                    else -> "Local network"
                }
            }

        Scaffold(
            modifier = modifier,
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
        ) { _ ->
            SelectionContainer {
                BoxWithConstraints(
                    modifier = Modifier.fillMaxSize(),
                ) {
                    val isWide = maxWidth >= 800.dp

                    CompositionLocalProvider(LocalTransferPromptVisible provides uiState.transferState.hasApprovalPrompt()) {
                        StationShell(
                            uiState = uiState,
                            currentTab = currentTab,
                            draftResetKey = draftResetKey,
                            stagedItems = stagedItems,
                            onStagedItemsChange = onStagedItemsChange,
                            isWide = isWide,
                            deviceName = deviceName,
                            networkLabel = networkLabel,
                            darkTheme = darkTheme,
                            isTransferActive = isTransferActive,
                            recentCompleted = recentCompleted,
                            onSelectTab = onSelectTab,
                            onToggleTheme = onToggleTheme,
                            onOpenSettings = onOpenSettings,
                            onCheckUpdates = onCheckUpdates,
                            onAction = onAction,
                            onShowMessage = onShowMessage,
                        )
                    }

                    SettingsSheet(
                        visible = settingsOpen && !uiState.transferState.hasApprovalPrompt(),
                        initialTab = settingsTab,
                        uiState = uiState,
                        deviceName = deviceName,
                        networkLabel = networkLabel,
                        darkTheme = darkTheme,
                        busy = isTransferActive,
                        onDismiss = onDismissSettings,
                        onSaveDeviceName = onSaveDeviceName,
                        onToggleTheme = onToggleTheme,
                        onCheckUpdates = {
                            onDismissSettings()
                            onCheckUpdates()
                        },
                        onAction = onAction,
                        onShowMessage = onShowMessage,
                    )

                    if (updateChecker != null) {
                        UpdateSheet(
                            visible = updateSheetOpen && !uiState.transferState.hasApprovalPrompt(),
                            installedVersion = installedVersion,
                            platform = updatePlatform,
                            updateChecker = updateChecker,
                            onDismiss = onDismissUpdateSheet,
                            onShowMessage = onShowMessage,
                        )
                    }

                    val focusManager = LocalFocusManager.current
                    LaunchedEffect(uiState.transferState.hasApprovalPrompt()) {
                        if (uiState.transferState.hasApprovalPrompt()) {
                            focusManager.clearFocus(force = true)
                        }
                    }

                    when (val transferState = uiState.transferState) {
                        is TransferState.ConfirmingSend -> {
                            TransferPrompt(
                                onDismiss = {
                                    onAction(SendriftAction.CancelSendConfirmation(transferState.session.sessionId))
                                },
                            ) {
                                ConfirmSendSheet(
                                    session = transferState.session,
                                    localDeviceName = deviceName,
                                    onConfirm = {
                                        onAction(SendriftAction.ConfirmSend(transferState.session.sessionId))
                                        onResetDraft()
                                        onSelectTab(SendriftTab.QUEUE)
                                    },
                                    onCancel = {
                                        onAction(SendriftAction.CancelSendConfirmation(transferState.session.sessionId))
                                    },
                                )
                            }
                        }

                        is TransferState.AwaitingApproval -> {
                            TransferPrompt(
                                onDismiss = {
                                    onAction(SendriftAction.DeclineTransfer(transferState.session.sessionId))
                                },
                            ) {
                                IncomingApprovalSheet(
                                    session = transferState.session,
                                    localDeviceName = deviceName,
                                    verificationCode = transferState.verificationCode,
                                    expiresAtMs = transferState.expiresAtMs,
                                    onAccept = {
                                        onAction(SendriftAction.AcceptTransfer(transferState.session.sessionId))
                                        onSelectTab(SendriftTab.QUEUE)
                                    },
                                    onDecline = {
                                        onAction(SendriftAction.DeclineTransfer(transferState.session.sessionId))
                                    },
                                )
                            }
                        }

                        else -> Unit
                    }

                    Box(
                        modifier =
                            Modifier
                                .align(Alignment.BottomCenter)
                                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                                .padding(horizontal = 16.dp, vertical = 16.dp),
                    ) {
                        DisableSelection {
                            SendriftSnackbarHost(hostState = snackbarHostState)
                        }
                    }
                }
            }
        }
    }
}

private fun TransferState.hasApprovalPrompt(): Boolean = this is TransferState.ConfirmingSend || this is TransferState.AwaitingApproval
