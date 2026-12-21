package dev.glissend.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import dev.gliss.ui.ContactsDirectoryTab
import dev.glissend.sms.ContactDirectoryEntry
import dev.glissend.sms.ContactNames

@Composable
internal fun ContactsTab(
    contacts: List<ContactDirectoryEntry>,
    contactPhotos: ContactNames?,
    hasPermission: Boolean,
    query: String,
    searching: Boolean,
    topPadding: Dp,
    compact: Boolean,
    onRequestPermission: () -> Unit,
    onOpenContact: (ContactDirectoryEntry) -> Unit,
    listState: LazyListState = rememberLazyListState(),
) {
    ContactsDirectoryTab(
        contacts = contacts,
        contactPhotos = contactPhotos,
        hasPermission = hasPermission,
        query = query,
        searching = searching,
        topPadding = topPadding,
        compact = compact,
        permissionDescription = "Allow Contacts access to scroll through your contacts and jump straight into a conversation.",
        onRequestPermission = onRequestPermission,
        onOpenContact = onOpenContact,
        listState = listState,
    )
}
