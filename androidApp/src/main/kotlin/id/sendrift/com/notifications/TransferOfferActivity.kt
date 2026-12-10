package id.sendrift.com.notifications

import android.app.Activity
import android.content.Intent
import id.sendrift.com.MainActivity
import id.sendrift.com.SendriftApplication
import id.sendrift.com.features.transfer.presentation.SendriftAction

internal class TransferOfferActivity : Activity() {
    override fun onPostResume() {
        super.onPostResume()
        val sessionId = intent.getStringExtra(TransferNotifications.SESSION_ID)
        if (sessionId != null) {
            val sendrift = application as SendriftApplication
            when (intent.action) {
                TransferNotifications.ACCEPT -> {
                    sendrift.dispatch(SendriftAction.AcceptTransfer(sessionId))
                    startActivity(
                        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    )
                }
                TransferNotifications.DECLINE -> sendrift.dispatch(SendriftAction.DeclineTransfer(sessionId))
            }
        }
        finish()
    }
}
