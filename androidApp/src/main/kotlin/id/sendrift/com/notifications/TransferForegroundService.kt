package id.sendrift.com.notifications

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import id.sendrift.com.SendriftApplication
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.presentation.SendriftAction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

internal class TransferForegroundService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val sendrift get() = application as SendriftApplication
    private var sessionId: String? = null
    private var observer: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        val requestedSession = intent?.getStringExtra(TransferNotifications.SESSION_ID)
        if (intent == null || requestedSession == null) {
            if (sessionId == null) stopSelf(startId)
            return START_NOT_STICKY
        }
        val state = sendrift.store.transferState.value
        if (intent.action == TransferNotifications.CANCEL) {
            if (requestedSession == sessionId) {
                sendrift.store.dispatch(SendriftAction.CancelTransfer(requestedSession))
            } else if (sessionId == null) {
                stopSelf(startId)
            }
            return START_NOT_STICKY
        }

        if (!isStartingOrRunning(state, requestedSession)) {
            if (sessionId == null) stopSelf(startId)
            return START_NOT_STICKY
        }
        val notifications = sendrift.transferNotifications
        try {
            ServiceCompat.startForeground(
                this,
                TransferNotifications.PROGRESS_NOTIFICATION_ID,
                notifications.progress(requestedSession, state.toTransferProgress()),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
            )
        } catch (_: RuntimeException) {
            stopTransferService()
            return START_NOT_STICKY
        }
        sessionId = requestedSession
        if (wakeLock == null) {
            val powerManager = getSystemService(PowerManager::class.java)
            wakeLock =
                powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Sendrift:Transfer").apply {
                    acquire(MAX_WAKE_LOCK_MS)
                }
        }
        observer?.cancel()
        observer =
            scope.launch {
                var lastNotifiedAtMs = 0L
                var lastNotifiedTitle: String? = null
                sendrift.store.transferState
                    .map { current -> isStartingOrRunning(current, requestedSession) to current.toTransferProgress() }
                    .distinctUntilChanged()
                    .collect { (running, progress) ->
                        if (!running) {
                            stopTransferService()
                        } else if (progress != null) {
                            val now = SystemClock.elapsedRealtime()
                            val shouldNotify =
                                progress.title != lastNotifiedTitle ||
                                    progress.percent == null ||
                                    progress.percent >= 100 ||
                                    lastNotifiedAtMs == 0L ||
                                    now - lastNotifiedAtMs >= PROGRESS_NOTIFY_INTERVAL_MS
                            if (shouldNotify) {
                                lastNotifiedAtMs = now
                                lastNotifiedTitle = progress.title
                                notifications.notifyProgress(notifications.progress(requestedSession, progress))
                            }
                        }
                    }
            }
        return START_NOT_STICKY
    }

    override fun onTimeout(
        startId: Int,
        fgsType: Int,
    ) {
        sessionId?.let {
            sendrift.store.dispatch(SendriftAction.InterruptTransfer(it, "Android stopped the background transfer"))
        }
        stopTransferService()
    }

    override fun onDestroy() {
        scope.cancel()
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        super.onDestroy()
    }

    private fun stopTransferService() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private companion object {
        const val MAX_WAKE_LOCK_MS = 6 * 60 * 60 * 1_000L
        const val PROGRESS_NOTIFY_INTERVAL_MS = 500L
    }

    private fun isStartingOrRunning(
        state: TransferState,
        expectedSession: String,
    ): Boolean =
        when (state) {
            is TransferState.ConfirmingSend -> state.session.sessionId == expectedSession
            is TransferState.AwaitingApproval -> state.session.sessionId == expectedSession
            else -> state.toTransferProgress()?.sessionId == expectedSession
        }
}
