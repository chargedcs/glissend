package dev.glissend.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony.Sms

class IncomingMmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Sms.Intents.WAP_PUSH_DELIVER_ACTION) {
            // shortcut: this role filter is present only in debug, enable release after MMS is implemented.
            resultCode = Sms.Intents.RESULT_SMS_UNSUPPORTED
        }
    }
}
