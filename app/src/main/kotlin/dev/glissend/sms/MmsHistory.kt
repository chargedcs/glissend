package dev.glissend.sms

import android.content.ContentResolver
import android.content.Context
import android.content.ContentUris
import android.content.ContentValues
import android.net.Uri
import android.provider.BaseColumns._ID as ID
import android.provider.Telephony.Mms
import android.provider.Telephony.MmsSms
import android.provider.Telephony.Threads
import android.telephony.PhoneNumberUtils
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import dev.glissend.ui.Conversation
import dev.glissend.ui.TextMessage
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive

private const val SEND_REQUEST = 128
private const val NOTIFICATION = 130
private const val RETRIEVE_CONFIRMATION = 132
private const val UNRESOLVED_GROUP = "${Mms.THREAD_ID} = ? AND ${Mms.MESSAGE_BOX} = ${Mms.MESSAGE_BOX_INBOX} AND ${Mms.MESSAGE_TYPE} = $RETRIEVE_CONFIRMATION"
private const val FROM = 137
private const val TO = 151
private const val CC = 130
private const val TEXT = "text/plain"
private const val SMIL = "application/smil"
private val imageTypes = setOf("image/jpeg", "image/png", "image/webp", "image/gif", "image/heic", "image/heif")

internal fun Context.mmsCountry(subscription: Int): String = runCatching {
    getSystemService(TelephonyManager::class.java).createForSubscriptionId(subscription).simCountryIso.uppercase()
}.getOrDefault("")

internal fun sameMmsNumber(first: String, second: String, country: String): Boolean =
    first == second || PhoneNumberUtils.areSamePhoneNumber(first, second, country)

internal data class MmsGroupAddresses(val sender: String, val destinations: Set<String>) {
    fun members(self: String, country: String): Set<String> {
        if (sameMmsNumber(sender, self, country) || destinations.none { sameMmsNumber(it, self, country) }) return emptySet()
        return buildSet {
            add(sender)
            for (recipient in destinations) {
                if (!sameMmsNumber(recipient, self, country) && none { sameMmsNumber(it, recipient, country) }) add(recipient)
            }
        }
    }
}

internal data class MmsGroupOptions(val addresses: MmsGroupAddresses, val subscription: Int, val country: String)

internal class MmsHistory(private val provider: ContentResolver) {
    private val partUri = Uri.withAppendedPath(Mms.CONTENT_URI, "part")

    private data class Row(val id: Long, val thread: Long, val time: Long, val box: Int, val unread: Boolean, val pending: Boolean, val retrieveStatus: Int, val responseStatus: Int, val subscription: Int, val locked: Boolean) {
        val outgoing get() = box != Mms.MESSAGE_BOX_INBOX
    }

    private data class Entry(
        val row: Row,
        val text: String,
        val attachments: Int,
        val images: List<Long> = emptyList(),
        val senderAddress: String? = null,
    ) {
        val captionlessMedia get() = !row.pending && text.isBlank() && images.isNotEmpty()
        val body get() = when {
            row.pending -> text.ifBlank { "Multimedia message available" }
            attachments == 0 -> text.ifBlank { "Multimedia message" }
            text.isBlank() -> if (attachments == 1) "1 attachment" else "$attachments attachments"
            attachments == 1 -> "$text\n1 attachment"
            else -> "$text\n$attachments attachments"
        }
    }

    suspend fun conversations(limit: Int, query: String, contactThreads: Set<Long>): SmsPage<Conversation> =
        conversationPage(read(limit, query = query, contactThreads = contactThreads, job = coroutineContext[Job]), limit)

    suspend fun contactThreads(numbers: ContactNumberMatches): Set<Long> {
        val job = coroutineContext
        val addresses = Uri.withAppendedPath(MmsSms.CONTENT_URI, "canonical-addresses")
        val members = buildSet {
            provider.query(addresses, arrayOf(ID, "address"), null, null, null)?.use { rows ->
                while (rows.moveToNext()) {
                    job.ensureActive()
                    if (rows.getString(1)?.let(numbers::contains) == true) add(rows.getLong(0))
                }
            }
        }
        if (members.isEmpty()) return emptySet()
        val threads = Threads.CONTENT_URI.buildUpon().appendQueryParameter("simple", "true").build()
        return buildSet {
            provider.query(threads, arrayOf(ID, Threads.RECIPIENT_IDS), null, null, null)?.use { rows ->
                while (rows.moveToNext()) {
                    job.ensureActive()
                    if (rows.getString(1)?.split(' ')?.any { it.toLongOrNull() in members } == true) add(rows.getLong(0))
                }
            }
        }
    }

