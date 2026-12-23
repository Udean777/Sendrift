package id.sendrift.com

import android.Manifest
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.update.UpdatePlatform
import id.sendrift.com.ui.SendriftApp
import id.sendrift.com.ui.readInstalledVersionName
import id.sendrift.com.ui.rememberAndroidPlatformBridges
import kotlinx.coroutines.launch

private const val PREFS_NAME = "sendrift_ui_prefs"
private const val KEY_DEVICE_NAME = "device_name"

class MainActivity : ComponentActivity() {
    private val sendrift get() = application as SendriftApplication
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            sendrift.transferNotifications.refreshOffer()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        handleInviteIntent(intent)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                sendrift.store.transferState.collect {
                    when (it) {
                        is TransferState.AwaitingApproval,
                        is TransferState.WaitingForPeerApproval,
                        is TransferState.Transferring,
                        -> requestTransferNotifications()
                        else -> Unit
                    }
                }
            }
        }
        setContent {
            val prefs = remember { getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
            val initialDeviceName =
                remember {
                    prefs.getString(KEY_DEVICE_NAME, null)?.takeIf { it.isNotBlank() }
                        ?: Build.MODEL.ifBlank { "Android" }
                }
            val systemDark = isSystemInDarkTheme()
            var darkTheme by rememberSaveable { mutableStateOf(systemDark) }
            val installedVersion = remember { readInstalledVersionName(this) }
            val bridges = rememberAndroidPlatformBridges(appVersion = installedVersion)

            SystemBarsAppearanceEffect(darkTheme = darkTheme)
            LifecycleEventEffect(Lifecycle.Event.ON_START) {
                sendrift.dispatch(SendriftAction.OnForeground)
            }
            LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
                sendrift.dispatch(SendriftAction.OnBackground)
            }

            SendriftApp(
                store = sendrift.store,
                bridges = bridges,
                updatePlatform = UpdatePlatform.ANDROID,
                initialDeviceName = initialDeviceName,
                onSaveDeviceName = { updated ->
                    prefs.edit { putString(KEY_DEVICE_NAME, updated) }
                },
                updateChecker = sendrift.updateChecker,
                onAction = sendrift::dispatch,
                darkTheme = darkTheme,
                onToggleTheme = { darkTheme = !darkTheme },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleInviteIntent(intent)
    }

    private fun handleInviteIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val uri = intent.data ?: return
        val validLocation =
            (uri.scheme == "https" && uri.host == "sendrift.pages.dev" && uri.path?.trimEnd('/') == "/app") ||
                (
                    uri.scheme == "sendrift" &&
                        uri.host == "join" &&
                        uri.path
                            .orEmpty()
                            .trimEnd('/')
                            .isEmpty()
                )
        if (!validLocation || uri.userInfo != null) return
        val raw = uri.toString()
        if (raw.length <= 2048 && (raw.contains("#invite=") || raw.contains("room="))) {
            val code = if (raw.contains("#invite=")) raw else uri.getQueryParameter("room") ?: return
            sendrift.dispatch(SendriftAction.SetRelayRoom(code))
        }
    }

    private fun requestTransferNotifications() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val permission = Manifest.permission.POST_NOTIFICATIONS
        if (ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED) return
        val preferences = getPreferences(MODE_PRIVATE)
        if (preferences.getBoolean("requestedTransferNotifications", false)) return
        preferences.edit { putBoolean("requestedTransferNotifications", true) }
        notificationPermission.launch(permission)
    }
}

@Composable
private fun SystemBarsAppearanceEffect(darkTheme: Boolean) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        DisposableEffect(view, darkTheme) {
            val activity = view.context.findActivity()
            if (activity != null) {
                activity.enableEdgeToEdge(
                    statusBarStyle =
                        if (darkTheme) {
                            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                        } else {
                            SystemBarStyle.light(
                                android.graphics.Color.TRANSPARENT,
                                android.graphics.Color.TRANSPARENT,
                            )
                        },
                    navigationBarStyle =
                        if (darkTheme) {
                            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                        } else {
                            SystemBarStyle.light(
                                android.graphics.Color.TRANSPARENT,
                                android.graphics.Color.TRANSPARENT,
                            )
                        },
                )
                val insetsController = WindowCompat.getInsetsController(activity.window, view)
                insetsController.isAppearanceLightStatusBars = !darkTheme
                insetsController.isAppearanceLightNavigationBars = !darkTheme
            }
            onDispose {}
        }
    }
}

private tailrec fun Context.findActivity(): ComponentActivity? =
    when (this) {
        is ComponentActivity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
