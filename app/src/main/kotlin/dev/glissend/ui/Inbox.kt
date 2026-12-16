package dev.glissend.ui

import android.text.format.DateUtils
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.IntOffset
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeSourceRetention
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import dev.glissend.sms.MmsGroupOptions
import dev.glissend.sms.ContactNames
import dev.glissend.sms.GroupPhotos

internal data class Conversation(
    val id: Long,
    val address: String,
    val title: String,
    val preview: String,
    val time: Long,
    val unread: Boolean = false,
    val mmsReplySubscription: Int? = null,
    val unavailableReplyAddress: String = "",
)

internal data class TextMessage(
    val id: Long,
    val body: String,
    val time: Long,
    val outgoing: Boolean,
    val status: String? = null,
    val unread: Boolean = false,
    val mms: Boolean = false,
    val downloadable: Boolean = false,
    val imageParts: List<Long> = emptyList(),
    val locked: Boolean = false,
)

private data class ChatDestination(val threadId: Long?, val composing: Boolean) {
    val showsThread get() = threadId != null || composing
}

private data class ChatSnapshot(
    val conversation: Conversation?,
    val messages: List<TextMessage>,
    val fields: ComposerFields?,
)

@Composable
internal fun Inbox(
    conversations: List<Conversation>,
    messages: List<TextMessage>,
    selected: Conversation?,
    composing: Boolean,
    onSelect: (Conversation) -> Unit,
    onCompose: () -> Unit,
    onBack: () -> Unit,
    onSend: (address: String, body: String, keyboardVisible: Boolean) -> Unit,
    sending: Boolean = false,
    error: String? = null,
    composerFields: ComposerFields? = null,
    onResumeKeyboard: (() -> Unit)? = null,
    pickRecipient: (() -> Unit)? = null,
    pickPhoto: (() -> Unit)? = null,
    searchField: TextFieldState? = null,
    loadOlderConversations: (() -> Unit)? = null,
    loadOlderMessages: (() -> Unit)? = null,
    downloadMms: ((Long) -> Unit)? = null,
    groupChoices: (suspend (Long) -> MmsGroupOptions?)? = null,
    chooseGroupNumber: ((Long, MmsGroupOptions) -> Unit)? = null,
    onDeleteConversation: (() -> Unit)? = null,
    onDeleteMessage: ((TextMessage) -> Unit)? = null,
    contactNames: ContactNames? = null,
    onSettings: (() -> Unit)? = null,
    contactPhotos: ContactNames? = null,
    groupPhotos: GroupPhotos? = null,
    groupPhotoRevision: Int = 0,
    onPickGroupPhoto: ((String) -> Unit)? = null,
    onRemoveGroupPhoto: ((String) -> Unit)? = null,
) {
    var searching by remember { mutableStateOf(false) }
    val localSearch = remember { TextFieldState() }
    val queryState = searchField ?: localSearch
    val query = queryState.text.toString()
    val destination = ChatDestination(selected?.id, composing)
    val inboxScroll = rememberLazyListState()
    val colours = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val density = LocalDensity.current
    val compact = LocalConfiguration.current.screenWidthDp.dp <=
        with(density) { type.bodyLarge.fontSize.toDp() * 20 }

    BackHandler(destination.showsThread || searching) {
        if (destination.showsThread) onBack() else {
            searching = false
            queryState.clearText()
        }
    }

    val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    AnimatedContent(
        targetState = destination,
        modifier = Modifier.fillMaxSize().background(colours.background).clipToBounds(),
        transitionSpec = {
            val returning = !targetState.showsThread
            val ease = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)
            val slide = tween<IntOffset>(320, easing = ease)
            val enter = slideInHorizontally(slide) { direction * if (returning) -it / 12 else it }
            val exit = slideOutHorizontally(slide) { direction * if (returning) it else -it / 12 }
            (enter togetherWith exit).using(null).apply {
                targetContentZIndex = if (returning) -1f else 1f
            }
        },
        label = "Conversation navigation",
    ) { screen ->
        val active = screen == destination
        val showingThread = screen.showsThread
        val current = ChatSnapshot(selected, messages, composerFields)
        var outgoing by remember { mutableStateOf(current) }
        // The departing thread keeps its own history while the next screen loads.
        if (active) SideEffect { outgoing = current }
        val (conversation, history, fields) = if (active) current else outgoing
        var headerHeight by remember { mutableIntStateOf(0) }
        var dockHeight by remember { mutableIntStateOf(0) }
        val haze = rememberHazeState()
        val input = remember(haze) {
            HazeInput.Sources(state = haze, retention = HazeSourceRetention.ClearWhenUnavailable)
        }

        Box(
            Modifier.fillMaxSize().background(colours.background)
                .then(if (active) Modifier else Modifier.clearAndSetSemantics {}),
        ) {
            Box(Modifier.fillMaxSize().hazeSource(haze)) {
                Atmosphere(Modifier.fillMaxSize())
                if (showingThread) {
                    Thread(
                        history,
                        Modifier.fillMaxSize().navigationBarsPadding().imePadding(),
                        maxOf(topInset + 90.dp, with(density) { headerHeight.toDp() } + 16.dp),
                        maxOf(96.dp, with(density) { dockHeight.toDp() } + 8.dp),
                        loadOlderMessages,
                        downloadMms,
                        groupChoices,
                        chooseGroupNumber,
                        onDeleteMessage?.takeIf { active },
                    )
                } else {
                    val filtered = remember(conversations, query) {
                        conversations.filter {
                            searchField != null || query.isBlank() || it.title.contains(query, ignoreCase = true) ||
                                it.address.contains(query, ignoreCase = true) || it.preview.contains(query, ignoreCase = true)
                        }
                    }
                    LazyColumn(
                        state = inboxScroll,
                        modifier = Modifier.fillMaxSize().navigationBarsPadding(),
                        contentPadding = PaddingValues(start = 21.dp, end = 21.dp, top = topInset + 77.dp, bottom = 100.dp),
                    ) {
                        item(key = "inbox-heading") {
                            Text(
                                "Messages",
                                style = type.displaySmall,
                                color = colours.onBackground,
                                modifier = Modifier.padding(start = 3.dp, bottom = 25.dp).semantics { heading() },
                            )
                        }
                        item {
                            Row(
                                Modifier.fillMaxWidth().padding(start = 7.dp, end = 7.dp, bottom = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(if (searching) "Search results" else "Conversations", color = colours.onSurfaceVariant, style = type.labelMedium)
                                Text(filtered.size.toString(), color = colours.onSurfaceVariant, style = type.labelMedium)
                            }
                        }
                        if (error != null) item {
                            Text(error, Modifier.padding(12.dp), color = colours.error, style = type.bodyMedium)
                        }
                        if (filtered.isEmpty() && error == null) item {
                            Text(
                                if (searching) "No matching conversations" else "No conversations yet",
                                color = colours.onBackground,
                                style = type.titleMedium,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                        items(filtered, key = { it.id }) { conversation ->
                            val title = conversation.displayTitle(contactNames)
                            ConversationRow(
                                conversation, title, compact,
                                conversation.avatarPhoto(contactPhotos, groupPhotos, groupPhotoRevision),
                            ) { if (active) onSelect(conversation) }
                            Spacer(Modifier.height(5.dp))
                        }
                        if (loadOlderConversations != null) item {
                            TextButton(onClick = loadOlderConversations, modifier = Modifier.fillMaxWidth()) {
                                Text("Load older conversations")
                            }
                        }
                    }
                }
            }

            Box(
                Modifier.fillMaxWidth().height(topInset + 120.dp).align(Alignment.TopCenter)
                    .background(Brush.verticalGradient(listOf(colours.background.copy(alpha = 0.96f), colours.background.copy(alpha = 0.82f), Color.Transparent))),
            )
            Column(
                Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding()
                    .padding(start = 24.dp, end = 24.dp, top = 17.dp)
                    .onSizeChanged { headerHeight = it.height },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (showingThread) {
                        GlassSurface(input, Modifier.size(49.dp), onClick = { if (active) onBack() }) { Glyph(Symbol.Back, "Back") }
                        Spacer(Modifier.width(13.dp))
                    } else {
                        GlassSurface(input, tint = colours.surface.copy(alpha = 0.35f)) {
                            Row(
                                Modifier.sizeIn(minHeight = 42.dp).padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Glyph(Symbol.Mark, null, colours.primary)
                                Spacer(Modifier.width(7.dp))
                                Text("Glissend", color = colours.onBackground, style = type.titleMedium)
                            }
                        }
                    }
                    if (showingThread) {
                        val displayTitle = conversation?.displayTitle(contactNames) ?: "New message"
                        if (conversation != null) {
                            val photo = conversation.avatarPhoto(contactPhotos, groupPhotos, groupPhotoRevision)
                            val group = groupPhotos?.key(conversation)
                            if (group != null) {
                                var menu by remember(group) { mutableStateOf(false) }
                                Box {
                                    GlassSurface(input, Modifier.size(48.dp).semantics {
                                        contentDescription = "Group photo options"
                                    }, onClick = if (active && onPickGroupPhoto != null) { { menu = true } } else null) {
                                        Avatar(conversation, displayTitle, photo, Modifier.size(36.dp))
                                    }
                                    GlassMenu(menu && active && onPickGroupPhoto != null, dismiss = { menu = false }) {
                                        DropdownMenuItem(
                                            text = { Text(if (photo == null) "Add group photo" else "Change group photo") },
                                            leadingIcon = { Glyph(Symbol.Photo, null) },
                                            onClick = { menu = false; onPickGroupPhoto?.invoke(group) },
                                        )
                                        if (photo != null && onRemoveGroupPhoto != null) DropdownMenuItem(
                                            text = { Text("Remove group photo", color = colours.error) },
                                            leadingIcon = { Glyph(Symbol.Delete, null, colours.error) },
                                            onClick = { menu = false; onRemoveGroupPhoto(group) },
                                        )
                                    }
                                }
                                Spacer(Modifier.width(9.dp))
                            } else if (photo != null) {
                                Avatar(conversation, displayTitle, photo, Modifier.size(36.dp))
                                Spacer(Modifier.width(11.dp))
                            }
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                displayTitle,
                                color = colours.onBackground,
                                style = type.headlineSmall,
                                maxLines = if (compact) 2 else 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.semantics { heading() },
                            )
                            if (conversation != null && conversation.title != displayTitle && ',' !in conversation.title) {
                                Text(
                                    conversation.title,
                                    color = colours.onSurfaceVariant,
                                    style = type.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (conversation != null && onDeleteConversation != null) {
                            Spacer(Modifier.width(9.dp))
                            GlassSurface(input, Modifier.size(49.dp), onClick = onDeleteConversation) {
                                Glyph(Symbol.Delete, "Delete conversation")
                            }
                        }
                    } else if (onSettings != null) {
                        Spacer(Modifier.weight(1f))
                        GlassSurface(input, Modifier.size(49.dp), onClick = onSettings) {
                            Glyph(Symbol.Settings, "Settings")
                        }
                    }
                }

            }

            if (conversation?.address != "") Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().imePadding()
                    .onSizeChanged { dockHeight = it.height }
                    .padding(horizontal = 21.dp, vertical = 12.dp),
            ) {
                GlassSurface(
                    input = input,
                    modifier = Modifier.fillMaxWidth(),
                    tint = colours.surface.copy(alpha = if (compact) 0.48f else 0.34f),
                    shape = RoundedCornerShape(29.dp),
                ) {
                    AnimatedContent(
                        targetState = when { showingThread -> 2; searching -> 1; else -> 0 },
                        transitionSpec = {
                            (fadeIn(tween(durationMillis = 145, delayMillis = 70)) togetherWith
                                fadeOut(tween(durationMillis = 85))).using(
                                SizeTransform(clip = false) { _, _ ->
                                    spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMedium)
                                },
                            )
                        },
                        contentAlignment = Alignment.BottomEnd,
                        label = "Composer",
                    ) { mode ->
                        when (mode) {
                            2 -> Composer(
                                conversation, fields, active, sending || !active, error, pickRecipient, pickPhoto,
                                compact, onResumeKeyboard?.takeIf { active }, onSend,
                            )
                            1 -> Row(
                                Modifier.fillMaxWidth().padding(start = 17.dp, end = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Glyph(Symbol.Search, null, colours.onSurface)
                                Field(
                                    queryState, "Search conversations",
                                    Modifier.weight(1f).padding(start = 10.dp), singleLine = true,
                                    placeholder = if (compact) "Search" else "Search conversations",
                                    placeholderColour = colours.onSurface,
                                )
                                Box(
                                    Modifier.size(48.dp).clip(CircleShape).clickable {
                                        queryState.clearText()
                                        searching = false
                                    },
                                    contentAlignment = Alignment.Center,
                                ) { Glyph(Symbol.Close, "Close search", colours.onBackground) }
                            }
                            else -> Row(
                                Modifier.fillMaxWidth().padding(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    (if (compact) Modifier.width(48.dp) else Modifier.weight(1f))
                                        .sizeIn(minHeight = 49.dp).clip(GlassPill).clickable { searching = true }
                                        .padding(horizontal = 13.dp),
                                    horizontalArrangement = if (compact) Arrangement.Center else Arrangement.Start,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Glyph(Symbol.Search, if (compact) "Search" else null, colours.onSurface)
                                    if (!compact) {
                                        Spacer(Modifier.width(10.dp))
                                        Text("Search", style = type.bodyLarge, color = colours.onSurface, maxLines = 1)
                                    }
                                }
                                GlassSurface(
                                    input,
                                    modifier = if (compact) Modifier.weight(1f) else Modifier,
                                    tint = colours.primary.copy(alpha = 0.22f),
                                    onClick = onCompose,
                                ) {
                                    Row(
                                        Modifier.padding(horizontal = if (compact) 10.dp else 15.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        if (!compact) {
                                            Glyph(Symbol.Compose, null, colours.primary)
                                            Spacer(Modifier.width(8.dp))
                                        }
                                        Text("New message", style = type.titleMedium, color = colours.onBackground)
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

@Composable
private fun Atmosphere(modifier: Modifier) {
    val colours = MaterialTheme.colorScheme
    val night = colours.background.red < 0.3f
    val top = if (night) Color(0xFF1B4670) else Color(0xFFB0CDE7)
    val lower = if (night) Color(0xFF15534F) else Color(0xFFB5E5DF)
    Box(modifier.drawWithCache {
        val upperGlow = Brush.radialGradient(
            listOf(top, Color.Transparent),
            Offset(size.width * 0.88f, size.height * 0.07f),
            size.width * 0.94f,
        )
        val lowerGlow = Brush.radialGradient(
            listOf(lower, Color.Transparent),
            Offset(size.width * 0.18f, size.height * 0.91f),
            size.width * 0.9f,
        )
        onDrawBehind {
            drawRect(upperGlow)
            drawRect(lowerGlow)
        }
    })
}

@Composable
private fun ConversationRow(conversation: Conversation, title: String, compact: Boolean, photo: Bitmap?, onClick: () -> Unit) {
    val colours = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
            .background(colours.surface.copy(alpha = if (conversation.unread) 0.64f else 0.27f))
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(conversation, title, photo, Modifier.size(48.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            val lines = if (compact) 2 else 1
            Text(title, color = colours.onBackground, style = type.titleMedium, maxLines = lines, overflow = TextOverflow.Ellipsis)
            Text(conversation.preview, color = colours.onSurfaceVariant, style = type.bodyMedium, maxLines = lines, overflow = TextOverflow.Ellipsis)
            if (compact) Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) { ConversationTime(conversation) }
        }
        if (!compact) {
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ConversationTime(conversation)
            }
        }
    }
}

@Composable
private fun Avatar(conversation: Conversation, title: String, photo: Bitmap?, modifier: Modifier) {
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
            val image = remember(photo) { photo.asImageBitmap() }
            Image(image, if (',' in conversation.address) "Group photo" else "Contact photo",
                Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            val ink = Color(0xFF13293B)
            if (conversation.address.isEmpty() || ',' in conversation.address) Glyph(Symbol.Contact, null, ink)
            else {
                val initials = remember(title) {
                    title.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1).uppercase() }
                }
                Text(initials, color = ink, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun Conversation.avatarPhoto(contacts: ContactNames?, groups: GroupPhotos?, revision: Int): Bitmap? {
    val address = address.ifEmpty { unavailableReplyAddress }
    val group = if (',' in address) remember(groups, id, address) { groups?.key(this) } else null
    if (group == null && (contacts == null || ',' in address)) return null
    return key(contacts, address, group, if (group != null) revision else 0) {
        val photo by produceState<Bitmap?>(null) {
            value = if (group != null) groups?.load(group) else contacts?.photo(address)
        }
        photo
    }
}

@Composable
private fun ConversationTime(conversation: Conversation) {
    val colours = MaterialTheme.colorScheme
    Text(timeLabel(conversation.time), color = colours.onSurfaceVariant, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    if (conversation.unread) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(colours.primary).semantics { contentDescription = "Unread" })
    }
}

@Composable
private fun Conversation.displayTitle(names: ContactNames?): String {
    if (names == null) return title
    return key(names, address, unavailableReplyAddress) {
        val label by produceState("") { value = names.title(this@displayTitle) }
        label.ifEmpty { title }
    }
}

private val TextMessage.threadKey: Long get() = if (mms) -id else id

@Composable
private fun Thread(
    messages: List<TextMessage>,
    modifier: Modifier,
    headerHeight: androidx.compose.ui.unit.Dp,
    footerHeight: androidx.compose.ui.unit.Dp,
    loadOlderMessages: (() -> Unit)?,
    downloadMms: ((Long) -> Unit)?,
    groupChoices: (suspend (Long) -> MmsGroupOptions?)?,
    chooseGroupNumber: ((Long, MmsGroupOptions) -> Unit)?,
    onDeleteMessage: ((TextMessage) -> Unit)?,
) {
    val colours = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val scroll = rememberLazyListState()
    val newestKey = messages.firstOrNull()?.threadKey
    var previousNewestKey by remember { mutableStateOf<Long?>(null) }
    SideEffect {
        // Override key anchoring on the next layout only when the reader is at the newest end.
        if (newestKey != null && newestKey != previousNewestKey &&
            !scroll.canScrollBackward && !scroll.isScrollInProgress
        ) {
            scroll.requestScrollToItem(0)
        }
        previousNewestKey = newestKey
    }
    LazyColumn(
        modifier,
        state = scroll,
        reverseLayout = true,
        contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = headerHeight, bottom = footerHeight),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        itemsIndexed(messages, key = { _, message -> message.threadKey }) { index, message ->
            // The provider orders messages newest first. Keep the label below the last bubble in each minute.
            val later = messages.getOrNull(index - 1)
            val showTime = later == null ||
                message.time / DateUtils.MINUTE_IN_MILLIS != later.time / DateUtils.MINUTE_IN_MILLIS
            Row(
                Modifier.fillMaxWidth().semantics { isTraversalGroup = true },
                horizontalArrangement = if (message.outgoing) Arrangement.End else Arrangement.Start,
            ) {
                if (message.outgoing && !message.locked && onDeleteMessage != null) {
                    MessageOptions { onDeleteMessage(message) }
                }
                Column(
                    Modifier.weight(1f, fill = false),
                    horizontalAlignment = if (message.outgoing) Alignment.End else Alignment.Start,
                ) {
                    val shape = if (message.outgoing) RoundedCornerShape(20.dp, 20.dp, 5.dp, 20.dp)
                    else RoundedCornerShape(20.dp, 20.dp, 20.dp, 5.dp)
                    SelectionContainer {
                        Text(
                            message.body,
                            Modifier.widthIn(max = 305.dp).clip(shape)
                                .background(if (message.outgoing) colours.primary else colours.surface)
                                .padding(horizontal = 15.dp, vertical = 10.dp),
                            color = if (message.outgoing) colours.onPrimary else colours.onSurface,
                            style = type.bodyLarge,
                        )
                    }
                    if (message.imageParts.isNotEmpty()) MmsImages(message.imageParts)
                    if (message.downloadable && downloadMms != null) {
                        TextButton(onClick = { downloadMms(message.id) }) { Text("Download MMS") }
                    }
                    if (message.mms && !message.downloadable && !message.outgoing &&
                        groupChoices != null && chooseGroupNumber != null
                    ) {
                        val choices by produceState<MmsGroupOptions?>(null, message.id, groupChoices) {
                            value = groupChoices(message.id)
                        }
                        choices?.let { options ->
                            TextButton(onClick = { chooseGroupNumber(message.id, options) }) { Text("Set up group replies") }
                        }
                    }
                    val status = when {
                        index == 0 -> message.status
                        message.status == "Sent" -> null
                        message.status == "MMS · Sent" -> "MMS"
                        else -> message.status
                    }
                    val label = if (showTime) {
                        val time = timeLabel(message.time)
                        status?.let { "$time · $it" } ?: time
                    } else status
                    if (label != null) {
                        Text(
                            label,
                            Modifier.padding(horizontal = 4.dp, vertical = 3.dp),
                            color = colours.onSurfaceVariant,
                            style = type.labelMedium,
                        )
                    }
                }
                if (!message.outgoing && !message.locked && onDeleteMessage != null) {
                    MessageOptions { onDeleteMessage(message) }
                }
            }
        }
        if (loadOlderMessages != null) item {
            TextButton(onClick = loadOlderMessages, modifier = Modifier.fillMaxWidth()) {
                Text("Load older messages")
            }
        }
    }
}

@Composable
private fun MessageOptions(onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val colours = MaterialTheme.colorScheme
    Box {
        IconButton(onClick = { menu = true }) {
            Glyph(Symbol.More, "Message options", colours.onSurfaceVariant)
        }
        GlassMenu(expanded = menu, dismiss = { menu = false }) {
            DropdownMenuItem(
                text = { Text("Delete message", color = colours.error) },
                leadingIcon = { Glyph(Symbol.Delete, null, colours.error) },
                onClick = { menu = false; onDelete() },
            )
        }
    }
}

@Composable
private fun timeLabel(milliseconds: Long): String {
    val now = System.currentTimeMillis()
    return if (now - milliseconds in 0 until DateUtils.MINUTE_IN_MILLIS) "Just now"
    else DateUtils.getRelativeTimeSpanString(milliseconds, now, DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()
}
