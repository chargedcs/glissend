package dev.glissend.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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
    val colours = MaterialTheme.colorScheme
    val type = MaterialTheme.typography

    val filtered = remember(contacts, query) {
        if (query.isBlank()) contacts
        else contacts.filter {
            it.name.contains(query, ignoreCase = true) || it.number.contains(query, ignoreCase = true)
        }
    }
    val grouped = remember(filtered) {
        filtered.groupBy { entry ->
            entry.name.firstOrNull()?.uppercaseChar()?.takeIf(Char::isLetter)?.toString() ?: "#"
        }.toSortedMap(compareBy<String> { if (it == "#") 1 else 0 }.thenBy { it })
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().navigationBarsPadding(),
        contentPadding = PaddingValues(start = 21.dp, end = 21.dp, top = topPadding, bottom = 112.dp),
    ) {
        item(key = "contacts-heading") {
            Text(
                "Contacts",
                style = type.displaySmall,
                color = colours.onBackground,
                modifier = Modifier.padding(start = 3.dp, bottom = 22.dp).semantics { heading() },
            )
        }
        if (!hasPermission) {
            item(key = "contacts-permission") {
                Column(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(colours.surface.copy(alpha = 0.56f))
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Browse your contacts", style = type.titleMedium, color = colours.onBackground)
                    Text(
                        "Allow Contacts access to scroll through your contacts and jump straight into a conversation.",
                        style = type.bodyMedium,
                        color = colours.onSurfaceVariant,
                    )
                    Button(onClick = onRequestPermission, shape = GlassPill) {
                        Text("Allow Contacts")
                    }
                }
            }
            return@LazyColumn
        }
        item(key = "contacts-count") {
            Row(
                Modifier.fillMaxWidth().padding(start = 7.dp, end = 7.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    if (searching) "Matching contacts" else "All contacts",
                    color = colours.onSurfaceVariant,
                    style = type.labelMedium,
                )
                Text(filtered.size.toString(), color = colours.onSurfaceVariant, style = type.labelMedium)
            }
        }
        if (filtered.isEmpty()) {
            item(key = "contacts-empty") {
                Text(
                    if (searching) "No matching contacts" else "No contacts found",
                    color = colours.onBackground,
                    style = type.titleMedium,
                    modifier = Modifier.padding(12.dp),
                )
            }
        } else {
            grouped.forEach { (section, entries) ->
                item(key = "section-$section") {
                    Text(
                        section,
                        color = colours.primary,
                        style = type.labelMedium,
                        modifier = Modifier.padding(start = 10.dp, top = 12.dp, bottom = 6.dp).semantics { heading() },
                    )
                }
                items(entries, key = { "${it.contactId}:${it.number}" }) { entry ->
                    val photo = key(contactPhotos, entry.photoUri) {
                        val loaded by produceState<Bitmap?>(null) {
                            value = entry.photoUri?.let { contactPhotos?.photo(it) }
                        }
                        loaded
                    }
                    ContactRow(entry, photo, compact) { onOpenContact(entry) }
                    Spacer(Modifier.height(5.dp))
                }
            }
        }
    }
}

@Composable
private fun ContactRow(
    entry: ContactDirectoryEntry,
    photo: Bitmap?,
    compact: Boolean,
    onClick: () -> Unit,
) {
    val colours = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val hue = remember(entry.number) {
        listOf(Color(0xFF93D9CB), Color(0xFF99BCED), Color(0xFFCAB7EA), Color(0xFFFFCAA8), Color(0xFFA5D7EA))[
            (entry.number.hashCode() and Int.MAX_VALUE) % 5
        ]
    }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.975f else 1f,
        animationSpec = spring(dampingRatio = 0.74f, stiffness = 460f),
        label = "Contact row press",
    )
    Row(
        Modifier.fillMaxWidth()
            .then(
                if (scale != 1f) Modifier.graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                } else Modifier,
            )
            .clip(RoundedCornerShape(22.dp))
            .background(colours.surface.copy(alpha = 0.34f))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(46.dp).clip(CircleShape)
                .background(Brush.linearGradient(listOf(hue, hue.copy(alpha = 0.62f)))),
            contentAlignment = Alignment.Center,
        ) {
            if (photo != null) {
                Image(
                    remember(photo) { photo.asImageBitmap() },
                    "Contact photo",
                    Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.High,
                )
            } else {
                val initials = remember(entry.name) {
                    entry.name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1).uppercase() }
                }
                Text(initials, color = Color(0xFF13293B), style = type.titleMedium)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                entry.name,
                color = colours.onBackground,
                style = type.titleMedium,
                maxLines = if (compact) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                entry.number,
                color = colours.onSurfaceVariant,
                style = type.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
