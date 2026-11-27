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
import kotlinx.coroutines.flow.MutableSharedFlow

private val incomingQueue = Executors.newSingleThreadExecutor()
private val outgoingQueue = Executors.newSingleThreadExecutor()
internal val smsRoleChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
private const val CONTACT_CHANNEL = "incoming_sms"

class IncomingSmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Sms.Intents.SMS_DELIVER_ACTION) return
        val event = goAsync()
        incomingQueue.execute {
            try {
                synchronized(messageWriteLock) {
                    val row = try {
                        SmsStore(context).accept(intent)
                    } catch (_: RuntimeException) {
                        null
                    }
                    if (row == null) event.resultCode = Sms.Intents.RESULT_SMS_GENERIC_ERROR
                    else runCatching { notifyIncoming(context, row) }
                }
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
        outgoingQueue.execute {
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
        outgoingQueue.execute {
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

class SmsRoleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Sms.Intents.ACTION_DEFAULT_SMS_PACKAGE_CHANGED) return
        if (!context.isDefaultSms()) context.getSystemService(NotificationManager::class.java).cancelAll()
        smsRoleChanges.tryEmit(Unit)
    }
}

internal fun cancelIncomingNotification(context: Context, row: Long, multimedia: Boolean = false) {
    context.getSystemService(NotificationManager::class.java).cancel(row.toString(), if (multimedia) 2 else 1)
}

internal fun notifyIncoming(context: Context, row: Long, multimedia: Boolean = false) {
    if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
    val manager = context.getSystemService(NotificationManager::class.java)
    manager.createNotificationChannel(NotificationChannel(CONTACT_CHANNEL, "Incoming texts", NotificationManager.IMPORTANCE_DEFAULT))
    val launch = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
    val open = PendingIntent.getActivity(context, 0, launch, PendingIntent.FLAG_IMMUTABLE)
    manager.notify(
        row.toString(),
        if (multimedia) 2 else 1,
        Notification.Builder(context, CONTACT_CHANNEL)
            .setContentTitle(if (multimedia) "New multimedia message" else "New text message")
            .setSmallIcon(R.drawable.ic_incoming_sms)
            .setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_SECRET)
            .setContentIntent(open)
            .build(),
    )
}
