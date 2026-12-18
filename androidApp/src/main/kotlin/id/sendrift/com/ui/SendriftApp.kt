package id.sendrift.com.ui

import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.sendrift.com.features.transfer.data.TransferRecordStatus
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.DiscoveryStatus
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.SendriftTransferStore
import id.sendrift.com.features.transfer.presentation.SendriftUiEvent
import id.sendrift.com.features.transfer.presentation.SendriftUiState
import id.sendrift.com.features.transfer.presentation.isActiveTransferSession
import id.sendrift.com.features.update.UpdateChecker
import id.sendrift.com.ui.components.ConfirmSendSheet
import id.sendrift.com.ui.components.IncomingApprovalSheet
import id.sendrift.com.ui.components.SettingsSheet
import id.sendrift.com.ui.components.SettingsTab
import id.sendrift.com.ui.components.UpdateSheet
import id.sendrift.com.ui.components.readInstalledVersionName
import id.sendrift.com.ui.shell.StationShell
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.receiveAsFlow

internal enum class SendriftTab(
    val tag: String,
    val title: String,
) {
    NEARBY("tab_nearby", "Share"),
    QUEUE("tab_queue", "Transfers"),
    HISTORY("tab_history", "History"),
}

private const val PREFS_NAME = "sendrift_ui_prefs"
private const val KEY_DEVICE_NAME = "device_name"

