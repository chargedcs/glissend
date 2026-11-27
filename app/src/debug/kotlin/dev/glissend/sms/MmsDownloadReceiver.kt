package dev.glissend.sms

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Telephony.Mms
import android.provider.Telephony.Threads
import android.telephony.PhoneNumberUtils
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.util.Base64
import androidx.core.content.FileProvider
import dev.glissend.mms.codec.pdu.AcknowledgeInd
import dev.glissend.mms.codec.pdu.EncodedStringValue
import dev.glissend.mms.codec.pdu.PduComposer
import dev.glissend.mms.codec.pdu.PduHeaders
import dev.glissend.mms.codec.pdu.PduParser
import dev.glissend.mms.codec.pdu.RetrieveConf
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.Executors

private const val MAX_PAYLOAD = 4 * 1024 * 1024
private const val RETRY_AFTER_MS = 120_000L
private const val TYPE_PENDING = PduHeaders.MESSAGE_TYPE_NOTIFICATION_IND
private const val TYPE_DOWNLOADED = PduHeaders.MESSAGE_TYPE_RETRIEVE_CONF
private const val RECIPIENT_TYPES = "${Mms.Addr.TYPE} IN (${PduHeaders.TO}, ${PduHeaders.CC})"
private val downloadQueue = Executors.newSingleThreadExecutor()

class MmsPayloadProvider : FileProvider()

class MmsDownloadReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra("row", 0)
        if (id <= 0L) return
        val status = resultCode
        val event = goAsync()
        downloadQueue.execute {
            try {
                val callback = intent.data?.takeIf { it.scheme == "glissend-mms" }
                if (callback == null) {
                    if (context.isDefaultSms()) beginDownload(context, id)
                } else {
                    val token = callback.lastPathSegment?.takeIf(::validToken) ?: return@execute
                    when (callback.host) {
                        "download" -> finishDownload(context, id, token, status)
                        "ack" -> payload(context, id, token, "ack").delete()
                    }
                }
            } catch (_: Exception) {
                // Keep the notice available for retry if storage or the SMS role is unavailable.
            } finally {
                event.finish()
            }
        }
    }
}

private fun rowUri(id: Long): Uri = ContentUris.withAppendedId(Mms.CONTENT_URI, id)

private fun payload(context: Context, id: Long, token: String, suffix: String = "pdu") =
    File(context.cacheDir, "mms-payloads/$id-$token.$suffix")

internal fun mmsPayloadUri(context: Context, file: File): Uri =
    FileProvider.getUriForFile(context, "${context.packageName}.mms-payloads", file)

private fun completion(context: Context, action: String, id: Long, token: String): PendingIntent {
    val callback = Intent(context, MmsDownloadReceiver::class.java)
        .setData(Uri.parse("glissend-mms://$action/$id/$token"))
        .putExtra("row", id)
    return PendingIntent.getBroadcast(
        context, 0, callback, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT,
    )
}

private data class Notice(
    val location: String,
    val transaction: String,
    val subscription: Int,
    val size: Long,
    val expires: Long,
    val date: Long,
) {
    fun fingerprint(): String {
        val input = "$date|$subscription|${transaction.length}:$transaction$location"
        return Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(input.toByteArray()), Base64.NO_WRAP)
    }

    fun selectionArgs() = arrayOf(TYPE_PENDING.toString(), location, transaction, subscription.toString(), date.toString())
}

private val sameNotice = "${Mms.MESSAGE_TYPE} = ? AND ${Mms.CONTENT_LOCATION} = ? AND " +
    "${Mms.TRANSACTION_ID} = ? AND ${Mms.SUBSCRIPTION_ID} = ? AND ${Mms.DATE} = ?"

