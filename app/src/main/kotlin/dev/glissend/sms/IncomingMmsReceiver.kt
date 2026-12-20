package dev.glissend.sms

import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.BaseColumns
import android.provider.Telephony.Mms
import android.provider.Telephony.Sms
import android.provider.Telephony.Threads
import android.telephony.SubscriptionManager
import dev.glissend.mms.codec.pdu.NotificationInd
import dev.glissend.mms.codec.pdu.PduHeaders
import dev.glissend.mms.codec.pdu.PduParser
import java.util.concurrent.Executors

private const val MMS_TYPE = "application/vnd.wap.mms-message"
private val mmsIncomingQueue = Executors.newSingleThreadExecutor()

class IncomingMmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Sms.Intents.WAP_PUSH_DELIVER_ACTION || intent.type != MMS_TYPE) return
        val event = goAsync()
        mmsIncomingQueue.execute {
            try {
                val accepted = runCatching {
                    synchronized(messageWriteLock) { saveNotification(context, intent) }
                }.getOrDefault(false)
                if (!accepted) event.resultCode = Sms.Intents.RESULT_SMS_GENERIC_ERROR
            } finally {
                event.finish()
            }
        }
    }
}

private fun saveNotification(context: Context, intent: Intent): Boolean {
    if (!context.isDefaultSms()) return false
    val data = intent.getByteArrayExtra("data") ?: return false
    if (data.size !in 2..4096) return false
    if (data[0].toInt() and 255 == PduHeaders.MESSAGE_TYPE &&
        data[1].toInt() and 255 != PduHeaders.MESSAGE_TYPE_NOTIFICATION_IND
    ) return true

    val pdu = PduParser(data, false).parse() as? NotificationInd ?: return false
    val address = pdu.from?.string?.trim()?.takeIf { it.length in 1..254 && it != "insert-address-token" }
        ?: return false
    val location = pdu.contentLocation?.toString(Charsets.ISO_8859_1) ?: return false
    if (location.length !in 1..2048) return false
    val uri = Uri.parse(location)
    if (uri.scheme !in listOf("http", "https") || uri.host.isNullOrBlank() || uri.userInfo != null) return false
    val transaction = pdu.transactionId?.toString(Charsets.ISO_8859_1)?.takeIf { it.length in 1..128 }
        ?: return false
    val subscription = intent.getIntExtra(
        SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX,
        intent.getIntExtra("subscription", SubscriptionManager.INVALID_SUBSCRIPTION_ID),
    )
    if (!SubscriptionManager.isValidSubscriptionId(subscription)) return false

    val provider = context.contentResolver
    provider.query(
        Mms.Inbox.CONTENT_URI,
        arrayOf(BaseColumns._ID),
        "${Mms.CONTENT_LOCATION} = ? AND ${Mms.TRANSACTION_ID} = ? AND ${Mms.SUBSCRIPTION_ID} = ?",
        arrayOf(location, transaction, subscription.toString()),
        null,
    )?.use { if (it.moveToFirst()) return true }

    val thread = Threads.getOrCreateThreadId(context, address)
    val time = System.currentTimeMillis() / 1000L
    val row = provider.insert(
        Mms.Inbox.CONTENT_URI,
        ContentValues().apply {
            put(Mms.THREAD_ID, thread)
            put(Mms.MESSAGE_TYPE, PduHeaders.MESSAGE_TYPE_NOTIFICATION_IND)
            put(Mms.DATE, time)
            put(Mms.CONTENT_LOCATION, location)
            put(Mms.TRANSACTION_ID, transaction)
            put(Mms.SUBSCRIPTION_ID, subscription)
            put(Mms.EXPIRY, pdu.expiry)
            put(Mms.MESSAGE_SIZE, pdu.messageSize)
            put(Mms.READ, 0)
            put(Mms.SEEN, 0)
            pdu.subject?.let { put(Mms.SUBJECT, it.string) }
        },
    ) ?: return false
    try {
        val sender = Uri.withAppendedPath(row, "addr")
        checkNotNull(provider.insert(sender, ContentValues().apply {
            put(Mms.Addr.ADDRESS, address)
            put(Mms.Addr.CHARSET, 106)
            put(Mms.Addr.TYPE, PduHeaders.FROM)
        }))
    } catch (failure: RuntimeException) {
        provider.delete(row, null, null)
        throw failure
    }
    val id = ContentUris.parseId(row)
    val preview = pdu.subject?.string?.takeIf(String::isNotBlank) ?: "Multimedia message"
    runCatching { notifyIncoming(context, NotificationTarget(id, time, multimedia = true), sender = address, body = preview) }
    return true
}
