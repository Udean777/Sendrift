package id.sendrift.com

import android.app.Application
import android.content.Intent
import android.widget.Toast
import androidx.core.content.ContextCompat
import id.sendrift.com.core.di.SendriftAndroidContainer
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.SendriftTransferStore
import id.sendrift.com.features.update.UpdateChecker
import id.sendrift.com.notifications.TransferForegroundService
import id.sendrift.com.notifications.TransferNotifications
import id.sendrift.com.notifications.matches
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

internal class SendriftApplication : Application() {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    lateinit var store: SendriftTransferStore
        private set
    lateinit var transferNotifications: TransferNotifications
        private set
    lateinit var updateChecker: UpdateChecker
        private set

    override fun onCreate() {
        super.onCreate()
        SendriftAndroidContainer.start(this)
        store = SendriftAndroidContainer.getTransferStore()
        updateChecker = SendriftAndroidContainer.getUpdateChecker()
        transferNotifications = TransferNotifications(this, store, applicationScope).also { it.start() }
    }

    override fun onTerminate() {
        transferNotifications.close()
        updateChecker.close()
        applicationScope.cancel()
        super.onTerminate()
    }

    fun dispatch(action: SendriftAction) {
        if (!store.matches(action)) return
        val sessionId =
            when (action) {
                is SendriftAction.ConfirmSend -> action.sessionId
                is SendriftAction.AcceptTransfer -> action.sessionId
                else -> null
            }
        if (sessionId != null) {
            try {
                ContextCompat.startForegroundService(
                    this,
                    Intent(this, TransferForegroundService::class.java).putExtra(TransferNotifications.SESSION_ID, sessionId),
                )
            } catch (_: RuntimeException) {
                Toast.makeText(this, "Keep Sendrift open while this transfer runs", Toast.LENGTH_LONG).show()
            }
        }
        store.dispatch(action)
    }
}