private fun readNotice(context: Context, id: Long): Notice? =
    context.contentResolver.query(
        rowUri(id),
        arrayOf(Mms.CONTENT_LOCATION, Mms.TRANSACTION_ID, Mms.SUBSCRIPTION_ID, Mms.MESSAGE_SIZE, Mms.EXPIRY, Mms.DATE),
        "${Mms.MESSAGE_TYPE} = ? AND ${Mms.MESSAGE_BOX} = ?",
        arrayOf(TYPE_PENDING.toString(), Mms.MESSAGE_BOX_INBOX.toString()),
        null,
    )?.use {
        if (!it.moveToFirst()) return null
        val location = it.getString(0) ?: return null
        val transaction = it.getString(1) ?: return null
        Notice(location, transaction, it.getInt(2), it.getLong(3), it.getLong(4), it.getLong(5))
    }

private fun downloadStatus(context: Context, id: Long, notice: Notice, status: Int) {
    context.contentResolver.update(
        rowUri(id),
        ContentValues().apply { put(Mms.RETRIEVE_STATUS, status) },
        sameNotice,
        notice.selectionArgs(),
    )
}

private fun beginDownload(context: Context, id: Long) {
    val notice = readNotice(context, id) ?: return
    val prefs = context.getSharedPreferences("mms_downloads", Context.MODE_PRIVATE)
    val key = id.toString()
    val old = prefs.getString(key, null)?.split('|', limit = 4).orEmpty()
    val previous = old.firstOrNull()?.takeIf(::validToken)
    val started = old.getOrNull(1)?.toLongOrNull()
    val fingerprint = notice.fingerprint()
    val now = System.currentTimeMillis()
    if (previous != null && old.getOrNull(2) == fingerprint) {
        if (old.getOrNull(3) == "ready" && payload(context, id, previous).length() in 1..MAX_PAYLOAD) {
            finishDownload(context, id, previous, Activity.RESULT_OK)
            return
        }
        if (old.getOrNull(3) != "ready" && started != null && now - started in 0 until RETRY_AFTER_MS) return
    }
    if (previous != null) payload(context, id, previous).delete()

    val uri = Uri.parse(notice.location)
    if (notice.location.length > 2048 || uri.scheme !in listOf("http", "https") ||
        uri.host.isNullOrBlank() || uri.userInfo != null ||
        !SubscriptionManager.isValidSubscriptionId(notice.subscription) ||
        notice.size > MAX_PAYLOAD || (notice.expires > 0 && notice.expires <= now / 1000)
    ) {
        prefs.edit().remove(key).apply()
        downloadStatus(context, id, notice, PduHeaders.RETRIEVE_STATUS_ERROR_PERMANENT_FAILURE)
        return
    }

    val token = UUID.randomUUID().toString()
    val file = payload(context, id, token)
    file.parentFile?.mkdirs()
    if (!file.createNewFile()) return
    try {
        check(prefs.edit().putString(key, "$token|$now|$fingerprint").commit())
        downloadStatus(context, id, notice, 0)
        context.getSystemService(SmsManager::class.java).createForSubscriptionId(notice.subscription)
            .downloadMultimediaMessage(context, notice.location, mmsPayloadUri(context, file), null,
                completion(context, "download", id, token))
    } catch (_: Exception) {
        // The pending token remains valid if submission crossed the binder boundary.
        downloadStatus(context, id, notice, PduHeaders.RETRIEVE_STATUS_ERROR_TRANSIENT_FAILURE)
    }
}

private fun validToken(token: String): Boolean =
    token.length == 36 && token.all { it == '-' || it in '0'..'9' || it in 'a'..'f' }