    private fun conversationPage(entries: List<Entry>, limit: Int): SmsPage<Conversation> {
        val visible = entries.take(limit)
        val threadIds = visible.map { it.row.thread }
        val unread = unreadThreads(threadIds)
        val recipients = threadRecipients(threadIds)
        return SmsPage(
            visible.map { entry ->
                val row = entry.row
                val members = recipients[row.thread].orEmpty()
                val people = if (row.outgoing || members.isEmpty()) participants(row).ifEmpty { members } else members
                val title = people.joinToString(", ").ifBlank { "Multimedia conversation" }
                val replySubscription = if (members.size > 1) {
                    incomingMms(row)?.second?.takeIf(SubscriptionManager::isValidSubscriptionId)
                } else {
                    members.singleOrNull()?.takeIf(::isPhoneRecipient)?.let { sender ->
                        incomingMms(row)?.takeIf { isDirectRecipient(it.first, sender) }?.second
                    }
                }
                val replyAddress = members.takeIf { row.outgoing || it.size > 1 || replySubscription != null }
                    ?.takeIf { it.all(::isPhoneRecipient) }?.sorted()?.joinToString(", ").orEmpty()
                Conversation(
                    row.thread, replyAddress, title, entry.body, row.time, row.thread in unread, replySubscription,
                    unavailableReplyAddress = if (replyAddress.isEmpty()) {
                        members.singleOrNull()?.takeIf(::isPhoneRecipient).orEmpty()
                    } else "",
                )
            },
            entries.size > limit,
        )
    }

    fun conversationAfterDownload(id: Long): Conversation? =
        conversationPage(read(1, id = id).filter { !it.row.pending && !it.row.outgoing }, 1).items.firstOrNull()

    fun conversationForNotification(id: Long, time: Long): Conversation? =
        conversationPage(read(1, id = id).filter { !it.row.outgoing && it.row.time / 1000 == time }, 1).items.firstOrNull()

    fun resolveGroup(context: Context, id: Long, thread: Long, options: MmsGroupOptions, self: String): Conversation? {
        if (unresolvedGroup(context, id, thread) != options) return null
        val (addresses, subscription, country) = options
        if (self !in addresses.destinations) return null
        val row = ContentUris.withAppendedId(Mms.CONTENT_URI, id)
        val members = addresses.members(self, country)
        if (members.size !in 2..10) return null
        val group = Threads.getOrCreateThreadId(context, members)
        if (group == thread) return null
        val preview = conversationAfterDownload(id) ?: return null
        val changed = provider.update(
            row,
            ContentValues().apply { put(Mms.THREAD_ID, group) },
            "$UNRESOLVED_GROUP AND ${Mms.SUBSCRIPTION_ID} = ?",
            arrayOf(thread.toString(), subscription.toString()),
        )
        val recipients = members.sorted().joinToString(", ")
        return preview.copy(id = group, address = recipients, title = recipients, mmsReplySubscription = subscription)
            .takeIf { changed == 1 }
    }

    fun unresolvedGroup(context: Context, id: Long, thread: Long): MmsGroupOptions? {
        val row = ContentUris.withAppendedId(Mms.CONTENT_URI, id)
        val subscription = provider.query(row, arrayOf(Mms.SUBSCRIPTION_ID), UNRESOLVED_GROUP, arrayOf(thread.toString()), null)
            ?.use { if (it.moveToFirst()) it.getInt(0) else null } ?: return null
        if (!SubscriptionManager.isValidSubscriptionId(subscription)) return null
        val country = context.mmsCountry(subscription)
        val uri = Uri.withAppendedPath(row, "addr")
        val addresses = provider.query(
            uri, arrayOf(Mms.Addr.TYPE, Mms.Addr.ADDRESS), "${Mms.Addr.TYPE} IN ($FROM, $TO, $CC)", null, null,
        )?.use { rows ->
            buildList<Pair<Int, String>> {
                while (rows.moveToNext()) {
                    val number = rows.getString(1)?.substringBefore("/TYPE=")?.trim()?.let(::dialablePhoneNumber) ?: return null
                    add(rows.getInt(0) to number)
                }
            }
        } ?: return null
        val sender = addresses.filter { it.first == FROM }.map { it.second }.distinct().singleOrNull() ?: return null
        val destinations = buildSet {
            for ((type, number) in addresses) {
                if (type != FROM && !sameMmsNumber(sender, number, country) &&
                    none { sameMmsNumber(it, number, country) }
                ) add(number)
            }
        }
        if (destinations.size !in 2..10) return null
        val canonical = threadRecipients(listOf(thread))[thread]?.singleOrNull()?.let(::dialablePhoneNumber) ?: return null
        return MmsGroupOptions(MmsGroupAddresses(sender, destinations), subscription, country)
            .takeIf { sameMmsNumber(canonical, sender, country) }
    }

