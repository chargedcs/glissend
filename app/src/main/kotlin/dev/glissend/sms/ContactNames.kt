package dev.glissend.sms

import android.content.ContentResolver
import android.database.ContentObserver
import android.database.sqlite.SQLiteException
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.PhoneLookup
import android.telephony.PhoneNumberUtils
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import dev.glissend.ui.Conversation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

@Composable
internal fun rememberContactNames(
    enabled: Boolean,
    resolver: ContentResolver,
): ContactNames? {
    if (!enabled) return null
    var revision by remember(resolver) { mutableIntStateOf(0) }
    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { revision++ }
        }
        val observing = try {
            resolver.registerContentObserver(ContactsContract.AUTHORITY_URI, true, observer)
            true
        } catch (_: SecurityException) {
            false
        }
        onDispose { if (observing) resolver.unregisterContentObserver(observer) }
    }
    val country = LocalConfiguration.current.locales[0]?.country.orEmpty()
    return remember(resolver, revision, country) { ContactNames(resolver, country) }
}

internal data class ContactDirectoryEntry(
    val contactId: Long,
    val lookupKey: String?,
    val name: String,
    val number: String,
    val photoUri: Uri? = null,
)

internal class ContactNames(private val resolver: ContentResolver, private val country: String) {
    private val cache = LruCache<String, Contact>(256)
    private val photos = LruCache<Uri, Photo>(64)

    suspend fun allContacts(): List<ContactDirectoryEntry> = withContext(Dispatchers.IO) {
        val projection = arrayOf(
            Phone.CONTACT_ID,
            Phone.LOOKUP_KEY,
            Phone.DISPLAY_NAME_PRIMARY,
            Phone.NUMBER,
            Phone.PHOTO_URI,
            Phone.PHOTO_THUMBNAIL_URI,
        )
        val seen = mutableSetOf<String>()
        val results = mutableListOf<ContactDirectoryEntry>()
        try {
            resolver.query(
                Phone.CONTENT_URI,
                projection,
                null,
                null,
                "${Phone.DISPLAY_NAME_PRIMARY} COLLATE NOCASE ASC",
            )?.use { rows ->
                while (rows.moveToNext()) {
                    ensureActive()
                    val contactId = rows.getLong(0)
                    val lookupKey = rows.getString(1)
                    val rawNumber = rows.getString(3)?.trim().orEmpty()
                    val dialled = dialablePhoneNumber(rawNumber) ?: continue
                    val name = rows.getString(2)?.trim().orEmpty().ifEmpty { rawNumber }
                    val e164 = PhoneNumberUtils.formatNumberToE164(dialled, country) ?: dialled
                    val dedupeKey = "$contactId:$e164"
                    if (!seen.add(dedupeKey)) continue
                    val photoUri = (rows.getString(4)?.takeIf(String::isNotBlank)
                        ?: rows.getString(5)?.takeIf(String::isNotBlank))?.let(Uri::parse)
                    results.add(ContactDirectoryEntry(contactId, lookupKey, name, rawNumber, photoUri))
                }
            }
        } catch (_: SecurityException) {
            return@withContext emptyList()
        } catch (_: SQLiteException) {
            return@withContext emptyList()
        }
        results
    }

    suspend fun contactLookupUri(address: String): Uri? = withContext(Dispatchers.IO) {
        val number = dialablePhoneNumber(address) ?: return@withContext null
        try {
            val uri = PhoneLookup.CONTENT_FILTER_URI.buildUpon().appendPath(number).build()
            val columns = arrayOf(PhoneLookup.CONTACT_ID, PhoneLookup._ID, PhoneLookup.LOOKUP_KEY)
            resolver.query(uri, columns, null, null, null)?.use { rows ->
                if (!rows.moveToFirst()) return@use null
                val id = if (!rows.isNull(0) && rows.getLong(0) > 0L) rows.getLong(0) else rows.getLong(1)
                val key = rows.getString(2) ?: return@use null
                ContactsContract.Contacts.getLookupUri(id, key)
            }
        } catch (_: SecurityException) {
            null
        } catch (_: SQLiteException) {
            null
        }
    }

