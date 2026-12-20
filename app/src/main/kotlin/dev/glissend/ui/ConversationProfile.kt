package dev.glissend.ui

import android.content.ContentUris
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.Telephony.Mms
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeSourceRetention
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import dev.glissend.sms.ChatWallpaper
import dev.glissend.sms.SharedAttachment
import dev.glissend.sms.SharedLink
import dev.glissend.sms.dialablePhoneNumber
import dev.glissend.sms.pinKey
import dev.glissend.sms.wallpaperPresets
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private val profileMediaParts = Uri.withAppendedPath(Mms.CONTENT_URI, "part")
private val profileImagePool = Dispatchers.IO.limitedParallelism(2)

@Composable
internal fun ChatWallpaperBackdrop(
    wallpaper: ChatWallpaper,
    photo: Bitmap?,
    modifier: Modifier = Modifier,
) {
    val colours = MaterialTheme.colorScheme
    val night = colours.background.red < 0.35f
    Crossfade(targetState = wallpaper, animationSpec = tween(320), modifier = modifier, label = "Chat wallpaper") { target ->
        when (target) {
            is ChatWallpaper.Default -> Box(Modifier.fillMaxSize())
            is ChatWallpaper.Preset -> {
                val preset = wallpaperPresets.firstOrNull { it.id == target.id }
                if (preset == null) Box(Modifier.fillMaxSize())
                else {
                    val stops = if (night) preset.darkColors else preset.lightColors
                    Box(Modifier.fillMaxSize().background(Brush.linearGradient(colors = stops)))
                }
            }
            is ChatWallpaper.Photo -> {
                Box(Modifier.fillMaxSize()) {
                    if (photo != null) {
                        Image(
                            remember(photo) { photo.asImageBitmap() },
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                            filterQuality = FilterQuality.High,
                        )
                        Box(
                            Modifier.fillMaxSize().background(
                                if (night) Color.Black.copy(alpha = 0.40f) else Color.White.copy(alpha = 0.28f),
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ConversationProfile(
    conversation: Conversation,
    displayTitle: String,
    photo: Bitmap?,
    isGroup: Boolean,
    groupKey: String?,
    localGroupName: String?,
    links: List<SharedLink>,
    attachments: List<SharedAttachment>,
    pinnedMessages: List<TextMessage>,
    wallpaper: ChatWallpaper,
    wallpaperPhoto: Bitmap?,
    onBack: () -> Unit,
    onRenameGroup: ((String?) -> Unit)?,
    onEditContact: ((String) -> Unit)?,
    onPickGroupPhoto: ((String) -> Unit)?,
    onRemoveGroupPhoto: ((String) -> Unit)?,
    onCall: ((String) -> Unit)?,
    onDeleteConversation: (() -> Unit)?,
    onOpenLink: (String) -> Unit,
    onOpenAttachment: (List<SharedAttachment>, Int) -> Unit,
    onJumpToPinned: (TextMessage) -> Unit,
    onUnpin: (TextMessage) -> Unit,
    onSelectWallpaperPreset: (String?) -> Unit,
    onPickWallpaperPhoto: () -> Unit,
    onClearWallpaper: () -> Unit,
    profileError: String? = null,
) {
    BackHandler(onBack = onBack)
    val colours = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val backdropHaze = rememberHazeState()
    val backdropInput = remember(backdropHaze) {
        HazeInput.Sources(state = backdropHaze, retention = HazeSourceRetention.ClearWhenUnavailable)
    }
    val scrollHaze = rememberHazeState()
    val scrollInput = remember(scrollHaze) {
        HazeInput.Sources(state = scrollHaze, retention = HazeSourceRetention.ClearWhenUnavailable)
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    var groupMenuOpen by remember { mutableStateOf(false) }
    var renameDialogOpen by remember { mutableStateOf(false) }
    val dialNumber = remember(conversation.address) {
        if (isGroup) null else dialablePhoneNumber(conversation.address)
    }
    val tabLabels = remember { listOf("Links", "Media", "Pinned", "Wallpaper") }

    Box(Modifier.fillMaxSize().background(colours.background)) {
        // Sibling backdrop captured by the Profile pill bar & action pills (no self-capture!)
        Box(Modifier.fillMaxSize().hazeSource(backdropHaze)) {
            Atmosphere(Modifier.fillMaxSize())
        }
        Box(Modifier.fillMaxSize().hazeSource(scrollHaze)) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().navigationBarsPadding(),
                contentPadding = PaddingValues(start = 21.dp, end = 21.dp, top = topInset + 72.dp, bottom = 48.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Avatar + tappable name + subtitle
                item(key = "profile-header") {
                    Column(
                        Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box {
                            val avatarModifier = Modifier.size(96.dp)
                            if (isGroup && groupKey != null && onPickGroupPhoto != null) {
                                Box(
                                    Modifier.size(96.dp).clip(CircleShape)
                                        .clickable(role = Role.Button) { groupMenuOpen = true }
                                        .semantics { contentDescription = "Group photo options" },
                                ) {
                                    ProfileAvatar(conversation, displayTitle, photo, avatarModifier)
                                }
                                GlassMenu(expanded = groupMenuOpen, dismiss = { groupMenuOpen = false }) {
                                    DropdownMenuItem(
                                        text = { Text(if (photo == null) "Add group photo" else "Change group photo") },
                                        leadingIcon = { Glyph(Symbol.Photo, null) },
                                        onClick = { groupMenuOpen = false; onPickGroupPhoto(groupKey) },
                                    )
                                    if (photo != null && onRemoveGroupPhoto != null) {
                                        DropdownMenuItem(
                                            text = { Text("Remove group photo", color = colours.error) },
                                            leadingIcon = { Glyph(Symbol.Delete, null, colours.error) },
                                            onClick = { groupMenuOpen = false; onRemoveGroupPhoto(groupKey) },
                                        )
                                    }
                                }
                            } else {
                                ProfileAvatar(conversation, displayTitle, photo, avatarModifier)
                            }
                        }

                        Spacer(Modifier.height(14.dp))

                        val nameClickable = (isGroup && onRenameGroup != null) || (!isGroup && onEditContact != null)
                        Row(
                            Modifier.clip(GlassPill)
                                .then(
                                    if (nameClickable) Modifier.clickable(role = Role.Button) {
                                        if (isGroup) renameDialogOpen = true
                                        else onEditContact?.invoke(conversation.address)
                                    }.padding(horizontal = 14.dp, vertical = 6.dp)
                                    else Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                displayTitle,
                                style = type.headlineSmall,
                                color = colours.onBackground,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.semantics { heading() },
                            )
                            if (nameClickable) {
                                Spacer(Modifier.width(7.dp))
                                Glyph(Symbol.Edit, if (isGroup) "Rename group" else "Edit contact", colours.primary, size = 16.dp)
                            }
                        }

                        val subtitle = when {
                            isGroup -> conversation.address.split(',').map(String::trim).filter(String::isNotEmpty)
                                .let { members -> "${members.size} people · ${members.joinToString(", ")}" }
                            conversation.title != displayTitle -> conversation.title
                            else -> conversation.address
                        }
                        if (subtitle.isNotBlank()) {
                            Text(
                                subtitle,
                                style = type.bodyMedium,
                                color = colours.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }

                        Spacer(Modifier.height(16.dp))

                        if (profileError != null) {
                            Text(
                                profileError,
                                style = type.bodyMedium,
                                color = colours.error,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                        }

                        // Quick actions
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (!isGroup && dialNumber != null && onCall != null) {
                                GlassSurface(backdropInput, onClick = { onCall(dialNumber) }) {
                                    Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Glyph(Symbol.Call, null, colours.primary, size = 18.dp)
                                        Spacer(Modifier.width(6.dp))
                                        Text("Call", style = type.labelMedium, color = colours.onBackground)
                                    }
                                }
                            }
                            if (isGroup && onRenameGroup != null) {
                                GlassSurface(backdropInput, onClick = { renameDialogOpen = true }) {
                                    Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Glyph(Symbol.Edit, null, colours.primary, size = 18.dp)
                                        Spacer(Modifier.width(6.dp))
                                        Text("Rename", style = type.labelMedium, color = colours.onBackground)
                                    }
                                }
                            }
                            if (isGroup && groupKey != null && onPickGroupPhoto != null) {
                                GlassSurface(backdropInput, onClick = { groupMenuOpen = true }) {
                                    Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Glyph(Symbol.Photo, null, colours.primary, size = 18.dp)
                                        Spacer(Modifier.width(6.dp))
                                        Text("Photo", style = type.labelMedium, color = colours.onBackground)
                                    }
                                }
                            }
                            if (onDeleteConversation != null) {
                                GlassSurface(
                                    backdropInput,
                                    modifier = Modifier.semantics { contentDescription = "Delete conversation" },
                                    tint = colours.error.copy(alpha = 0.14f),
                                    onClick = onDeleteConversation,
                                ) {
                                    Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Glyph(Symbol.Delete, null, colours.error, size = 18.dp)
                                        Spacer(Modifier.width(6.dp))
                                        Text("Delete", style = type.labelMedium, color = colours.error)
                                    }
                                }
                            }
                        }
                    }
                }

                // Aesthetic floating glass pill bar
                item(key = "profile-tabs") {
                    GlassSegmentedTabs(
                        input = backdropInput,
                        labels = tabLabels,
                        selectedIndex = selectedTab,
                        onSelect = { selectedTab = it },
                        modifier = Modifier.padding(vertical = 6.dp),
                    )
                }

                // Active tab content with smooth directional transition
                item(key = "profile-tab-content") {
                    AnimatedContent(
                        targetState = selectedTab,
                        transitionSpec = {
                            val forward = targetState > initialState
                            (fadeIn(tween(200)) + slideInHorizontally(tween(260)) { if (forward) it / 8 else -it / 8 })
                                .togetherWith(
                                    fadeOut(tween(140)) + slideOutHorizontally(tween(220)) { if (forward) -it / 8 else it / 8 },
                                )
                        },
                        label = "Profile tab switch",
                    ) { tab ->
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            when (tab) {
                                0 -> {
                                    if (links.isEmpty()) {
                                        EmptyTabCard(Symbol.Link, "No links shared yet", "Links sent in this conversation will appear here.")
                                    } else {
                                        links.forEach { link ->
                                            Row(
                                                Modifier.fillMaxWidth()
                                                    .clip(RoundedCornerShape(20.dp))
                                                    .background(colours.surface.copy(alpha = 0.56f))
                                                    .clickable { onOpenLink(link.normalizedUrl) }
                                                    .padding(14.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Box(
                                                    Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                                                        .background(colours.primary.copy(alpha = 0.16f)),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Glyph(Symbol.Link, null, colours.primary, size = 18.dp)
                                                }
                                                Spacer(Modifier.width(12.dp))
                                                Column(Modifier.weight(1f)) {
                                                    Text(link.host, style = type.titleMedium, color = colours.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Text(link.url, style = type.bodyMedium, color = colours.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    if (link.snippet.isNotBlank() && link.snippet != link.url) {
                                                        Text(link.snippet, style = type.labelMedium, color = colours.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                1 -> {
                                    if (attachments.isEmpty()) {
                                        EmptyTabCard(Symbol.Gallery, "No attachments yet", "Photos shared in this conversation will appear here.")
                                    } else {
                                        attachments.chunked(3).forEachIndexed { rowIndex, rowItems ->
                                            Row(
                                                Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                rowItems.forEachIndexed { colIndex, attachment ->
                                                    val globalIndex = rowIndex * 3 + colIndex
                                                    Box(
                                                        Modifier.weight(1f).aspectRatio(1f)
                                                            .clip(RoundedCornerShape(14.dp))
                                                            .background(colours.surface.copy(alpha = 0.56f))
                                                            .clickable { onOpenAttachment(attachments, globalIndex) },
                                                    ) {
                                                        ProfileThumbnail(ContentUris.withAppendedId(profileMediaParts, attachment.partId))
                                                    }
                                                }
                                                repeat(3 - rowItems.size) {
                                                    Spacer(Modifier.weight(1f))
                                                }
                                            }
                                        }
                                    }
                                }
                                2 -> {
                                    if (pinnedMessages.isEmpty()) {
                                        EmptyTabCard(Symbol.Pin, "No pinned messages", "Press and hold any message to pin it locally.")
                                    } else {
                                        pinnedMessages.forEach { message ->
                                            Row(
                                                Modifier.fillMaxWidth()
                                                    .clip(RoundedCornerShape(20.dp))
                                                    .background(colours.surface.copy(alpha = 0.56f))
                                                    .clickable { onJumpToPinned(message) }
                                                    .padding(14.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Box(
                                                    Modifier.size(38.dp).clip(CircleShape)
                                                        .background(colours.primary.copy(alpha = 0.16f)),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Glyph(Symbol.Pin, null, colours.primary, size = 18.dp)
                                                }
                                                Spacer(Modifier.width(12.dp))
                                                Column(Modifier.weight(1f)) {
                                                    Text(
                                                        if (message.captionlessMedia && message.imageParts.isNotEmpty()) "Photo" else message.body,
                                                        style = type.bodyLarge,
                                                        color = colours.onBackground,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    Text(
                                                        if (message.outgoing) "You" else "Contact",
                                                        style = type.labelMedium,
                                                        color = colours.onSurfaceVariant,
                                                    )
                                                }
                                                TextButton(onClick = { onUnpin(message) }) {
                                                    Text("Unpin")
                                                }
                                            }
                                        }
                                    }
                                }
                                3 -> {
                                    Column(
                                        Modifier.fillMaxWidth()
                                            .clip(RoundedCornerShape(24.dp))
                                            .background(colours.surface.copy(alpha = 0.56f))
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Text("Chat wallpaper", style = type.titleMedium, color = colours.onBackground)
                                        Text(
                                            "Saved only for this conversation on this device.",
                                            style = type.bodyMedium,
                                            color = colours.onSurfaceVariant,
                                        )
                                        val night = colours.background.red < 0.35f
                                        val options = listOf<String?>(null) + wallpaperPresets.map { it.id }
                                        options.chunked(3).forEach { row ->
                                            Row(
                                                Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                row.forEach { presetId ->
                                                    val isSelected = (presetId == null && wallpaper is ChatWallpaper.Default) ||
                                                        (wallpaper is ChatWallpaper.Preset && wallpaper.id == presetId)
                                                    val preset = wallpaperPresets.firstOrNull { it.id == presetId }
                                                    val borderColour by animateColorAsState(
                                                        targetValue = if (isSelected) colours.primary else colours.outlineVariant.copy(alpha = 0.5f),
                                                        animationSpec = tween(220),
                                                        label = "Swatch border",
                                                    )
                                                    Column(
                                                        Modifier.weight(1f)
                                                            .clip(RoundedCornerShape(16.dp))
                                                            .border(
                                                                width = if (isSelected) 2.dp else 1.dp,
                                                                color = borderColour,
                                                                shape = RoundedCornerShape(16.dp),
                                                            )
                                                            .clickable { onSelectWallpaperPreset(presetId) }
                                                            .padding(4.dp),
                                                        horizontalAlignment = Alignment.CenterHorizontally,
                                                    ) {
                                                        Box(
                                                            Modifier.fillMaxWidth().height(54.dp)
                                                                .clip(RoundedCornerShape(12.dp))
                                                                .background(
                                                                    if (preset != null) {
                                                                        Brush.linearGradient(if (night) preset.darkColors else preset.lightColors)
                                                                    } else {
                                                                        Brush.linearGradient(listOf(colours.background, colours.surface))
                                                                    },
                                                                ),
                                                            contentAlignment = Alignment.Center,
                                                        ) {
                                                            androidx.compose.animation.AnimatedVisibility(
                                                                visible = isSelected,
                                                                enter = scaleIn(initialScale = 0.5f) + fadeIn(),
                                                                exit = scaleOut(targetScale = 0.5f) + fadeOut(),
                                                            ) {
                                                                Box(
                                                                    Modifier.size(24.dp).clip(CircleShape).background(colours.primary),
                                                                    contentAlignment = Alignment.Center,
                                                                ) {
                                                                    Glyph(Symbol.Check, "Selected", colours.onPrimary, size = 14.dp)
                                                                }
                                                            }
                                                        }
                                                        Text(
                                                            preset?.label ?: "Default",
                                                            style = type.labelMedium,
                                                            color = colours.onBackground,
                                                            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                }
                                                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                                            }
                                        }
                                        if (wallpaper is ChatWallpaper.Photo && wallpaperPhoto != null) {
                                            Box(
                                                Modifier.fillMaxWidth().height(110.dp)
                                                    .clip(RoundedCornerShape(16.dp))
                                                    .border(2.dp, colours.primary, RoundedCornerShape(16.dp)),
                                            ) {
                                                Image(
                                                    remember(wallpaperPhoto) { wallpaperPhoto.asImageBitmap() },
                                                    "Current chat wallpaper",
                                                    Modifier.fillMaxSize(),
                                                    contentScale = ContentScale.Crop,
                                                    filterQuality = FilterQuality.High,
                                                )
                                            }
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            GlassSurface(backdropInput, onClick = onPickWallpaperPhoto) {
                                                Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                                                    Glyph(Symbol.Wallpaper, null, colours.primary, size = 18.dp)
                                                    Spacer(Modifier.width(8.dp))
                                                    Text("Choose photo", style = type.labelMedium, color = colours.onBackground)
                                                }
                                            }
                                            if (wallpaper !is ChatWallpaper.Default) {
                                                GlassSurface(backdropInput, onClick = onClearWallpaper) {
                                                    Text("Reset", style = type.labelMedium, color = colours.error, modifier = Modifier.padding(horizontal = 14.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Top floating header
        Row(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding()
                .padding(start = 24.dp, end = 24.dp, top = 17.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassSurface(scrollInput, Modifier.size(49.dp), onClick = onBack) {
                Glyph(Symbol.Back, "Back")
            }
            Spacer(Modifier.width(13.dp))
            Text("Details", style = type.titleMedium, color = colours.onBackground)
        }
    }

    if (renameDialogOpen && onRenameGroup != null) {
        val state = remember { TextFieldState(localGroupName.orEmpty()) }
        AlertDialog(
            onDismissRequest = { renameDialogOpen = false },
            shape = GlassPanelShape,
            containerColor = glassPanelColour(),
            title = { Text("Rename group") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Saved locally on this device.", style = type.bodyMedium, color = colours.onSurfaceVariant)
                    Box(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(colours.background.copy(alpha = 0.6f))
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                    ) {
                        Field(state, "Group name", Modifier.fillMaxWidth(), singleLine = true, placeholder = "Group name")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val value = state.text.toString().trim().takeIf(String::isNotEmpty)
                    onRenameGroup(value)
                    renameDialogOpen = false
                }) { Text("Save") }
            },
            dismissButton = {
                Row {
                    if (!localGroupName.isNullOrBlank()) {
                        TextButton(onClick = {
                            onRenameGroup(null)
                            renameDialogOpen = false
                        }) { Text("Reset") }
                    }
                    TextButton(onClick = { renameDialogOpen = false }) { Text("Cancel") }
                }
            },
        )
    }
}

@Composable
private fun EmptyTabCard(symbol: Symbol, title: String, subtitle: String) {
    val colours = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(colours.surface.copy(alpha = 0.44f))
            .padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Glyph(symbol, null, colours.onSurfaceVariant, size = 26.dp)
        Text(title, style = type.titleMedium, color = colours.onBackground)
        Text(subtitle, style = type.bodyMedium, color = colours.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
private fun ProfileAvatar(conversation: Conversation, title: String, photo: Bitmap?, modifier: Modifier) {
    val avatarKey = conversation.address.ifEmpty { conversation.title }
    val hue = remember(avatarKey) {
        listOf(Color(0xFF93D9CB), Color(0xFF99BCED), Color(0xFFCAB7EA), Color(0xFFFFCAA8), Color(0xFFA5D7EA))[
            (avatarKey.hashCode() and Int.MAX_VALUE) % 5
        ]
    }
    Box(
        modifier.clip(CircleShape).background(Brush.linearGradient(listOf(hue, hue.copy(alpha = 0.61f)))),
        contentAlignment = Alignment.Center,
    ) {
        if (photo != null) {
            Image(
                remember(photo) { photo.asImageBitmap() },
                if (',' in conversation.address) "Group photo" else "Contact photo",
                Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.High,
            )
        } else {
            val ink = Color(0xFF13293B)
            if (conversation.address.isEmpty() || ',' in conversation.address) Glyph(Symbol.Contact, null, ink, size = 40.dp)
            else {
                val initials = remember(title) {
                    title.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1).uppercase() }
                }
                Text(initials, color = ink, style = MaterialTheme.typography.headlineSmall)
            }
        }
    }
}

@Composable
private fun ProfileThumbnail(uri: Uri) {
    val provider = LocalContext.current.contentResolver
    val bitmap by produceState<ImageBitmap?>(null, uri, provider) {
        value = withContext(profileImagePool) {
            try {
                val source = ImageDecoder.createSource(provider, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val longest = maxOf(info.size.width, info.size.height)
                    if (longest > 320) {
                        val ratio = 320f / longest
                        decoder.setTargetSize(
                            (info.size.width * ratio).roundToInt().coerceAtLeast(1),
                            (info.size.height * ratio).roundToInt().coerceAtLeast(1),
                        )
                    }
                }.asImageBitmap()
            } catch (_: IOException) {
                null
            } catch (_: SecurityException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
        }
    }
    bitmap?.let {
        Image(it, "Image attachment", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}
