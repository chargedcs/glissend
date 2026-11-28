package dev.glissend.sms

import android.content.ContentResolver
import android.database.ContentObserver
import android.database.sqlite.SQLiteException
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

internal class ContactNames(private val resolver: ContentResolver, private val country: String) {
    private val cache = LruCache<String, String>(256)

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
            val name = cache.get(number) ?: lookupName(resolver, number, country).also { cache.put(number, it) }
            if (name.isNotEmpty()) found = true
            name.ifEmpty { address }
        }
        if (found) names.joinToString(", ") else ""
    }
}

internal class ContactNumberMatches(private val dialed: Set<String>, private val country: String) {
    val isEmpty: Boolean get() = dialed.isEmpty()
    private val international = dialed.mapNotNullTo(mutableSetOf(), ::international)

    fun contains(address: String): Boolean {
        val number = dialablePhoneNumber(address) ?: return false
        return number in dialed || international(number) in international
    }

    private fun international(number: String): String? =
        PhoneNumberUtils.formatNumberToE164(number, country)
}

private fun lookupName(resolver: ContentResolver, number: String, country: String): String = try {
    val uri = PhoneLookup.CONTENT_FILTER_URI.buildUpon().appendPath(number).build()
    resolver.query(uri, arrayOf(PhoneLookup.DISPLAY_NAME, PhoneLookup.NUMBER), null, null, null)?.use { rows ->
        var name = ""
        while (rows.moveToNext()) {
            val candidateNumber = rows.getString(1)?.let(::dialablePhoneNumber) ?: continue
            if (number != candidateNumber && (country.isEmpty() ||
                    !PhoneNumberUtils.areSamePhoneNumber(number, candidateNumber, country))
            ) continue
            val candidate = rows.getString(0)?.trim().orEmpty()
            if (candidate.isEmpty()) continue
            if (name.isNotEmpty() && candidate != name) return@use ""
            name = candidate
        }
        name
    }.orEmpty()
} catch (_: SecurityException) {
    ""
} catch (_: SQLiteException) {
    ""
}
