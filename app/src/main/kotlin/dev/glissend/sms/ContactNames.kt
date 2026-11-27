package dev.glissend.sms

import android.content.ContentResolver
import android.database.ContentObserver
import android.database.sqlite.SQLiteException
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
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