    suspend fun search(query: String): ContactNumberMatches = withContext(Dispatchers.IO) {
        val uri = Phone.CONTENT_FILTER_URI.buildUpon().appendPath(query)
            .appendQueryParameter(ContactsContract.DIRECTORY_PARAM_KEY, ContactsContract.Directory.DEFAULT.toString())
            .appendQueryParameter(Phone.SEARCH_DISPLAY_NAME_KEY, "1")
            .appendQueryParameter(Phone.SEARCH_PHONE_NUMBER_KEY, "0")
            .build()
        val numbers = try {
            buildSet {
                resolver.query(uri, arrayOf(Phone.NUMBER), null, null, null)?.use { rows ->
                    while (rows.moveToNext()) {
                        ensureActive()
                        rows.getString(0)?.let(::dialablePhoneNumber)?.let(::add)
                    }
                }
            }
        } catch (_: SecurityException) {
            emptySet()
        } catch (_: SQLiteException) {
            emptySet()
        }
        ContactNumberMatches(numbers, country)
    }

    suspend fun title(conversation: Conversation): String = withContext(Dispatchers.IO) {
        val addresses = conversation.address.ifEmpty { conversation.unavailableReplyAddress }
            .split(',').map(String::trim).filter(String::isNotEmpty)
        var found = false
        val names = addresses.map { address ->
            ensureActive()
            val number = dialablePhoneNumber(address) ?: return@map address
            val name = contact(number).name
            if (name.isNotEmpty()) found = true
            name.ifEmpty { address }
        }
        if (found) names.joinToString(", ") else ""
    }

    suspend fun photo(address: String): Bitmap? = withContext(avatarDecoding) {
        val number = dialablePhoneNumber(address) ?: return@withContext null
        val uri = contact(number).photo ?: return@withContext null
        photo(uri)
    }

    suspend fun photo(uri: Uri): Bitmap? = withContext(avatarDecoding) {
        if (uri.scheme != "content" || uri.authority != ContactsContract.AUTHORITY) return@withContext null
        val cached = photos.get(uri)
        if (cached != null) return@withContext cached.bitmap
        val bitmap = readAvatar(android.graphics.ImageDecoder.createSource(resolver, uri))
        photos.put(uri, Photo(bitmap))
        bitmap
    }

    private fun contact(number: String) =
        cache.get(number) ?: lookupContact(resolver, number, country).also { cache.put(number, it) }

    private data class Photo(val bitmap: Bitmap?)
}

internal class ContactNumberMatches(private val dialled: Set<String>, private val country: String) {
    val isEmpty: Boolean get() = dialled.isEmpty()
    private val international = dialled.mapNotNullTo(mutableSetOf(), ::international)

    fun contains(address: String): Boolean {
        val number = dialablePhoneNumber(address) ?: return false
        return number in dialled || international(number) in international
    }

    private fun international(number: String): String? =
        PhoneNumberUtils.formatNumberToE164(number, country)
}

private data class Contact(val name: String = "", val photo: Uri? = null)

private fun lookupContact(resolver: ContentResolver, number: String, country: String): Contact = try {
    val uri = PhoneLookup.CONTENT_FILTER_URI.buildUpon().appendPath(number).build()
    val columns = arrayOf(
        PhoneLookup.DISPLAY_NAME,
        PhoneLookup.NUMBER,
        PhoneLookup.PHOTO_URI,
        PhoneLookup.PHOTO_THUMBNAIL_URI,
        PhoneLookup._ID,
    )
    resolver.query(uri, columns, null, null, null)?.use { rows ->
        var name = ""
        var photo: Uri? = null
        var id: Long? = null
        var ambiguousPhoto = false
        while (rows.moveToNext()) {
            val candidateNumber = rows.getString(1)?.let(::dialablePhoneNumber) ?: continue
            if (number != candidateNumber && (country.isEmpty() ||
                    !PhoneNumberUtils.areSamePhoneNumber(number, candidateNumber, country))
            ) continue
            val candidate = rows.getString(0)?.trim().orEmpty()
            if (candidate.isNotEmpty() && name.isNotEmpty() && candidate != name) return@use Contact()
            if (candidate.isNotEmpty()) name = candidate
            val candidateId = rows.getLong(4)
            if (id != null && id != candidateId) ambiguousPhoto = true
            id = candidateId
            val chosenPhoto = rows.getString(2)?.takeIf(String::isNotBlank)
                ?: rows.getString(3)?.takeIf(String::isNotBlank)
            chosenPhoto?.let { photo = Uri.parse(it) }
        }
        Contact(name, photo.takeUnless { ambiguousPhoto })
    } ?: Contact()
} catch (_: SecurityException) {
    Contact()
} catch (_: SQLiteException) {
    Contact()
}