    private fun incomingMms(row: Row): Pair<Long, Int>? {
        if (row.pending) return null
        return if (!row.outgoing) row.id to row.subscription else provider.query(
            Mms.Inbox.CONTENT_URI, arrayOf(ID, Mms.SUBSCRIPTION_ID),
            "${Mms.THREAD_ID} = ? AND ${Mms.MESSAGE_TYPE} = ?",
            arrayOf(row.thread.toString(), RETRIEVE_CONFIRMATION.toString()),
            "${Mms.DATE} DESC, $ID DESC",
        )?.use { if (it.moveToFirst()) it.getLong(0) to it.getInt(1) else null }
    }

    private fun isDirectRecipient(id: Long, sender: String): Boolean {
        val uri = Uri.withAppendedPath(ContentUris.withAppendedId(Mms.CONTENT_URI, id), "addr")
        return provider.query(
            uri, arrayOf(Mms.Addr.TYPE, Mms.Addr.ADDRESS), "${Mms.Addr.TYPE} IN ($FROM, $TO, $CC)", null, null,
        )?.use { rows ->
            var recipient: String? = null
            var hasTo = false
            var hasSender = false
            while (rows.moveToNext()) {
                val address = rows.getString(1)?.substringBefore("/TYPE=")?.trim() ?: return false
                if (!isPhoneRecipient(address)) return false
                val number = PhoneNumberUtils.stripSeparators(address)
                if (rows.getInt(0) == FROM) {
                    if (number != PhoneNumberUtils.stripSeparators(sender)) return false
                    hasSender = true
                } else {
                    if (recipient != null && number != recipient) return false
                    recipient = number
                    if (rows.getInt(0) == TO) hasTo = true
                }
            }
            hasSender && hasTo
        } ?: false
    }

    fun messages(thread: Long, limit: Int): SmsPage<TextMessage> {
        val entries = read(limit, thread)
        return SmsPage(
            entries.take(limit).map { entry ->
                val row = entry.row
                val status = when {
                    row.pending && row.retrieveStatus >= 224 -> "MMS · Download unavailable"
                    row.pending && row.retrieveStatus >= 192 -> "MMS · Download failed"
                    row.pending -> "MMS · Download pending"
                    row.box == Mms.MESSAGE_BOX_SENT -> "MMS · Sent"
                    row.box == Mms.MESSAGE_BOX_OUTBOX && row.responseStatus >= 129 -> "MMS · Send failed"
                    row.box == Mms.MESSAGE_BOX_OUTBOX -> "MMS · Send unconfirmed"
                    else -> "MMS"
                }
                TextMessage(
                    row.id, entry.body, row.time, row.outgoing, status, row.unread,
                    mms = true, downloadable = row.pending && row.retrieveStatus < 224, imageParts = entry.images,
                    locked = row.locked,
                    senderAddress = entry.senderAddress,
                    captionlessMedia = entry.captionlessMedia,
                )
            },
            entries.size > limit,
        )
    }

    private fun unreadThreads(threads: List<Long>): Set<Long> = buildSet {
        for (batch in threads.chunked(200)) {
            val placeholders = batch.joinToString(",") { "?" }
            provider.query(
                Mms.Inbox.CONTENT_URI,
                arrayOf(Mms.THREAD_ID),
                "${Mms.READ} = 0 AND ${Mms.MESSAGE_TYPE} IN ($NOTIFICATION, $RETRIEVE_CONFIRMATION) " +
                    "AND ${Mms.THREAD_ID} IN ($placeholders)",
                batch.map(Long::toString).toTypedArray(),
                null,
            )?.use { rows ->
                while (rows.moveToNext()) add(rows.getLong(0))
            }
        }
    }

    fun markRead(thread: Long, rows: List<Long>) {
        if (rows.isEmpty()) return
        provider.update(
            Mms.Inbox.CONTENT_URI,
            ContentValues().apply { put(Mms.READ, 1); put(Mms.SEEN, 1) },
            "${Mms.THREAD_ID} = ? AND $ID IN (${rows.joinToString(",") { "?" }}) AND ${Mms.READ} = 0",
            (listOf(thread) + rows).map(Long::toString).toTypedArray(),
        )
    }

