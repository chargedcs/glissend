package dev.glissend.sms

import android.content.ContentResolver
import androidx.compose.runtime.Composable
import dev.glissend.ui.Conversation

internal typealias ContactDirectoryEntry = dev.gliss.ui.ContactDirectoryEntry
internal typealias ContactNames = dev.gliss.ui.ContactNames
internal typealias ContactNumberMatches = dev.gliss.ui.ContactNumberMatches

@Composable
internal fun rememberContactNames(
    enabled: Boolean,
    resolver: ContentResolver,
): ContactNames? = dev.gliss.ui.rememberContactNames(enabled, resolver)

internal suspend fun ContactNames.title(conversation: Conversation): String {
    val addresses = conversation.address.ifEmpty { conversation.unavailableReplyAddress }
        .split(',').map(String::trim).filter(String::isNotEmpty)
    return titleForAddresses(addresses)
}
