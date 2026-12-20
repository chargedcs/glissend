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
import android.provider.Telephony.Mms
import android.provider.Telephony.MmsSms
import android.provider.Telephony.Sms
import android.telephony.SmsManager
import android.telephony.PhoneNumberUtils
import android.telephony.SubscriptionManager
import java.util.UUID
import java.io.File
import dev.glissend.ui.Conversation
import dev.glissend.ui.TextMessage
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate

internal fun Context.isDefaultSms(): Boolean = getSystemService(RoleManager::class.java)?.let {
    it.isRoleAvailable(RoleManager.ROLE_SMS) && it.isRoleHeld(RoleManager.ROLE_SMS)
} == true

private val formattedPhone = Regex("[+0-9(). -]{2,40}")
private val strippedPhone = Regex("\\+?[0-9]{2,20}")

internal fun dialablePhoneNumber(address: String): String? =
    address.takeIf(formattedPhone::matches)?.let(PhoneNumberUtils::stripSeparators)?.takeIf(strippedPhone::matches)

private val sendResultsLock = Any()
internal val messageWriteLock = Any()

private data class PendingSend(val timestamp: Long, val token: String, val parts: String) {
    fun encode() = "$timestamp|$token|$parts"

    companion object {
        fun decode(value: String?): PendingSend? {
            val fields = value?.split('|', limit = 3) ?: return null
            if (fields.size != 3) return null
            val time = fields[0].toLongOrNull() ?: return null
            return PendingSend(time, fields[1], fields[2])
        }
    }
}

internal data class SmsPage<T>(val items: List<T> = emptyList(), val hasOlder: Boolean = false)
internal data class ConversationDeletion(val thread: Long, val sms: Map<Long, Long>, val mms: Map<Long, Long>)
internal data class AcceptedSms(val target: NotificationTarget, val sender: String, val body: String)
internal data class SharedLink(
    val url: String,
    val normalizedUrl: String,
    val host: String,
    val snippet: String,
    val time: Long,
    val outgoing: Boolean,
)
internal data class SharedAttachment(
    val partId: Long,
    val messageId: Long,
    val time: Long,
    val caption: String? = null,
)

internal class SmsStore(private val context: Context) {
    private val provider = context.contentResolver
    private val prefs = context.getSharedPreferences("sms_parts", Context.MODE_PRIVATE)
    private val mms = MmsHistory(provider)

