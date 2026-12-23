package id.sendrift.com

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.ui.SendriftApp
import kotlinx.coroutines.launch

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
            SendriftApp(
                store = sendrift.store,
                updateChecker = sendrift.updateChecker,
                onAction = sendrift::dispatch,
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