private fun finishDownload(context: Context, id: Long, token: String, result: Int) {
    val file = payload(context, id, token)
    val prefs = context.getSharedPreferences("mms_downloads", Context.MODE_PRIVATE)
    val key = id.toString()
    val stored = prefs.getString(key, null)
    val request = stored?.split('|', limit = 4).orEmpty()
    if (request.firstOrNull() != token) {
        file.delete()
        return
    }
    val ready = result == Activity.RESULT_OK && file.length() in 1..MAX_PAYLOAD
    if (ready && request.getOrNull(3) != "ready") {
        prefs.edit().putString(key, "$stored|ready").commit()
    }
    var discard = !ready
    try {
        if (!context.isDefaultSms()) return
        val notice = readNotice(context, id)
        if (notice == null || notice.fingerprint() != request.getOrNull(2)) {
            discard = true
            return
        }
        val retrieved = if (ready) parseDownload(file.readBytes()) else null
        val saved = retrieved != null && storeDownload(context, id, notice, retrieved)
        discard = true
        if (saved) {
            retrieved?.transactionId?.takeIf { it.size in 1..128 }?.let { transaction ->
                runCatching { acknowledge(context, id, notice, token, transaction) }
            }
        } else {
            downloadStatus(context, id, notice, PduHeaders.RETRIEVE_STATUS_ERROR_TRANSIENT_FAILURE)
        }
    } finally {
        if (discard) {
            file.delete()
            prefs.edit().remove(key).apply()
        }
    }
}

private fun acknowledge(context: Context, id: Long, notice: Notice, token: String, transaction: ByteArray) {
    val ack = AcknowledgeInd(PduHeaders.CURRENT_MMS_VERSION, transaction).apply {
        reportAllowed = PduHeaders.VALUE_NO
    }
    val bytes = PduComposer(context, ack).make() ?: return
    val file = payload(context, id, token, "ack")
    try {
        file.writeBytes(bytes)
        val manager = context.getSystemService(SmsManager::class.java).createForSubscriptionId(notice.subscription)
        val notifyViaLocation = runCatching {
            manager.carrierConfigValues.getBoolean(SmsManager.MMS_CONFIG_NOTIFY_WAP_MMSC_ENABLED)
        }.getOrDefault(false)
        manager.sendMultimediaMessage(
            context, mmsPayloadUri(context, file), notice.location.takeIf { notifyViaLocation }, null,
            completion(context, "ack", id, token),
        )
    } catch (failure: Exception) {
        file.delete()
        throw failure
    }
}

private fun parseDownload(bytes: ByteArray): RetrieveConf? {
    if (bytes.size !in 1..MAX_PAYLOAD) return null
    val response = runCatching { PduParser(bytes, true).parse() as? RetrieveConf }.getOrNull() ?: return null
    return response.takeIf { it.retrieveStatus == 0 || it.retrieveStatus == PduHeaders.RETRIEVE_STATUS_OK }
}

private fun storeRecipients(
    context: Context,
    row: Uri,
    subscription: Int,
    response: RetrieveConf,
): Long? {
    val provider = context.contentResolver
    val addressUri = Uri.withAppendedPath(row, "addr")
    val sender = provider.query(
        addressUri, arrayOf(Mms.Addr.ADDRESS), "${Mms.Addr.TYPE} = ?", arrayOf(PduHeaders.FROM.toString()), null,
    )?.use { if (it.moveToFirst()) it.getString(0) else null }
    val recipients = buildSet {
        for ((type, values) in listOf(PduHeaders.TO to response.to, PduHeaders.CC to response.cc)) {
            for (value in values.orEmpty()) {
                val address = value.string.trim()
                if (address.length in 1..254 && address != "insert-address-token") add(type to address)
            }
        }
    }
    val thread = sender?.let {
        val retrievedSender = response.from?.string?.trim()?.takeUnless { address ->
            address.isBlank() || address == "insert-address-token"
        }
        groupThread(context, subscription, it, retrievedSender, recipients.map { entry -> entry.second })
    }
    provider.delete(addressUri, RECIPIENT_TYPES, null)
    for ((type, address) in recipients) {
        checkNotNull(provider.insert(addressUri, ContentValues().apply {
            put(Mms.Addr.TYPE, type)
            put(Mms.Addr.ADDRESS, address)
            put(Mms.Addr.CHARSET, 106)
        }))
    }
    return thread
}

