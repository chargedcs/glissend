package dev.glissend.sms

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.net.Uri
import android.provider.BaseColumns._ID as ID
import android.provider.Telephony.Mms
import android.provider.Telephony.MmsSms
import android.provider.Telephony.Threads
import android.telephony.PhoneNumberUtils
import dev.glissend.ui.Conversation
import dev.glissend.ui.TextMessage

private const val SEND_REQUEST = 128
private const val NOTIFICATION = 130
private const val RETRIEVE_CONFIRMATION = 132
private const val FROM = 137
private const val TO = 151
private const val CC = 130
private const val TEXT = "text/plain"
private const val SMIL = "application/smil"
private val imageTypes = setOf("image/jpeg", "image/png", "image/webp", "image/gif", "image/heic", "image/heif")

internal class MmsHistory(private val provider: ContentResolver) {
    private val partUri = Uri.withAppendedPath(Mms.CONTENT_URI, "part")

    private data class Row(val id: Long, val thread: Long, val time: Long, val box: Int, val unread: Boolean, val pending: Boolean, val retrieveStatus: Int, val responseStatus: Int, val subscription: Int) {
        val outgoing get() = box != Mms.MESSAGE_BOX_INBOX
    }

    private data class Entry(
        val row: Row,
        val text: String,
        val attachments: Int,
        val images: List<Long> = emptyList(),
    ) {
        val body get() = when {
            row.pending -> text.ifBlank { "Multimedia message available" }
            attachments == 0 -> text.ifBlank { "Multimedia message" }
            text.isBlank() -> if (attachments == 1) "1 attachment" else "$attachments attachments"
            attachments == 1 -> "$text\n1 attachment"
            else -> "$text\n$attachments attachments"
        }
    }

    fun conversations(limit: Int, query: String): SmsPage<Conversation> =
        conversationPage(read(limit, query = query), limit)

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
                val directSubscription = members.singleOrNull()?.takeIf(::isPhoneRecipient)
                    ?.let { directMmsSubscription(row, it) }
                val replyAddress = members.takeIf { row.outgoing || it.size > 1 || directSubscription != null }
                    ?.takeIf { it.all(::isPhoneRecipient) }?.sorted()?.joinToString(", ").orEmpty()
                Conversation(row.thread, replyAddress, title, entry.body, row.time, row.thread in unread, directSubscription)
            },
            entries.size > limit,
        )
    }

    fun conversationAfterDownload(id: Long): Conversation? =
        conversationPage(read(1, id = id).filter { !it.row.pending && !it.row.outgoing }, 1).items.firstOrNull()

    private fun directMmsSubscription(row: Row, sender: String): Int? {
        if (row.pending) return null
        val (id, subscription) = if (!row.outgoing) row.id to row.subscription else provider.query(
            Mms.Inbox.CONTENT_URI, arrayOf(ID, Mms.SUBSCRIPTION_ID),
            "${Mms.THREAD_ID} = ? AND ${Mms.MESSAGE_TYPE} = ?",
            arrayOf(row.thread.toString(), RETRIEVE_CONFIRMATION.toString()),
            "${Mms.DATE} DESC, $ID DESC",
        )?.use { if (it.moveToFirst()) it.getLong(0) to it.getInt(1) else null } ?: return null
        return subscription.takeIf { isDirectRecipient(id, sender) }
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

    private fun read(limit: Int, thread: Long? = null, query: String = "", id: Long? = null): List<Entry> = buildList {
        val selection = "${Mms.MESSAGE_BOX} != ${Mms.MESSAGE_BOX_DRAFTS} AND " +
            "${Mms.MESSAGE_TYPE} IN ($SEND_REQUEST, $NOTIFICATION, $RETRIEVE_CONFIRMATION)"
        val seenThreads = mutableSetOf<Long>()
        provider.query(
            if (id == null) Mms.CONTENT_URI else ContentUris.withAppendedId(Mms.CONTENT_URI, id),
            arrayOf(ID, Mms.THREAD_ID, Mms.DATE, Mms.MESSAGE_BOX, Mms.READ, Mms.MESSAGE_TYPE,
                Mms.RETRIEVE_STATUS, Mms.RESPONSE_STATUS, Mms.SUBSCRIPTION_ID),
            if (thread == null) selection else "$selection AND ${Mms.THREAD_ID} = ?",
            thread?.let { arrayOf(it.toString()) },
            "${Mms.DATE} DESC, $ID DESC",
        )?.use { cursor ->
            while (size <= limit) {
                val batch = buildList {
                    while (size < 32 && cursor.moveToNext()) {
                        val box = cursor.getInt(3)
                        val threadId = cursor.getLong(1)
                        if (thread == null && (threadId in seenThreads || threadId == 0L)) continue
                        add(
                            Row(
                                cursor.getLong(0), threadId, cursor.getLong(2) * 1000L, box,
                                box == Mms.MESSAGE_BOX_INBOX && cursor.getInt(4) == 0,
                                cursor.getInt(5) == NOTIFICATION, cursor.getInt(6), cursor.getInt(7), cursor.getInt(8),
                            ),
                        )
                    }
                }
                if (batch.isEmpty()) break
                val entries = parts(if (thread == null && query.isBlank()) batch.distinctBy(Row::thread) else batch)
                for (entry in entries) {
                    if (query.isNotBlank() && !entry.text.contains(query, ignoreCase = true)) continue
                    if (thread == null && !seenThreads.add(entry.row.thread)) continue
                    add(entry)
                    if (size > limit) break
                }
            }
        }
    }

    private fun parts(rows: List<Row>): List<Entry> {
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
        return rows.map { Entry(it, text[it.id].orEmpty().joinToString("\n"), attachments[it.id] ?: 0, images[it.id].orEmpty()) }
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

    private fun isPhoneRecipient(address: String): Boolean {
        val number = address.filter { it == '+' || it in '0'..'9' }
        return address.matches(Regex("[+0-9(). -]{2,40}")) && number.matches(Regex("\\+?[0-9]{2,20}"))
    }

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