    private fun read(
        limit: Int, thread: Long? = null, query: String = "", id: Long? = null, contactThreads: Set<Long> = emptySet(),
        job: Job? = null,
    ): List<Entry> = buildList {
        val selection = "${Mms.MESSAGE_BOX} != ${Mms.MESSAGE_BOX_DRAFTS} AND " +
            "${Mms.MESSAGE_TYPE} IN ($SEND_REQUEST, $NOTIFICATION, $RETRIEVE_CONFIRMATION)"
        val seenThreads = mutableSetOf<Long>()
        provider.query(
            if (id == null) Mms.CONTENT_URI else ContentUris.withAppendedId(Mms.CONTENT_URI, id),
            arrayOf(ID, Mms.THREAD_ID, Mms.DATE, Mms.MESSAGE_BOX, Mms.READ, Mms.MESSAGE_TYPE,
                Mms.RETRIEVE_STATUS, Mms.RESPONSE_STATUS, Mms.SUBSCRIPTION_ID, Mms.LOCKED),
            if (thread == null) selection else "$selection AND ${Mms.THREAD_ID} = ?",
            thread?.let { arrayOf(it.toString()) },
            "${Mms.DATE} DESC, $ID DESC",
        )?.use { cursor ->
            while (size <= limit) {
                job?.ensureActive()
                val batch = buildList {
                    while (size < 32 && cursor.moveToNext()) {
                        job?.ensureActive()
                        val box = cursor.getInt(3)
                        val threadId = cursor.getLong(1)
                        if (thread == null && (threadId in seenThreads || threadId == 0L)) continue
                        add(
                            Row(
                                cursor.getLong(0), threadId, cursor.getLong(2) * 1000L, box,
                                box == Mms.MESSAGE_BOX_INBOX && cursor.getInt(4) == 0,
                                cursor.getInt(5) == NOTIFICATION, cursor.getInt(6), cursor.getInt(7), cursor.getInt(8),
                                cursor.getInt(9) != 0,
                            ),
                        )
                    }
                }
                if (batch.isEmpty()) break
                val entries = parts(if (thread == null && query.isBlank()) batch.distinctBy(Row::thread) else batch, thread)
                for (entry in entries) {
                    if (query.isNotBlank() && entry.row.thread !in contactThreads &&
                        !entry.text.contains(query, ignoreCase = true)
                    ) continue
                    if (thread == null && !seenThreads.add(entry.row.thread)) continue
                    add(entry)
                    if (size > limit) break
                }
            }
        }
    }

    private fun parts(rows: List<Row>, thread: Long?): List<Entry> {
        val text = mutableMapOf<Long, MutableList<String>>()
        val attachments = mutableMapOf<Long, Int>()
        val images = mutableMapOf<Long, MutableList<Long>>()
        val finished = rows.filterNot(Row::pending)
        if (finished.isEmpty()) return rows.map { Entry(it, "", 0) }
        provider.query(
            partUri,
            arrayOf(Mms.Part.MSG_ID, Mms.Part.CONTENT_TYPE, Mms.Part.TEXT, ID),
            "${Mms.Part.MSG_ID} IN (${finished.joinToString(",") { "?" }})",
            finished.map { it.id.toString() }.toTypedArray(),
            "${Mms.Part.SEQ}, $ID",
        )?.use { parts ->
            while (parts.moveToNext()) {
                val id = parts.getLong(0)
                val type = parts.getString(1)
                when (type) {
                    TEXT -> parts.getString(2)?.let { text.getOrPut(id, ::mutableListOf).add(it) }
                    SMIL -> Unit
                    else -> {
                        attachments[id] = (attachments[id] ?: 0) + 1
                        if (type in imageTypes) images.getOrPut(id, ::mutableListOf).add(parts.getLong(3))
                    }
                }
            }
        }
        return rows.map { row ->
            val sender = if (!row.outgoing && thread != null) senderAddress(row) else null
            Entry(row, text[row.id].orEmpty().joinToString("\n"), attachments[row.id] ?: 0, images[row.id].orEmpty(), sender)
        }
    }

