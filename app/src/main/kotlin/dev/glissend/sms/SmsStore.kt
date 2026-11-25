package dev.glissend.sms

import android.app.Activity
import android.app.PendingIntent
import android.app.role.RoleManager
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.provider.BaseColumns._ID as ID
import android.provider.Telephony.Sms
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import dev.glissend.ui.Conversation
import dev.glissend.ui.TextMessage
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate

internal fun Context.isDefaultSms(): Boolean = getSystemService(RoleManager::class.java)?.let {
    it.isRoleAvailable(RoleManager.ROLE_SMS) && it.isRoleHeld(RoleManager.ROLE_SMS)
} == true

internal class SmsStore(private val context: Context) {
    private val provider = context.contentResolver
    private val prefs = context.getSharedPreferences("sms_parts", Context.MODE_PRIVATE)

    fun changes() = callbackFlow {
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) { trySend(Unit) }
        }
        provider.registerContentObserver(Sms.CONTENT_URI, true, observer)
        trySend(Unit)
        awaitClose { provider.unregisterContentObserver(observer) }
    }.conflate()

    fun conversations(): List<Conversation> {
        if (!context.isDefaultSms()) return emptyList()
        val threads = linkedMapOf<Long, Conversation>()
        provider.query(
            Sms.CONTENT_URI,
            arrayOf(Sms.THREAD_ID, Sms.ADDRESS, Sms.BODY, Sms.DATE, Sms.READ),
            "${Sms.TYPE} != ?",
            arrayOf(Sms.MESSAGE_TYPE_DRAFT.toString()),
            "${Sms.DATE} DESC, $ID DESC",
        )?.use { rows ->
            while (rows.moveToNext()) {
                val id = rows.getLong(0)
                val unread = rows.getInt(4) == 0
                val current = threads[id]
                if (current != null) {
                    if (unread && !current.unread) threads[id] = current.copy(unread = true)
                    continue
                }
                val address = rows.getString(1)?.takeIf(String::isNotBlank) ?: continue
                threads[id] = Conversation(id, address, address, rows.getString(2).orEmpty(), rows.getLong(3), unread)
            }
        }
        return threads.values.toList()
    }

    fun messages(threadId: Long): List<TextMessage> {
        if (!context.isDefaultSms()) return emptyList()
        return provider.query(
            Sms.CONTENT_URI,
            arrayOf(ID, Sms.BODY, Sms.DATE, Sms.TYPE),
            "${Sms.THREAD_ID} = ? AND ${Sms.TYPE} != ?",
            arrayOf(threadId.toString(), Sms.MESSAGE_TYPE_DRAFT.toString()),
            "${Sms.DATE} DESC, $ID DESC",
        )?.use { rows ->
            buildList {
                while (rows.moveToNext()) {
                    val type = rows.getInt(3)
                    val status = when (type) {
                        Sms.MESSAGE_TYPE_FAILED -> "Send failed"
                        Sms.MESSAGE_TYPE_OUTBOX, Sms.MESSAGE_TYPE_QUEUED -> "Send unconfirmed"
                        Sms.MESSAGE_TYPE_SENT -> "Sent"
                        else -> null
                    }
                    add(TextMessage(rows.getLong(0), rows.getString(1).orEmpty(), rows.getLong(2), type != Sms.MESSAGE_TYPE_INBOX, status))
                }
            }
        }.orEmpty()
    }

    fun markRead(threadId: Long) {
        if (!context.isDefaultSms()) return
        val values = ContentValues().apply {
            put(Sms.READ, 1)
            put(Sms.SEEN, 1)
        }
        provider.update(
            Sms.CONTENT_URI,
            values,
            "${Sms.THREAD_ID} = ? AND (${Sms.READ} = 0 OR ${Sms.SEEN} = 0)",
            arrayOf(threadId.toString()),
        )
    }

    fun accept(intent: Intent): Long? {
        if (!context.isDefaultSms()) return null
        val parts = Sms.Intents.getMessagesFromIntent(intent).filterNotNull()
        val first = parts.firstOrNull() ?: return null
        val address = first.originatingAddress?.takeIf(String::isNotBlank) ?: return null
        val body = parts.joinToString("") { it.messageBody.orEmpty() }
        if (body.isEmpty()) return null
        @Suppress("DEPRECATION")
        val subId = (intent.extras?.get("subscription") as? Number)?.toInt()
        val uri = provider.insert(Sms.Inbox.CONTENT_URI, ContentValues().apply {
            put(Sms.ADDRESS, address)
            put(Sms.BODY, body)
            put(Sms.DATE, System.currentTimeMillis())
            put(Sms.DATE_SENT, first.timestampMillis)
            put(Sms.READ, 0)
            put(Sms.SEEN, 0)
            subId?.let { put(Sms.SUBSCRIPTION_ID, it) }
        }) ?: return null
        return provider.query(uri, arrayOf(Sms.THREAD_ID), null, null, null)
            ?.use { if (it.moveToFirst()) it.getLong(0) else null }
    }

    fun send(rawAddress: String, body: String): Conversation {
        check(context.isDefaultSms()) { "Set Glissend as the default SMS app to send." }
        require(rawAddress.matches(Regex("[+0-9(). -]{2,40}"))) { "Enter a valid phone number." }
        val address = rawAddress.filter { it == '+' || it in '0'..'9' }
        require(address.matches(Regex("\\+?[0-9]{2,20}"))) { "Enter a valid phone number." }
        require(body.isNotBlank()) { "Enter a message." }
        require(body.length <= 6000) { "The message is too long." }

        val subId = SubscriptionManager.getDefaultSmsSubscriptionId()
        check(SubscriptionManager.isValidSubscriptionId(subId)) { "Choose a default SMS SIM in Android Settings." }
        val manager = context.getSystemService(SmsManager::class.java).createForSubscriptionId(subId)
        val parts = manager.divideMessage(body)
        require(parts.size in 1..50) { "The message is too long." }
        val thread = android.provider.Telephony.Threads.getOrCreateThreadId(context, address)
        val time = System.currentTimeMillis()
        val row = provider.insert(Sms.CONTENT_URI, ContentValues().apply {
            put(Sms.ADDRESS, address)
            put(Sms.BODY, body)
            put(Sms.THREAD_ID, thread)
            put(Sms.DATE, time)
            put(Sms.TYPE, Sms.MESSAGE_TYPE_OUTBOX)
            put(Sms.SUBSCRIPTION_ID, subId)
            put(Sms.READ, 1)
            put(Sms.SEEN, 1)
        }) ?: error("Could not save the outgoing message.")
        val id = ContentUris.parseId(row)
        val key = id.toString()
        try {
            check(prefs.edit().putString(key, "?".repeat(parts.size)).commit()) { "Could not save send status." }
            val sent = ArrayList(parts.indices.map { part ->
                val callback = Intent(context, SentReceiver::class.java)
                    .setData(Uri.parse("glissend-sms://sent/$id/$part"))
                PendingIntent.getBroadcast(context, 0, callback, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT)
            })
            if (parts.size == 1) manager.sendTextMessage(address, null, parts[0], sent[0], null)
            else manager.sendMultipartTextMessage(address, null, parts, sent, null)
        } catch (_: RuntimeException) {
            setStatus(row, false)
            prefs.edit().remove(key).apply()
        }
        return Conversation(thread, address, address, body, time)
    }

    fun recordSendResult(intent: Intent, resultCode: Int) {
        val path = intent.data?.takeIf { it.scheme == "glissend-sms" && it.host == "sent" }?.pathSegments ?: return
        if (path.size != 2) return
        val id = path[0].toLongOrNull() ?: return
        val part = path[1].toIntOrNull() ?: return
        val key = id.toString()
        val current = prefs.getString(key, null) ?: return
        if (part !in current.indices || current[part] != '?') return
        val updated = current.replaceRange(part, part + 1, if (resultCode == Activity.RESULT_OK) "Y" else "N")
        if ('?' in updated || !context.isDefaultSms()) {
            prefs.edit().putString(key, updated).commit()
            return
        }
        setStatus(ContentUris.withAppendedId(Sms.CONTENT_URI, id), 'N' !in updated)
        prefs.edit().remove(key).commit()
    }

    private fun setStatus(row: Uri, success: Boolean) {
        provider.update(
            row,
            ContentValues().apply {
                put(Sms.TYPE, if (success) Sms.MESSAGE_TYPE_SENT else Sms.MESSAGE_TYPE_FAILED)
            },
            "${Sms.TYPE} = ?",
            arrayOf(Sms.MESSAGE_TYPE_OUTBOX.toString()),
        )
    }
}