@SuppressLint("MissingPermission")
private fun groupThread(
    context: Context,
    subscription: Int,
    sender: String,
    retrievedSender: String?,
    recipients: List<String>,
): Long? {
    if (recipients.size < 2 ||
        context.checkSelfPermission(Manifest.permission.READ_PHONE_NUMBERS) != PackageManager.PERMISSION_GRANTED
    ) return null
    val self = runCatching { context.getSystemService(SubscriptionManager::class.java).getPhoneNumber(subscription) }
        .getOrNull()?.takeIf(String::isNotBlank) ?: return null
    val country = context.getSystemService(TelephonyManager::class.java)
        .createForSubscriptionId(subscription).simCountryIso.uppercase()
    fun sameNumber(first: String, second: String): Boolean =
        first == second || PhoneNumberUtils.areSamePhoneNumber(first, second, country)

    if (retrievedSender != null && !sameNumber(sender, retrievedSender)) return null
    if (recipients.none { sameNumber(it, self) } || sameNumber(sender, self)) return null
    val members = mutableListOf(sender)
    for (recipient in recipients) {
        if (!sameNumber(recipient, self) && members.none { sameNumber(it, recipient) }) members.add(recipient)
    }
    return if (members.size > 1) Threads.getOrCreateThreadId(context, members.toSet()) else null
}

private fun storeDownload(context: Context, id: Long, notice: Notice, response: RetrieveConf): Boolean {
    val body = response.body ?: return false
    if (body.partsNum !in 1..100) return false

    val provider = context.contentResolver
    val row = rowUri(id)
    if (readNotice(context, id) != notice) return false

    // Keep partial parts attached to the notice until its final provider update succeeds.
    val parts = Uri.withAppendedPath(row, "part")
    provider.delete(parts, null, null)
    val inserted = mutableListOf<Uri>()
    var saved = false
    try {
        for (index in 0 until body.partsNum) {
            val part = body.getPart(index)
            val type = part.contentType?.toString(Charsets.US_ASCII)
                ?.takeIf { it.length in 3..127 && '/' in it } ?: return false
            val data = part.data ?: return false
            val inline = type == "text/plain" || type == "application/smil" || type == "text/html"
            val ref = provider.insert(parts, ContentValues().apply {
                put(Mms.Part.CONTENT_TYPE, type)
                put(Mms.Part.SEQ, index)
                put(Mms.Part.CHARSET, part.charset)
                part.name?.let { put(Mms.Part.NAME, it.toString(Charsets.ISO_8859_1)) }
                part.contentId?.let { put(Mms.Part.CONTENT_ID, it.toString(Charsets.ISO_8859_1)) }
                part.contentLocation?.let { put(Mms.Part.CONTENT_LOCATION, it.toString(Charsets.ISO_8859_1)) }
                if (inline) put(Mms.Part.TEXT, EncodedStringValue(part.charset, data).string)
            }) ?: return false
            inserted.add(ref)
            if (!inline) {
                provider.openOutputStream(ref)?.use { it.write(data) } ?: return false
            }
        }
        val group = storeRecipients(context, row, notice.subscription, response)
        saved = provider.update(row, ContentValues().apply {
            if (group != null) {
                put(Mms.THREAD_ID, group)
                put(Mms.READ, 0)
                put(Mms.SEEN, 0)
            }
            put(Mms.MESSAGE_TYPE, TYPE_DOWNLOADED)
            put(Mms.RETRIEVE_STATUS, PduHeaders.RETRIEVE_STATUS_OK)
            response.messageId?.let { put(Mms.MESSAGE_ID, it.toString(Charsets.ISO_8859_1)) }
        }, sameNotice, notice.selectionArgs()) == 1
        return saved
    } finally {
        if (!saved && readNotice(context, id) == notice) {
            inserted.forEach { provider.delete(it, null, null) }
            provider.delete(Uri.withAppendedPath(row, "addr"), RECIPIENT_TYPES, null)
        }
    }
}