    private fun threadRecipients(threads: List<Long>): Map<Long, List<String>> {
        val memberIds = mutableMapOf<Long, List<Long>>()
        val addresses = mutableMapOf<Long, String>()
        val threadUri = Threads.CONTENT_URI.buildUpon().appendQueryParameter("simple", "true").build()
        val addressUri = Uri.withAppendedPath(MmsSms.CONTENT_URI, "canonical-addresses")

        for (batch in threads.chunked(200)) {
            val placeholders = batch.joinToString(",") { "?" }
            provider.query(threadUri, arrayOf(ID, Threads.RECIPIENT_IDS), "$ID IN ($placeholders)",
                batch.map(Long::toString).toTypedArray(), null)?.use { rows ->
                while (rows.moveToNext()) {
                    val values = rows.getString(1)?.split(' ')?.map { it.toLongOrNull() }.orEmpty()
                    if (values.isNotEmpty() && values.all { it != null }) {
                        memberIds[rows.getLong(0)] = values.filterNotNull()
                    }
                }
            }
        }
        for (batch in memberIds.values.flatten().distinct().chunked(200)) {
            val placeholders = batch.joinToString(",") { "?" }
            provider.query(addressUri, null, "$ID IN ($placeholders)", batch.map(Long::toString).toTypedArray(), null)
                ?.use { rows ->
                    val id = rows.getColumnIndexOrThrow(ID)
                    val address = rows.getColumnIndexOrThrow("address")
                    while (rows.moveToNext()) rows.getString(address)?.let { addresses[rows.getLong(id)] = it }
                }
        }
        return memberIds.mapValues { (_, ids) ->
            ids.mapNotNull(addresses::get).takeIf { it.size == ids.size }.orEmpty()
        }
    }

    fun imageAttachments(threadId: Long): List<SharedAttachment> {
        val entries = read(limit = 500, thread = threadId)
        return entries.flatMap { entry ->
            entry.images.map { partId ->
                SharedAttachment(partId, entry.row.id, entry.row.time, entry.text.takeIf(String::isNotBlank))
            }
        }
    }

    fun textMessages(threadId: Long, limit: Int = 500): List<Pair<Long, Pair<String, Boolean>>> {
        return read(limit = limit, thread = threadId)
            .filter { !it.row.pending && it.text.isNotBlank() }
            .map { it.row.time to (it.text to it.row.outgoing) }
    }

    fun messagesByIds(threadId: Long, ids: Set<Long>): List<TextMessage> {
        if (ids.isEmpty()) return emptyList()
        return ids.mapNotNull { id ->
            read(limit = 1, thread = threadId, id = id).firstOrNull()?.let { entry ->
                val row = entry.row
                val status = when {
                    row.pending -> "MMS · Download pending"
                    row.box == Mms.MESSAGE_BOX_SENT -> "MMS · Sent"
                    row.box == Mms.MESSAGE_BOX_OUTBOX && row.responseStatus >= 129 -> "MMS · Send failed"
                    row.box == Mms.MESSAGE_BOX_OUTBOX -> "MMS · Send unconfirmed"
                    else -> "MMS"
                }
                TextMessage(
                    row.id, entry.body, row.time, row.outgoing, status, row.unread,
                    mms = true, downloadable = row.pending && row.retrieveStatus < 224, imageParts = entry.images,
                    locked = row.locked, senderAddress = entry.senderAddress, captionlessMedia = entry.captionlessMedia,
                )
            }
        }
    }

    private fun senderAddress(row: Row): String? {
        val uri = Uri.withAppendedPath(ContentUris.withAppendedId(Mms.CONTENT_URI, row.id), "addr")
        return provider.query(
            uri, arrayOf(Mms.Addr.ADDRESS), "${Mms.Addr.TYPE} = ?", arrayOf(FROM.toString()), null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0)?.substringBefore("/TYPE=")?.trim()
                ?.takeIf { it.isNotEmpty() && it != "insert-address-token" }
            else null
        }
    }

    private fun isPhoneRecipient(address: String): Boolean = dialablePhoneNumber(address) != null

    private fun participants(row: Row): List<String> = buildList {
        val types = if (row.outgoing) "$TO, $CC" else "$FROM, $TO, $CC"
        val uri = Uri.withAppendedPath(ContentUris.withAppendedId(Mms.CONTENT_URI, row.id), "addr")
        provider.query(
            uri, arrayOf(Mms.Addr.ADDRESS), "${Mms.Addr.TYPE} IN ($types)", null, "$ID ASC",
        )?.use { addresses ->
            while (addresses.moveToNext()) {
                val address = addresses.getString(0)?.substringBefore("/TYPE=")?.trim().orEmpty()
                if (address.isNotEmpty() && address != "insert-address-token" && address !in this) add(address)
            }
        }
    }
}
