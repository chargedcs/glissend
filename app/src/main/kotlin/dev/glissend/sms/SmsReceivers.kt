package dev.glissend.sms

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.IBinder
import android.provider.Telephony.Sms
import dev.glissend.MainActivity
import dev.glissend.R
import java.util.concurrent.Executors

private val queue = Executors.newSingleThreadExecutor()
private const val CONTACT_CHANNEL = "incoming_sms"

class IncomingSmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Sms.Intents.SMS_DELIVER_ACTION) return
        val event = goAsync()
        queue.execute {
            try {
                val thread = SmsStore(context).accept(intent)
                if (thread != null) notifyIncoming(context, thread)
                else event.resultCode = Sms.Intents.RESULT_SMS_GENERIC_ERROR
            } catch (_: RuntimeException) {
                event.resultCode = Sms.Intents.RESULT_SMS_GENERIC_ERROR
            } finally {
                event.finish()
            }
        }
    }
}

class SentReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = resultCode
        val event = goAsync()
        queue.execute {
            try {
                SmsStore(context).recordSendResult(intent, status)
            } catch (_: RuntimeException) {
                // An unsettled provider row remains visible as unconfirmed.
            } finally {
                event.finish()
            }
        }
    }
}

class RespondViaMessageService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != "android.intent.action.RESPOND_VIA_MESSAGE") {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        val address = intent.data?.schemeSpecificPart?.substringBefore('?').orEmpty()
        val body = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        queue.execute {
            try {
                SmsStore(this).send(address, body)
            } catch (_: RuntimeException) {
                // Platform quick-reply has no app UI to report validation errors through.
            } finally {
                stopSelf(startId)
            }
        }
        return START_NOT_STICKY
    }
}

internal fun cancelIncomingNotification(context: Context, thread: Long) {
    context.getSystemService(NotificationManager::class.java).cancel(thread.toString(), 1)
}

private fun notifyIncoming(context: Context, thread: Long) {
    if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
    val manager = context.getSystemService(NotificationManager::class.java)
    manager.createNotificationChannel(NotificationChannel(CONTACT_CHANNEL, "Incoming texts", NotificationManager.IMPORTANCE_DEFAULT))
    val launch = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
    val open = PendingIntent.getActivity(context, 0, launch, PendingIntent.FLAG_IMMUTABLE)
    manager.notify(
        thread.toString(),
        1,
        Notification.Builder(context, CONTACT_CHANNEL)
            .setContentTitle("New text message")
            .setSmallIcon(R.drawable.ic_incoming_sms)
            .setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_SECRET)
            .setContentIntent(open)
            .build(),
    )
}