@Composable
fun SendriftApp(
    store: SendriftTransferStore,
    updateChecker: UpdateChecker = remember { UpdateChecker() },
    onAction: (SendriftAction) -> Unit = store::dispatch,
) {
    val uiState by store.uiState.collectAsStateWithLifecycle()
    var currentTab by rememberSaveable { mutableStateOf(SendriftTab.NEARBY) }
    var draftResetKey by rememberSaveable { mutableIntStateOf(0) }
    var updateSheetOpen by rememberSaveable { mutableStateOf(false) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var settingsTab by rememberSaveable { mutableStateOf(SettingsTab.DEVICE) }
    val systemDark = isSystemInDarkTheme()
    var darkTheme by rememberSaveable { mutableStateOf(systemDark) }
    val context = LocalContext.current
    val installedVersion = remember(context) { readInstalledVersionName(context) }
    val prefs = remember(context) { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    var deviceName by rememberSaveable {
        mutableStateOf(
            prefs.getString(KEY_DEVICE_NAME, null)?.takeIf { it.isNotBlank() }
                ?: Build.MODEL.ifBlank { "Android" },
        )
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

    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        store.dispatch(SendriftAction.OnForeground)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        store.dispatch(SendriftAction.OnBackground)
    }

    LaunchedEffect(store, showMessage) {
        store.events.collect { event ->
            when (event) {
                is SendriftUiEvent.Message -> showMessage(SendriftMessage(event.text))
            }
        }
    }

    SendriftAppContent(
        uiState = uiState,
        currentTab = currentTab,
        draftResetKey = draftResetKey,
        darkTheme = darkTheme,
        deviceName = deviceName,
        settingsOpen = settingsOpen,
        settingsTab = settingsTab,
        snackbarHostState = snackbarHostState,
        onSelectTab = { currentTab = it },
        onResetDraft = { draftResetKey += 1 },
        onToggleTheme = { darkTheme = !darkTheme },
        onOpenSettings = { tab ->
            settingsTab = tab
            settingsOpen = true
        },
        onDismissSettings = { settingsOpen = false },
        onSaveDeviceName = { updated ->
            deviceName = updated
            prefs.edit { putString(KEY_DEVICE_NAME, updated) }
            showMessage(SendriftMessage("Device name saved", SendriftMessageTone.SUCCESS))
        },
        onCheckUpdates = { updateSheetOpen = true },
        updateSheetOpen = updateSheetOpen,
        installedVersion = installedVersion,
        updateChecker = updateChecker,
        onDismissUpdateSheet = { updateSheetOpen = false },
        onAction = onAction,
        onShowMessage = showMessage,
    )
}

@Composable
internal fun SendriftAppContent(
    uiState: SendriftUiState,
    currentTab: SendriftTab,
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
    updateChecker: UpdateChecker? = null,
    onDismissUpdateSheet: () -> Unit = {},
) {
    SendriftTheme(darkTheme = darkTheme) {
        SystemBarsAppearanceEffect(darkTheme = darkTheme)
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
        ) { innerPadding ->
            BoxWithConstraints(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(
                            bottom = innerPadding.calculateBottomPadding(),
                        ),
            ) {
                val isWide = maxWidth >= 800.dp

                CompositionLocalProvider(LocalTransferPromptVisible provides uiState.transferState.hasApprovalPrompt()) {
                    StationShell(
                        uiState = uiState,
                        currentTab = currentTab,
                        draftResetKey = draftResetKey,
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

                if (!uiState.transferState.hasApprovalPrompt() && LocalWindowInfo.current.isWindowFocused) {
                    SendriftSnackbarHost(
                        hostState = snackbarHostState,
                        modifier =
                            Modifier
                                .align(Alignment.BottomCenter)
                                .consumeWindowInsets(PaddingValues(bottom = innerPadding.calculateBottomPadding()))
                                .imePadding()
                                .padding(bottom = 20.dp)
                                .padding(horizontal = 20.dp),
                    )
                }
            }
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
            onCheckUpdates = onCheckUpdates,
            onAction = onAction,
            onShowMessage = onShowMessage,
        )

        if (updateChecker != null) {
            UpdateSheet(
                visible = updateSheetOpen,
                installedVersion = installedVersion,
                updateChecker = updateChecker,
                onDismiss = onDismissUpdateSheet,
                onShowMessage = onShowMessage,
            )
        }

        val activePrompt =
            when (val state = uiState.transferState) {
                is TransferState.ConfirmingSend -> state
                is TransferState.AwaitingApproval -> state
                else -> null
            }
        val focusManager = LocalFocusManager.current
        LaunchedEffect(activePrompt != null) {
            if (activePrompt != null) focusManager.clearFocus(force = true)
        }
        var lastPrompt by remember { mutableStateOf<TransferState?>(null) }
        if (activePrompt != null) {
            lastPrompt = activePrompt
        }

        SendriftModalOverlay(
            visible = activePrompt != null,
            onDismiss = {
                when (val current = lastPrompt) {
                    is TransferState.ConfirmingSend ->
                        onAction(SendriftAction.CancelSendConfirmation(current.session.sessionId))
                    is TransferState.AwaitingApproval ->
                        onAction(SendriftAction.DeclineTransfer(current.session.sessionId))
                    else -> Unit
                }
            },
            dismissible = lastPrompt !is TransferState.AwaitingApproval,
        ) {
            when (val prompt = lastPrompt) {
                is TransferState.ConfirmingSend -> {
                    ConfirmSendSheet(
                        session = prompt.session,
                        localDeviceName = deviceName,
                        onConfirm = {
                            onDismissSettings()
                            onResetDraft()
                            onSelectTab(SendriftTab.QUEUE)
                            onAction(SendriftAction.ConfirmSend(prompt.session.sessionId))
                        },
                        onCancel = {
                            onAction(SendriftAction.CancelSendConfirmation(prompt.session.sessionId))
                        },
                    )
                }

                is TransferState.AwaitingApproval -> {
                    IncomingApprovalSheet(
                        session = prompt.session,
                        localDeviceName = deviceName,
                        verificationCode = prompt.verificationCode,
                        expiresAtMs = prompt.expiresAtMs,
                        onAccept = {
                            onDismissSettings()
                            onSelectTab(SendriftTab.QUEUE)
                            onAction(SendriftAction.AcceptTransfer(prompt.session.sessionId))
                        },
                        onDecline = {
                            onAction(SendriftAction.DeclineTransfer(prompt.session.sessionId))
                        },
                    )
                }

                else -> Unit
            }
        }
    }
}

private fun TransferState.hasApprovalPrompt(): Boolean = this is TransferState.ConfirmingSend || this is TransferState.AwaitingApproval

@Composable
private fun SystemBarsAppearanceEffect(darkTheme: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    val activity = remember(view) { view.context.findComponentActivity() }
    DisposableEffect(activity, view, darkTheme) {
        if (activity != null) {
            val transparent = android.graphics.Color.TRANSPARENT
            val barStyle =
                if (darkTheme) {
                    SystemBarStyle.dark(transparent)
                } else {
                    SystemBarStyle.light(transparent, transparent)
                }
            activity.enableEdgeToEdge(
                statusBarStyle = barStyle,
                navigationBarStyle = barStyle,
            )
            val insetsController = WindowCompat.getInsetsController(activity.window, view)
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
        onDispose {}
    }
}

private tailrec fun Context.findComponentActivity(): ComponentActivity? =
    when (this) {
        is ComponentActivity -> this
        is ContextWrapper -> baseContext.findComponentActivity()
        else -> null
    }

@Preview(showBackground = true)
@Composable
internal fun SendriftAppContentPreview() {
    val previewPeers =
        listOf(
            PeerDevice(
                id = "peer-1",
                name = "iPhone 16 Pro",
                host = "192.168.1.24",
                port = 52891,
                os = DeviceOS.IOS,
                isTrusted = true,
            ),
        )
    val previewState =
        SendriftUiState(
            discoveredPeers = previewPeers,
            discoveryStatus = DiscoveryStatus.Scanning(peers = previewPeers),
            isDiscovering = true,
        )
    SendriftAppContent(
        uiState = previewState,
        currentTab = SendriftTab.NEARBY,
        darkTheme = false,
        deviceName = "Pixel 9 Pro",
        snackbarHostState = remember { SnackbarHostState() },
        onSelectTab = {},
        onToggleTheme = {},
        onAction = {},
        onShowMessage = {},
    )
}
