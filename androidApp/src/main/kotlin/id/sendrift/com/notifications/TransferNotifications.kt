package id.sendrift.com.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import id.sendrift.com.MainActivity
import id.sendrift.com.R
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.SendriftTransferStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal class TransferNotifications(
    private val context: Context,
    private val store: SendriftTransferStore,
    private val scope: CoroutineScope,
) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private var shownOfferId: String? = null
    private var observerJob: Job? = null

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(OFFER_CHANNEL, "Transfer offers", NotificationManager.IMPORTANCE_HIGH))
            manager.createNotificationChannel(
                NotificationChannel(PROGRESS_CHANNEL, "Transfer progress", NotificationManager.IMPORTANCE_LOW),
            )
        }
    }

    fun start() {
        if (observerJob?.isActive == true) return
        observerJob =
            scope.launch {
                store.transferState.collect { refreshOffer() }
            }
    }

    fun close() {
        observerJob?.cancel()
        observerJob = null
    }

    fun refreshOffer() {
        val offer = store.transferState.value as? TransferState.AwaitingApproval
        if (offer == null || (offer.expiresAtMs > 0L && offer.expiresAtMs <= System.currentTimeMillis())) {
            if (shownOfferId != null) manager.cancel(OFFER_NOTIFICATION_ID)
            shownOfferId = null
            return
        }
        if (shownOfferId == offer.session.sessionId) return
        if (!canShowNotifications()) return

        val session = offer.session
        val validForMs = if (offer.expiresAtMs > 0L) (offer.expiresAtMs - System.currentTimeMillis()).coerceAtLeast(1L) else 0L
        val notification =
            builder(OFFER_CHANNEL)
                .setContentTitle("Incoming Sendrift transfer")
                .setContentText("${session.peer.name} · Code ${offer.verificationCode}")
                .setCategory(NotificationCompat.CATEGORY_EVENT)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(openSendrift())
                .setOnlyAlertOnce(true)
                .setTimeoutAfter(validForMs)
                .addAction(offerAction("Accept", ACCEPT, session.sessionId))
                .addAction(offerAction("Decline", DECLINE, session.sessionId))
                .build()
        if (post(OFFER_NOTIFICATION_ID, notification)) shownOfferId = session.sessionId
    }

    fun progress(
        sessionId: String,
        progress: TransferProgress?,
    ): Notification {
        val cancelIntent =
            Intent(context, TransferForegroundService::class.java).apply {
                action = CANCEL
                data = actionUri(CANCEL, sessionId)
                putExtra(SESSION_ID, sessionId)
            }
        return builder(PROGRESS_CHANNEL)
            .setContentTitle(progress?.title ?: "Sendrift transfer")
            .setContentText(progress?.peerName)
            .setContentIntent(openSendrift())
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setProgress(100, progress?.percent ?: 0, progress?.percent == null)
            .addAction(0, "Cancel", PendingIntent.getService(context, 0, cancelIntent, PendingIntent.FLAG_IMMUTABLE))
            .build()
    }

    fun notifyProgress(notification: Notification) {
        post(PROGRESS_NOTIFICATION_ID, notification)
    }

    private fun post(
        id: Int,
        notification: Notification,
    ): Boolean {
        if (!canShowNotifications()) return false
        return try {
            manager.notify(id, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    private fun canShowNotifications(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return manager.areNotificationsEnabled()
    }

    private fun builder(channel: String) =
        NotificationCompat
            .Builder(context, channel)
            .setSmallIcon(R.drawable.ic_transfer_notification)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)

    private fun openSendrift(): PendingIntent =
        PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )

    private fun offerAction(
        title: String,
        action: String,
        sessionId: String,
    ): NotificationCompat.Action {
        val intent =
            Intent(context, TransferOfferActivity::class.java).apply {
                this.action = action
                data = actionUri(action, sessionId)
                putExtra(SESSION_ID, sessionId)
            }
        val pending =
            PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT)
        return NotificationCompat.Action
            .Builder(0, title, pending)
            .setAuthenticationRequired(true)
            .build()
    }

    companion object {
        const val SESSION_ID = "sessionId"
        const val ACCEPT = "id.sendrift.com.ACCEPT_OFFER"
        const val DECLINE = "id.sendrift.com.DECLINE_OFFER"
        const val CANCEL = "id.sendrift.com.CANCEL_TRANSFER"
        const val PROGRESS_NOTIFICATION_ID = 101
        private const val OFFER_NOTIFICATION_ID = 100
        private const val OFFER_CHANNEL = "transfer_offers"
        private const val PROGRESS_CHANNEL = "transfers"

        private fun actionUri(
            action: String,
            sessionId: String,
        ): Uri =
            Uri
                .Builder()
                .scheme("sendrift")
                .authority("transfer")
                .appendPath(action)
                .appendPath(sessionId)
                .build()
    }
}

internal data class TransferProgress(
    val sessionId: String,
    val peerName: String,
    val title: String,
    val percent: Int? = null,
)

internal fun TransferState.toTransferProgress(): TransferProgress? =
    when (this) {
        is TransferState.WaitingForPeerApproval -> session.notificationProgress("Waiting for approval")
        is TransferState.Paused -> session.notificationProgress("Sendrift transfer paused")
        is TransferState.Transferring -> {
            val total = session.items.sumOf { it.sizeBytes }
            val transferred = session.items.sumOf { it.bytesTransferred }
            val percent = if (total > 0L) (100.0 * transferred / total).toInt().coerceIn(0, 100) else null
            session.notificationProgress(if (session.isIncoming) "Receiving with Sendrift" else "Sending with Sendrift", percent)
        }
        else -> null
    }

private fun TransferSession.notificationProgress(
    title: String,
    percent: Int? = null,
): TransferProgress = TransferProgress(sessionId, peer.name, title, percent)

internal fun SendriftTransferStore.matches(action: SendriftAction): Boolean =
    when (action) {
        is SendriftAction.ConfirmSend ->
            (transferState.value as? TransferState.ConfirmingSend)?.session?.sessionId == action.sessionId
        is SendriftAction.AcceptTransfer -> hasOffer(action.sessionId)
        is SendriftAction.DeclineTransfer -> hasOffer(action.sessionId)
        else -> true
    }

private fun SendriftTransferStore.hasOffer(sessionId: String): Boolean {
    val offer = transferState.value as? TransferState.AwaitingApproval ?: return false
    return offer.session.sessionId == sessionId && (offer.expiresAtMs <= 0L || offer.expiresAtMs > System.currentTimeMillis())
}
