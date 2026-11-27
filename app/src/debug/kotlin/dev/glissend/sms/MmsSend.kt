package dev.glissend.sms

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.BaseColumns._ID
import android.provider.Telephony.Mms
import android.provider.Telephony.Threads
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import dev.glissend.mms.codec.pdu.EncodedStringValue
import dev.glissend.mms.codec.pdu.PduBody
import dev.glissend.mms.codec.pdu.PduComposer
import dev.glissend.mms.codec.pdu.PduHeaders
import dev.glissend.mms.codec.pdu.PduParser
import dev.glissend.mms.codec.pdu.PduPart
import dev.glissend.mms.codec.pdu.SendConf
import dev.glissend.mms.codec.pdu.SendReq
import dev.glissend.ui.Conversation
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.Executors

private val mmsSendCallbacks = Executors.newSingleThreadExecutor()
private const val RESPONSE_FAILED = PduHeaders.RESPONSE_STATUS_ERROR_UNSPECIFIED

class MmsSentReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = resultCode
        val event = goAsync()
        mmsSendCallbacks.execute {
            try {
                MmsSend.receive(context, intent, result)
            } catch (_: Exception) {
                // Durable outcomes are reconciled when the inbox resumes.
            } finally {
                event.finish()
            }
        }
    }
}

internal object MmsSend {
    fun send(context: Context, address: String, text: String, photo: Uri?, replyThread: Long?, replySubscription: Int?): Conversation {
        check(context.isDefaultSms())
        require(text.length <= 6000 && (text.isNotBlank() || photo != null)) {
            "Add a photo or enter a message of up to 6000 characters."
        }
        val recipients = address.split(',')
        require(recipients.size in 1..10) { "Enter up to 10 recipients." }
        val numbers = recipients.map { raw ->
            require(raw.matches(Regex("[+0-9(). -]{2,40}"))) { "Check the recipient numbers." }
            raw.filter { it == '+' || it in '0'..'9' }.also {
                require(it.matches(Regex("\\+?[0-9]{2,20}"))) { "Check the recipient numbers." }
            }
        }.distinct()
        require(numbers.size == recipients.size) { "Remove the duplicate recipient." }

        val receivedOn = if (replyThread != null && numbers.size > 1) {
            context.contentResolver.query(
                Mms.Inbox.CONTENT_URI,
                arrayOf(Mms.SUBSCRIPTION_ID),
                "${Mms.THREAD_ID} = ? AND ${Mms.MESSAGE_TYPE} = ? AND ${Mms.SUBSCRIPTION_ID} >= 0",
                arrayOf(replyThread.toString(), PduHeaders.MESSAGE_TYPE_RETRIEVE_CONF.toString()),
                "${Mms.DATE} DESC, ${Mms._ID} DESC",
            )?.use { if (it.moveToFirst()) it.getInt(0) else null }
        } else null
        val subscription = replySubscription?.takeIf(SubscriptionManager::isValidSubscriptionId)
            ?: receivedOn ?: SubscriptionManager.getDefaultSmsSubscriptionId()
        check(SubscriptionManager.isValidSubscriptionId(subscription)) { "Choose a default SMS SIM in Android Settings." }
        val manager = context.getSystemService(SmsManager::class.java).createForSubscriptionId(subscription)
        val carrierLimit = runCatching {
            manager.carrierConfigValues.getInt(SmsManager.MMS_CONFIG_MAX_MESSAGE_SIZE)
        }.getOrDefault(0).takeIf { it > 0 } ?: 300_000
        val caption = text.toByteArray()
        val image = photo?.let { encodeMmsPhoto(context, it, minOf(carrierLimit, 1_048_576) - caption.size - 2048) }
        val transaction = UUID.randomUUID().toString()
        val time = System.currentTimeMillis()
        val pdu = SendReq().apply {
            transactionId = transaction.toByteArray()
            contentType = "application/vnd.wap.multipart.mixed".toByteArray()
            date = time / 1000L
            setTo(numbers.map { EncodedStringValue(it) }.toTypedArray())
            deliveryReport = PduHeaders.VALUE_NO
            readReport = PduHeaders.VALUE_NO
            body = PduBody().apply {
                if (text.isNotBlank()) addPart(PduPart().apply {
                    contentType = "text/plain".toByteArray()
                    contentLocation = "text.txt".toByteArray()
                    charset = 106
                    data = caption
                })
                if (image != null) addPart(PduPart().apply {
                    contentType = "image/jpeg".toByteArray()
                    contentLocation = "photo.jpg".toByteArray()
                    data = image
                })
            }
        }
        val bytes = PduComposer(context, pdu).make() ?: error("Could not encode the MMS.")
        require(bytes.size <= carrierLimit) { "The message exceeds your carrier's MMS limit." }
        val file = outgoingFile(context, transaction)
        val provider = context.contentResolver
        val thread = Threads.getOrCreateThreadId(context, numbers.toSet())
        require(replyThread == null || replyThread == thread) {
            "The saved recipients no longer match this conversation."
        }
        var row: Uri? = null
        val id: Long
        try {
            file.parentFile?.mkdirs()
            file.writeBytes(bytes)
            val draft = provider.insert(Mms.Draft.CONTENT_URI, ContentValues().apply {
                put(Mms.THREAD_ID, thread)
                put(Mms.TRANSACTION_ID, transaction)
                put(Mms.SUBSCRIPTION_ID, subscription)
                put(Mms.MESSAGE_TYPE, PduHeaders.MESSAGE_TYPE_SEND_REQ)
                put(Mms.CONTENT_TYPE, "application/vnd.wap.multipart.mixed")
                put(Mms.DATE, time / 1000L)
                put(Mms.READ, 1)
                put(Mms.SEEN, 1)
            }) ?: error("Could not save the outgoing MMS.")
            id = ContentUris.parseId(draft)
            row = ContentUris.withAppendedId(Mms.CONTENT_URI, id)
            val addresses = Uri.withAppendedPath(row, "addr")
            for (number in numbers) {
                checkNotNull(provider.insert(addresses, ContentValues().apply {
                    put(Mms.Addr.ADDRESS, number)
                    put(Mms.Addr.CHARSET, 106)
                    put(Mms.Addr.TYPE, PduHeaders.TO)
                }))
            }
            val parts = Uri.withAppendedPath(row, "part")
            if (text.isNotBlank()) checkNotNull(provider.insert(parts, ContentValues().apply {
                put(Mms.Part.CONTENT_TYPE, "text/plain")
                put(Mms.Part.CHARSET, 106)
                put(Mms.Part.SEQ, 0)
                put(Mms.Part.TEXT, text)
            }))
            if (image != null) {
                val savedPhoto = checkNotNull(provider.insert(parts, ContentValues().apply {
                    put(Mms.Part.CONTENT_TYPE, "image/jpeg")
                    put(Mms.Part.CONTENT_LOCATION, "photo.jpg")
                    put(Mms.Part.SEQ, 1)
                }))
                checkNotNull(provider.openOutputStream(savedPhoto)).use { it.write(image) }
            }
            check(provider.update(row, ContentValues().apply {
                put(Mms.MESSAGE_BOX, Mms.MESSAGE_BOX_OUTBOX)
            }, null, null) == 1)
        } catch (failure: Exception) {
            file.delete()
            row?.let { runCatching { provider.delete(it, null, null) } }
            if (failure is IOException) throw IllegalStateException("Could not prepare the MMS.", failure)
            throw failure
        }

        val callback = Intent(context, MmsSentReceiver::class.java)
            .setData(Uri.parse("glissend-mms://sent/$id/$transaction"))
        try {
            val completion = PendingIntent.getBroadcast(
                context, 0, callback, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_ONE_SHOT,
            )
            manager.sendMultimediaMessage(context, mmsPayloadUri(context, file), null, null, completion)
        } catch (_: RuntimeException) {
            // Submission can cross the binder boundary before an error reaches this process.
        }
        val replyAddress = numbers.sorted().joinToString(", ")
        return Conversation(thread, replyAddress, numbers.joinToString(", "), text, time)
    }

