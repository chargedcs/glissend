package dev.glissend.sms

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.IBinder
import android.provider.ContactsContract.PhoneLookup
import android.provider.Telephony.Sms
import dev.glissend.R
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableSharedFlow

private val incomingQueue = Executors.newSingleThreadExecutor()
private val outgoingQueue = Executors.newSingleThreadExecutor()
internal val smsRoleChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
private const val LEGACY_CHANNEL = "incoming_sms"
private const val MESSAGE_CHANNEL = "incoming_messages"
internal const val NOTIFICATION_ACTIVITY = ".OpenNotification"
private const val NOTIFICATION_SCHEME = "glissend-incoming"

internal data class NotificationTarget(val row: Long, val time: Long, val multimedia: Boolean) {
    fun uri(): Uri = Uri.Builder().scheme(NOTIFICATION_SCHEME)
        .authority(if (multimedia) "mms" else "sms")
        .appendPath(row.toString()).appendPath(time.toString()).build()

    companion object {
        fun from(uri: Uri?): NotificationTarget? {
            if (uri?.scheme != NOTIFICATION_SCHEME || uri.pathSegments.size != 2) return null
            val multimedia = when (uri.host) {
                "sms" -> false
                "mms" -> true
                else -> return null
            }
            val row = uri.pathSegments[0].toLongOrNull()?.takeIf { it > 0 } ?: return null
            val time = uri.pathSegments[1].toLongOrNull()?.takeIf { it > 0 } ?: return null
            return NotificationTarget(row, time, multimedia)
        }
    }
}

class IncomingSmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Sms.Intents.SMS_DELIVER_ACTION) return
        val event = goAsync()
        incomingQueue.execute {
            try {
                synchronized(messageWriteLock) {
                    val accepted = try {
                        SmsStore(context).accept(intent)
                    } catch (_: RuntimeException) {
                        null
                    }
                    if (accepted == null) event.resultCode = Sms.Intents.RESULT_SMS_GENERIC_ERROR
                    else runCatching { notifyIncoming(context, accepted.target, accepted.sender, accepted.body) }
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

internal fun notifyIncoming(
    context: Context,
    target: NotificationTarget,
    sender: String? = null,
    body: String? = null,
) {
    if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
    val manager = context.getSystemService(NotificationManager::class.java)
    runCatching { manager.deleteNotificationChannel(LEGACY_CHANNEL) }
    val channel = NotificationChannel(MESSAGE_CHANNEL, "Incoming messages", NotificationManager.IMPORTANCE_HIGH).apply {
        lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        enableVibration(true)
        setShowBadge(true)
    }
    manager.createNotificationChannel(channel)
    val launch = Intent().setClassName(context, context.packageName + NOTIFICATION_ACTIVITY)
        .setData(target.uri())
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    val open = PendingIntent.getActivity(context, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT)
    val genericTitle = if (target.multimedia) "New multimedia message" else "New text message"

    val prefs = context.getSharedPreferences("contact_names", Context.MODE_PRIVATE)
    val showNames = !prefs.getBoolean("hide_names", false)
    val showPhotos = !prefs.getBoolean("hide_photos", false)
    val canContacts = context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
    val contactInfo = if (sender != null && (showNames || showPhotos) && canContacts) {
        resolveNotificationSender(context, sender, showNames, showPhotos)
    } else null

    val displaySender = contactInfo?.first?.takeIf(String::isNotBlank) ?: sender ?: genericTitle
    val previewText = body?.takeIf(String::isNotBlank) ?: if (target.multimedia) "Multimedia message" else genericTitle
    val senderIcon = contactInfo?.second
    val senderPerson = Person.Builder()
        .setName(displaySender)
        .apply { senderIcon?.let(::setIcon) }
        .build()
    val mePerson = Person.Builder().setName("You").build()
    val style = Notification.MessagingStyle(mePerson)
        .addMessage(Notification.MessagingStyle.Message(previewText, target.time, senderPerson))

    val publicVersion = Notification.Builder(context, MESSAGE_CHANNEL)
        .setSmallIcon(R.drawable.ic_incoming_sms)
        .setCategory(Notification.CATEGORY_MESSAGE)
        .setContentTitle(genericTitle)
        .build()

    manager.notify(
        target.row.toString(),
        if (target.multimedia) 2 else 1,
        Notification.Builder(context, MESSAGE_CHANNEL)
            .setContentTitle(displaySender)
            .setContentText(previewText)
            .setStyle(style)
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setSmallIcon(R.drawable.ic_incoming_sms)
            .setWhen(target.time)
            .setShowWhen(true)
            .setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
            .setContentIntent(open)
            .build(),
    )
}

private fun resolveNotificationSender(
    context: Context,
    rawSender: String,
    includeName: Boolean,
    includePhoto: Boolean,
): Pair<String, Icon?>? {
    val number = dialablePhoneNumber(rawSender) ?: return null
    return runCatching {
        val uri = PhoneLookup.CONTENT_FILTER_URI.buildUpon().appendPath(number).build()
        val cols = arrayOf(PhoneLookup.DISPLAY_NAME, PhoneLookup.PHOTO_URI, PhoneLookup.PHOTO_THUMBNAIL_URI)
        context.contentResolver.query(uri, cols, null, null, null)?.use { rows ->
            if (!rows.moveToFirst()) return@use null
            val name = if (includeName) rows.getString(0)?.trim().orEmpty() else ""
            val photoUri = if (includePhoto) {
                (rows.getString(1)?.takeIf(String::isNotBlank)
                    ?: rows.getString(2)?.takeIf(String::isNotBlank))?.let(Uri::parse)
            } else null
            val icon = photoUri?.let {
                runCatching {
                    val bitmap = dev.gliss.ui.readAvatar(android.graphics.ImageDecoder.createSource(context.contentResolver, it))
                    bitmap?.let(Icon::createWithBitmap)
                }.getOrNull()
            }
            name to icon
        }
    }.getOrNull()
}