    fun changes() = callbackFlow {
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) { trySend(Unit) }
        }
        provider.registerContentObserver(Sms.CONTENT_URI, true, observer)
        provider.registerContentObserver(Mms.CONTENT_URI, true, observer)
        provider.registerContentObserver(MmsSms.CONTENT_URI, true, observer)
        trySend(Unit)
        awaitClose { provider.unregisterContentObserver(observer) }
    }.conflate()

    suspend fun conversations(limit: Int, query: String, contacts: ContactNumberMatches? = null): SmsPage<Conversation> {
        if (!context.isDefaultSms()) return SmsPage()
        val contactThreads = if (contacts != null && !contacts.isEmpty) mms.contactThreads(contacts) else emptySet()
        val threads = linkedMapOf<Long, Conversation>()
        val draft = Sms.MESSAGE_TYPE_DRAFT.toString()
        val active = coroutineContext
        fun collect(selection: String, args: Array<String>) {
            val found = mutableSetOf<Long>()
            provider.query(
                Sms.CONTENT_URI, arrayOf(Sms.THREAD_ID, Sms.ADDRESS, Sms.BODY, Sms.DATE),
                selection, args, "${Sms.DATE} DESC, $ID DESC",
            )?.use { rows ->
                while (found.size <= limit && rows.moveToNext()) {
                    active.ensureActive()
                    val id = rows.getLong(0)
                    val address = rows.getString(1)?.takeIf(String::isNotBlank) ?: continue
                    if (!found.add(id)) continue
                    val time = rows.getLong(3)
                    if (threads[id]?.time?.let { it > time } == true) continue
                    threads[id] = Conversation(id, address, address, rows.getString(2).orEmpty(), time)
                }
            }
        }
        if (query.isBlank()) collect("${Sms.TYPE} != ?", arrayOf(draft))
        else collect(
            "${Sms.TYPE} != ? AND (INSTR(LOWER(${Sms.BODY}), LOWER(?)) > 0 OR INSTR(${Sms.ADDRESS}, ?) > 0)",
            arrayOf(draft, query, query),
        )
        for (batch in contactThreads.chunked(200)) {
            val placeholders = batch.joinToString(",") { "?" }
            collect("${Sms.TYPE} != ? AND ${Sms.THREAD_ID} IN ($placeholders)", arrayOf(draft) + batch.map(Long::toString))
        }
        val visible = threads.values.sortedByDescending(Conversation::time).take(limit)
        val unread = buildSet {
            for (chunk in visible.chunked(200)) {
                val placeholders = chunk.joinToString(",") { "?" }
                provider.query(
                    Sms.Inbox.CONTENT_URI,
                    arrayOf(Sms.THREAD_ID),
                    "${Sms.READ} = 0 AND ${Sms.THREAD_ID} IN ($placeholders)",
                    chunk.map { it.id.toString() }.toTypedArray(),
                    null,
                )?.use { rows ->
                    while (rows.moveToNext()) add(rows.getLong(0))
                }
            }
        }
        val sms = visible.map { if (it.id in unread) it.copy(unread = true) else it }
        val multimedia = mms.conversations(limit, query, contactThreads)
        val combined = (sms + multimedia.items).groupBy(Conversation::id).values.map { entries ->
            val latest = entries.maxBy(Conversation::time)
            latest.copy(
                address = entries.firstOrNull { ',' in it.address }?.address
                    ?: entries.firstOrNull { it.address.isNotEmpty() }?.address.orEmpty(),
                unread = entries.any(Conversation::unread),
            )
        }.sortedByDescending(Conversation::time)
        return SmsPage(combined.take(limit), combined.size > limit || threads.size > limit || multimedia.hasOlder)
    }

    fun messages(threadId: Long, limit: Int): SmsPage<TextMessage> {
        if (!context.isDefaultSms()) return SmsPage()
        val items = provider.query(
            Sms.CONTENT_URI,
            arrayOf(ID, Sms.BODY, Sms.DATE, Sms.TYPE, Sms.READ, Sms.LOCKED),
            "${Sms.THREAD_ID} = ? AND ${Sms.TYPE} != ?",
            arrayOf(threadId.toString(), Sms.MESSAGE_TYPE_DRAFT.toString()),
            "${Sms.DATE} DESC, $ID DESC",
        )?.use { rows ->
            buildList {
                while (size <= limit && rows.moveToNext()) {
                    val type = rows.getInt(3)
                    val status = when (type) {
                        Sms.MESSAGE_TYPE_FAILED -> "Send failed"
                        Sms.MESSAGE_TYPE_OUTBOX, Sms.MESSAGE_TYPE_QUEUED -> "Send unconfirmed"
                        Sms.MESSAGE_TYPE_SENT -> "Sent"
                        else -> null
                    }
                    val outgoing = type != Sms.MESSAGE_TYPE_INBOX
                    add(TextMessage(
                        rows.getLong(0), rows.getString(1).orEmpty(), rows.getLong(2), outgoing, status,
                        !outgoing && rows.getInt(4) == 0, locked = rows.getInt(5) != 0,
                    ))
                }
            }
        }.orEmpty()
        val multimedia = mms.messages(threadId, limit)
        val combined = (items.take(limit) + multimedia.items).sortedByDescending(TextMessage::time)
        return SmsPage(combined.take(limit), combined.size > limit || items.size > limit || multimedia.hasOlder)
    }

    fun findConversationByNumber(rawNumber: String, country: String): Conversation? {
        if (!context.isDefaultSms()) return null
        val number = dialablePhoneNumber(rawNumber) ?: return null
        val addressUri = Uri.withAppendedPath(MmsSms.CONTENT_URI, "canonical-addresses")
        val addressIds = buildSet {
            provider.query(addressUri, arrayOf(ID, "address"), null, null, null)?.use { rows ->
                while (rows.moveToNext()) {
                    val candidate = rows.getString(1)?.let(::dialablePhoneNumber) ?: continue
                    if (sameMmsNumber(number, candidate, country)) add(rows.getLong(0))
                }
            }
        }
        if (addressIds.isEmpty()) return null
        val threadUri = android.provider.Telephony.Threads.CONTENT_URI.buildUpon().appendQueryParameter("simple", "true").build()
        var matchedThread: Long? = null
        provider.query(threadUri, arrayOf(ID, android.provider.Telephony.Threads.RECIPIENT_IDS), null, null, null)?.use { rows ->
            while (rows.moveToNext()) {
                val ids = rows.getString(1)?.split(' ')?.mapNotNull(String::toLongOrNull).orEmpty()
                if (ids.size == 1 && ids[0] in addressIds) {
                    matchedThread = rows.getLong(0)
                    break
                }
            }
        }
        val threadId = matchedThread ?: return null
        val latestSms = provider.query(
            Sms.CONTENT_URI,
            arrayOf(Sms.ADDRESS, Sms.BODY, Sms.DATE),
            "${Sms.THREAD_ID} = ? AND ${Sms.TYPE} != ?",
            arrayOf(threadId.toString(), Sms.MESSAGE_TYPE_DRAFT.toString()),
            "${Sms.DATE} DESC, $ID DESC",
        )?.use { rows ->
            if (rows.moveToFirst()) Conversation(
                threadId,
                rows.getString(0)?.takeIf(String::isNotBlank) ?: rawNumber,
                rawNumber,
                rows.getString(1).orEmpty(),
                rows.getLong(2),
            ) else null
        }
        return latestSms ?: Conversation(threadId, rawNumber, rawNumber, "", System.currentTimeMillis())
    }

    fun conversationLinks(threadId: Long): List<SharedLink> {
        if (!context.isDefaultSms() || threadId <= 0L) return emptyList()
        val texts = mutableListOf<Triple<Long, String, Boolean>>()
        provider.query(
            Sms.CONTENT_URI,
            arrayOf(Sms.DATE, Sms.BODY, Sms.TYPE),
            "${Sms.THREAD_ID} = ? AND ${Sms.TYPE} != ?",
            arrayOf(threadId.toString(), Sms.MESSAGE_TYPE_DRAFT.toString()),
            "${Sms.DATE} DESC, $ID DESC",
        )?.use { rows ->
            var count = 0
            while (count < 500 && rows.moveToNext()) {
                val body = rows.getString(1).orEmpty()
                if (body.contains("://") || body.contains("www.", ignoreCase = true) || '.' in body) {
                    texts.add(Triple(rows.getLong(0), body, rows.getInt(2) != Sms.MESSAGE_TYPE_INBOX))
                }
                count++
            }
        }
        mms.textMessages(threadId).forEach { (time, pair) ->
            val (body, outgoing) = pair
            if (body.contains("://") || body.contains("www.", ignoreCase = true) || '.' in body) {
                texts.add(Triple(time, body, outgoing))
            }
        }
        val seen = mutableSetOf<String>()
        val result = mutableListOf<SharedLink>()
        for ((time, body, outgoing) in texts.sortedByDescending { it.first }) {
            val matcher = android.util.Patterns.WEB_URL.matcher(body)
            while (matcher.find()) {
                val raw = matcher.group() ?: continue
                if (raw.contains('@') && !raw.startsWith("http", ignoreCase = true)) continue
                val normalized = if (raw.startsWith("http://", true) || raw.startsWith("https://", true)) raw else "https://$raw"
                val parsed = runCatching { Uri.parse(normalized) }.getOrNull() ?: continue
                if (parsed.scheme !in listOf("http", "https")) continue
                val host = parsed.host?.removePrefix("www.")?.takeIf(String::isNotBlank) ?: continue
                if ('.' !in host) continue
                if (!seen.add(normalized)) continue
                result.add(SharedLink(raw, normalized, host, body.trim().take(120), time, outgoing))
            }
        }
        return result
    }

    fun conversationImageParts(threadId: Long): List<SharedAttachment> {
        if (!context.isDefaultSms() || threadId <= 0L) return emptyList()
        return mms.imageAttachments(threadId)
    }

    fun messagesByKeys(threadId: Long, keys: Set<String>): List<TextMessage> {
        if (!context.isDefaultSms() || threadId <= 0L || keys.isEmpty()) return emptyList()
        val smsIds = mutableSetOf<Long>()
        val mmsIds = mutableSetOf<Long>()
        for (key in keys) {
            val parts = key.split(':')
            if (parts.size != 3) continue
            val id = parts[1].toLongOrNull() ?: continue
            when (parts[0]) {
                "sms" -> smsIds.add(id)
                "mms" -> mmsIds.add(id)
            }
        }
        val found = mutableListOf<TextMessage>()
        if (smsIds.isNotEmpty()) {
            val placeholders = smsIds.joinToString(",") { "?" }
            provider.query(
                Sms.CONTENT_URI,
                arrayOf(ID, Sms.BODY, Sms.DATE, Sms.TYPE, Sms.READ, Sms.LOCKED),
                "${Sms.THREAD_ID} = ? AND $ID IN ($placeholders)",
                (listOf(threadId.toString()) + smsIds.map(Long::toString)).toTypedArray(),
                "${Sms.DATE} DESC",
            )?.use { rows ->
                while (rows.moveToNext()) {
                    val type = rows.getInt(3)
                    val outgoing = type != Sms.MESSAGE_TYPE_INBOX
                    found.add(
                        TextMessage(
                            rows.getLong(0), rows.getString(1).orEmpty(), rows.getLong(2), outgoing,
                            locked = rows.getInt(5) != 0,
                        ),
                    )
                }
            }
        }
        found.addAll(mms.messagesByIds(threadId, mmsIds))
        return found.filter { it.pinKey() in keys }.sortedByDescending(TextMessage::time)
    }

    fun mmsConversationAfterDownload(id: Long): Conversation? =
        if (context.isDefaultSms()) mms.conversationAfterDownload(id) else null

    fun notificationConversation(target: NotificationTarget): Conversation? {
        if (!context.isDefaultSms()) return null
        if (target.multimedia) return mms.conversationForNotification(target.row, target.time)
        return provider.query(
            ContentUris.withAppendedId(Sms.Inbox.CONTENT_URI, target.row),
            arrayOf(Sms.THREAD_ID, Sms.ADDRESS, Sms.BODY),
            "${Sms.DATE} = ?", arrayOf(target.time.toString()), null,
        )?.use { rows ->
            if (!rows.moveToFirst()) return null
            val thread = rows.getLong(0).takeIf { it > 0 } ?: return null
            val address = rows.getString(1)?.takeIf(String::isNotBlank) ?: return null
            Conversation(thread, address, address, rows.getString(2).orEmpty(), target.time)
        }
    }

    fun mmsGroupChoices(id: Long, thread: Long): MmsGroupOptions? =
        if (context.isDefaultSms()) mms.unresolvedGroup(context, id, thread) else null

    fun resolveMmsGroup(id: Long, thread: Long, options: MmsGroupOptions, self: String): Conversation? =
        if (context.isDefaultSms()) mms.resolveGroup(context, id, thread, options, self) else null

    fun markMmsRead(threadId: Long, rows: List<Long>) {
        if (context.isDefaultSms()) rows.chunked(200).forEach { mms.markRead(threadId, it) }
    }

    fun prepareConversationDeletion(thread: Long): ConversationDeletion {
        check(thread > 0)
        if (!context.isDefaultSms()) throw SecurityException()
        return ConversationDeletion(thread, deletableRows(Sms.CONTENT_URI, thread), deletableRows(Mms.CONTENT_URI, thread))
    }

    private val deletable = "${Sms.THREAD_ID} = ? AND (${Sms.LOCKED} = 0 OR ${Sms.LOCKED} IS NULL)"

    private fun deletableRows(uri: Uri, thread: Long): Map<Long, Long> = buildMap {
        checkNotNull(provider.query(uri, arrayOf(ID, Sms.DATE), deletable, arrayOf(thread.toString()), null)).use {
            while (it.moveToNext()) put(it.getLong(0), it.getLong(1))
        }
    }

    fun deleteConversation(snapshot: ConversationDeletion): Boolean = deleteRows(snapshot, preserveProtected = true)

    fun deleteMessage(thread: Long, message: TextMessage): Boolean {
        val snapshot = if (message.mms) ConversationDeletion(thread, emptyMap(), mapOf(message.id to message.time / 1000))
        else ConversationDeletion(thread, mapOf(message.id to message.time), emptyMap())
        return deleteRows(snapshot, preserveProtected = false)
    }

    private fun deleteRows(snapshot: ConversationDeletion, preserveProtected: Boolean): Boolean = synchronized(messageWriteLock) {
        if (!context.isDefaultSms()) throw SecurityException()
        val thread = snapshot.thread
        fun delete(uri: Uri, rows: Map<Long, Long>, multimedia: Boolean): Boolean {
            val removed = mutableSetOf<Long>()
            var remaining = false
            for (batch in rows.keys.chunked(200)) {
                val byId = "$ID IN (${batch.joinToString(",") { "?" }})"
                val ids = batch.map(Long::toString).toTypedArray()
                val confirmedRows = batch.joinToString(" OR ") { "($ID = ? AND ${Sms.DATE} = ?)" }
                val identity = batch.flatMap { listOf(it.toString(), rows.getValue(it).toString()) }
                provider.delete(uri, "$deletable AND ($confirmedRows)", (listOf(thread.toString()) + identity).toTypedArray())
                val surviving = buildSet {
                    checkNotNull(provider.query(uri, arrayOf(ID, Sms.THREAD_ID, Sms.LOCKED, Sms.DATE), byId, ids, null))
                        .use { cursor ->
                            while (cursor.moveToNext()) {
                                val id = cursor.getLong(0)
                                add(id)
                                if (rows[id] == cursor.getLong(3) &&
                                    (!preserveProtected || (cursor.getLong(1) == thread && cursor.getInt(2) == 0))
                                ) remaining = true
                            }
                        }
                }
                removed.addAll(batch - surviving)
            }
            removed.forEach { cancelIncomingNotification(context, it, multimedia) }
            val cacheCleared = !multimedia || deleteCachedDownloads(removed)
            return !remaining && cacheCleared
        }
        val smsRemoved = delete(Sms.CONTENT_URI, snapshot.sms, false)
        val mmsRemoved = delete(Mms.CONTENT_URI, snapshot.mms, true)
        smsRemoved && mmsRemoved
    }

    private fun deleteCachedDownloads(rows: Set<Long>): Boolean {
        if (rows.isEmpty()) return true
        val files = File(context.cacheDir, "mms-payloads").listFiles().orEmpty()
        var saved = true
        for (file in files) {
            if (file.name.substringBefore('-').toLongOrNull() in rows && !file.delete() && file.exists()) saved = false
        }
        val cache = context.getSharedPreferences("mms_downloads", Context.MODE_PRIVATE)
        val edit = cache.edit()
        rows.forEach { edit.remove(it.toString()) }
        return edit.commit() && saved
    }

    fun markRead(threadId: Long, rows: List<Long>) {
        if (!context.isDefaultSms()) return
        val values = ContentValues().apply {
            put(Sms.READ, 1)
            put(Sms.SEEN, 1)
        }
        for (chunk in rows.chunked(200)) {
            val placeholders = chunk.joinToString(",") { "?" }
            provider.update(
                Sms.Inbox.CONTENT_URI,
                values,
                "${Sms.THREAD_ID} = ? AND $ID IN ($placeholders) AND (${Sms.READ} = 0 OR ${Sms.SEEN} = 0)",
                (listOf(threadId) + chunk).map { it.toString() }.toTypedArray(),
            )
        }
    }

    fun accept(intent: Intent): AcceptedSms? {
        if (!context.isDefaultSms()) return null
        val parts = Sms.Intents.getMessagesFromIntent(intent).filterNotNull()
        val first = parts.firstOrNull() ?: return null
        val address = first.originatingAddress?.takeIf(String::isNotBlank) ?: return null
        val body = parts.joinToString("") { it.messageBody.orEmpty() }
        if (body.isEmpty()) return null
        @Suppress("DEPRECATION")
        val subId = (intent.extras?.get("subscription") as? Number)?.toInt()
        val time = System.currentTimeMillis()
        val uri = provider.insert(Sms.Inbox.CONTENT_URI, ContentValues().apply {
            put(Sms.ADDRESS, address)
            put(Sms.BODY, body)
            put(Sms.DATE, time)
            put(Sms.DATE_SENT, first.timestampMillis)
            put(Sms.READ, 0)
            put(Sms.SEEN, 0)
            subId?.let { put(Sms.SUBSCRIPTION_ID, it) }
        }) ?: return null
        return AcceptedSms(NotificationTarget(ContentUris.parseId(uri), time, multimedia = false), address, body)
    }

    fun send(rawAddress: String, body: String, replyThread: Long? = null): Conversation {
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
        require(replyThread == null || replyThread == thread) {
            "The saved recipient no longer matches this conversation."
        }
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
        val pending = PendingSend(time, UUID.randomUUID().toString(), "?".repeat(parts.size))
        val saved = synchronized(sendResultsLock) {
            prefs.edit().putString(id.toString(), pending.encode()).commit()
        }
        if (!saved) {
            setStatus(row, time, false)
            return Conversation(thread, address, address, body, time)
        }
        try {
            val sent = ArrayList(parts.indices.map { part ->
                val callback = Intent(context, SentReceiver::class.java)
                    .setData(Uri.parse("glissend-sms://sent/$id/${pending.token}/$part"))
                PendingIntent.getBroadcast(context, 0, callback, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT)
            })
            if (parts.size == 1) manager.sendTextMessage(address, null, parts[0], sent[0], null)
            else manager.sendMultipartTextMessage(address, null, parts, sent, null)
        } catch (_: RuntimeException) {
            // Submission may have crossed the binder boundary. Keep its distinct state unconfirmed.
        }
        return Conversation(thread, address, address, body, time)
    }

    fun recordSendResult(intent: Intent, resultCode: Int) = synchronized(sendResultsLock) {
        val path = intent.data?.takeIf { it.scheme == "glissend-sms" && it.host == "sent" }?.pathSegments
            ?: return@synchronized
        if (path.size != 3) return@synchronized
        val id = path[0].toLongOrNull() ?: return@synchronized
        val part = path[2].toIntOrNull() ?: return@synchronized
        val key = id.toString()
        val current = PendingSend.decode(prefs.getString(key, null)) ?: return@synchronized
        if (current.token != path[1] || part !in current.parts.indices || current.parts[part] != '?') return@synchronized

        val result = if (resultCode == Activity.RESULT_OK) "Y" else "N"
        val updated = current.copy(parts = current.parts.replaceRange(part, part + 1, result))
        if (prefs.edit().putString(key, updated.encode()).commit()) settle(id, updated)
    }

    fun reconcileSendResults() = synchronized(sendResultsLock) {
        if (!context.isDefaultSms()) return@synchronized
        for ((key, value) in prefs.all) {
            val id = key.toLongOrNull() ?: continue
            val pending = PendingSend.decode(value as? String)
            if (pending != null) settle(id, pending)
        }
    }

    private fun settle(id: Long, pending: PendingSend) {
        if ('?' in pending.parts || !context.isDefaultSms()) return
        setStatus(ContentUris.withAppendedId(Sms.CONTENT_URI, id), pending.timestamp, 'N' !in pending.parts)
        if (context.isDefaultSms()) prefs.edit().remove(id.toString()).apply()
    }

    private fun setStatus(row: Uri, timestamp: Long, success: Boolean) {
        provider.update(
            row,
            ContentValues().apply {
                put(Sms.TYPE, if (success) Sms.MESSAGE_TYPE_SENT else Sms.MESSAGE_TYPE_FAILED)
            },
            "${Sms.TYPE} = ? AND ${Sms.DATE} = ? AND ${Sms.CREATOR} = ?",
            arrayOf(Sms.MESSAGE_TYPE_OUTBOX.toString(), timestamp.toString(), context.packageName),
        )
    }
}