    fun receive(context: Context, intent: Intent, result: Int) {
        val uri = intent.data ?: return
        if (uri.scheme != "glissend-mms" || uri.host != "sent" || uri.pathSegments.size != 2) return
        val id = uri.pathSegments[0].toLongOrNull()?.takeIf { it > 0L } ?: return
        val transaction = uri.pathSegments[1]
        if (runCatching { UUID.fromString(transaction).toString() }.getOrNull() != transaction) return
        try {
            val bytes = intent.getByteArrayExtra(SmsManager.EXTRA_MMS_DATA)
            val response = bytes?.takeIf { it.size in 1..8192 }?.let {
                runCatching { PduParser(it, false).parse() as? SendConf }.getOrNull()
            }
            val status = when {
                result != Activity.RESULT_OK -> RESPONSE_FAILED
                response?.transactionId?.toString(Charsets.US_ASCII) != transaction -> return
                else -> response.responseStatus
            }
            val messageId = response?.messageId?.toString(Charsets.ISO_8859_1).orEmpty().take(255)
            if (!outcomes(context).edit().putString(transaction, "$id|$status|$messageId").commit()) return
            reconcile(context)
        } finally {
            outgoingFile(context, transaction).delete()
        }
    }

    @Synchronized
    fun reconcile(context: Context) {
        if (!context.isDefaultSms()) return
        val outcomes = outcomes(context)
        val provider = context.contentResolver
        for ((transaction, value) in outcomes.all) {
            val data = (value as? String)?.split('|', limit = 3) ?: continue
            if (data.size != 3) continue
            val id = data[0].toLongOrNull() ?: continue
            val status = data[1].toIntOrNull() ?: continue
            val row = ContentUris.withAppendedId(Mms.CONTENT_URI, id)
            val guard = "${Mms.TRANSACTION_ID} = ? AND ${Mms.MESSAGE_BOX} = ?"
            val args = arrayOf(transaction, Mms.MESSAGE_BOX_OUTBOX.toString())
            val changed = provider.update(row, ContentValues().apply {
                put(Mms.RESPONSE_STATUS, status)
                if (status == PduHeaders.RESPONSE_STATUS_OK) {
                    put(Mms.MESSAGE_BOX, Mms.MESSAGE_BOX_SENT)
                    if (data[2].isNotEmpty()) put(Mms.MESSAGE_ID, data[2])
                }
            }, guard, args)
            val pending = changed == 0 && provider.query(row, arrayOf(_ID), guard, args, null)
                ?.use { it.moveToFirst() } != false
            if (!pending) outcomes.edit().remove(transaction).apply()
        }
    }

    private fun outcomes(context: Context) = context.getSharedPreferences("mms_send_results", Context.MODE_PRIVATE)
    private fun outgoingFile(context: Context, transaction: String) = File(context.cacheDir, "mms-payloads/send-$transaction.pdu")
}
