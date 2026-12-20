package dev.glissend.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Bitmap
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeSourceRetention
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import dev.glissend.sms.ChatWallpaper
import dev.glissend.sms.ContactDirectoryEntry
import dev.glissend.sms.ContactNames
import dev.glissend.sms.GroupPhotos
import dev.glissend.sms.MessageReaction
import dev.glissend.sms.MmsGroupOptions
import dev.glissend.sms.SharedAttachment
import dev.glissend.sms.SharedLink
import dev.glissend.sms.dialablePhoneNumber
import dev.glissend.sms.pinKey
import dev.glissend.sms.resolveThreadReactions
import kotlinx.coroutines.delay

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
    val senderAddress: String? = null,
    val captionlessMedia: Boolean = false,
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
    onReact: ((TextMessage, String, Boolean) -> Unit)? = null,
    contactNames: ContactNames? = null,
    contactPhotos: ContactNames? = null,
    groupPhotos: GroupPhotos? = null,
    groupPhotoRevision: Int = 0,
    onPickGroupPhoto: ((String) -> Unit)? = null,
    onRemoveGroupPhoto: ((String) -> Unit)? = null,
    directoryContacts: List<ContactDirectoryEntry> = emptyList(),
    contactsPermissionGranted: Boolean = true,
    onRequestContactsPermission: (() -> Unit)? = null,
    onOpenContact: ((ContactDirectoryEntry) -> Unit)? = null,
    wallpaperAccent: Boolean = false,
    onWallpaperAccentChange: ((Boolean) -> Unit)? = null,
    glassAppearance: GlassAppearance = GlassAppearance.Liquid,
    onGlassAppearanceChange: ((GlassAppearance) -> Unit)? = null,
    profileError: String? = null,
    conversationsLoading: Boolean = false,
    hideContactNames: Boolean = false,
    onChangeHideContactNames: ((Boolean) -> Unit)? = null,
    hideContactPhotos: Boolean = false,
    onChangeHideContactPhotos: ((Boolean) -> Unit)? = null,
    contactsDenied: Boolean = false,
    onCall: ((String) -> Unit)? = null,
    onEditContact: ((String) -> Unit)? = null,
    groupNameProvider: ((Conversation) -> String?)? = null,
    onRenameGroup: ((Conversation, String?) -> Unit)? = null,
    pinnedKeys: Set<String> = emptySet(),
    pinnedMessages: List<TextMessage> = emptyList(),
    onTogglePin: ((TextMessage) -> Unit)? = null,
    sharedLinks: List<SharedLink> = emptyList(),
    sharedAttachments: List<SharedAttachment> = emptyList(),
    onOpenLink: ((String) -> Unit)? = null,
    chatWallpaper: ChatWallpaper = ChatWallpaper.Default,
    chatWallpaperPhoto: Bitmap? = null,
    onSelectWallpaperPreset: ((String?) -> Unit)? = null,
    onPickWallpaperPhoto: (() -> Unit)? = null,
    onClearWallpaper: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    var activeTab by remember { mutableStateOf(DockTab.Conversations) }
    var searching by remember { mutableStateOf(false) }
    var profileOpen by remember(selected?.id) { mutableStateOf(false) }
    var viewerRequest by remember { mutableStateOf<ViewerMediaRequest?>(null) }
    var lastViewerRequest by remember { mutableStateOf<ViewerMediaRequest?>(null) }
    if (viewerRequest != null) SideEffect { lastViewerRequest = viewerRequest }
    var actionMessage by remember(selected?.id) { mutableStateOf<TextMessage?>(null) }
    var lastActionMessage by remember(selected?.id) { mutableStateOf<TextMessage?>(null) }
    if (actionMessage != null) SideEffect { lastActionMessage = actionMessage }
    var callMenuOpen by remember(selected?.id) { mutableStateOf(false) }
    var jumpPinKey by remember(selected?.id) { mutableStateOf<String?>(null) }
    var highlightedPinKey by remember(selected?.id) { mutableStateOf<String?>(null) }

    val localSearch = remember { TextFieldState() }
    val queryState = searchField ?: localSearch
    val query = queryState.text.toString()
    val destination = ChatDestination(selected?.id, composing)
    val inboxScroll = rememberLazyListState()
    val contactsScroll = rememberLazyListState()
    val settingsScroll = rememberLazyListState()
    val colours = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val density = LocalDensity.current
    val compact = LocalConfiguration.current.screenWidthDp.dp <=
        with(density) { type.bodyLarge.fontSize.toDp() * 20 }

    LaunchedEffect(highlightedPinKey) {
        if (highlightedPinKey != null) {
            delay(1800)
            highlightedPinKey = null
        }
    }

    BackHandler(
        viewerRequest != null || actionMessage != null || profileOpen ||
            destination.showsThread || searching || activeTab != DockTab.Conversations,
    ) {
        when {
            viewerRequest != null -> viewerRequest = null
            actionMessage != null -> actionMessage = null
            profileOpen -> profileOpen = false
            destination.showsThread -> onBack()
            searching -> {
                searching = false
                queryState.clearText()
            }
            activeTab != DockTab.Conversations -> activeTab = DockTab.Conversations
        }
    }

    val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    Box(Modifier.fillMaxSize().background(colours.background)) {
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
            if (active) SideEffect { outgoing = current }
            val (conversation, history, fields) = if (active) current else outgoing
            val resolvedThread = remember(history) { resolveThreadReactions(history) }
            var headerHeight by remember { mutableIntStateOf(0) }
            var dockHeight by remember { mutableIntStateOf(0) }
            val haze = rememberHazeState()
            val input = remember(haze) {
                HazeInput.Sources(state = haze, retention = HazeSourceRetention.ClearWhenUnavailable)
            }
            val threadScroll = remember(conversation?.id) { LazyListState() }
            val topScrimRampPx = with(density) { 44.dp.toPx() }
            val rawTopScrim by remember(showingThread, activeTab, threadScroll, inboxScroll, contactsScroll, settingsScroll, topScrimRampPx) {
                derivedStateOf {
                    if (showingThread) {
                        val crossesHeader = threadScroll.layoutInfo.let { info ->
                            info.visibleItemsInfo.lastOrNull()?.let {
                                it.offset + it.size > info.viewportEndOffset - info.afterContentPadding
                            } == true
                        }
                        if (threadScroll.canScrollForward || crossesHeader) 1f else 0f
                    } else {
                        val state = when (activeTab) {
                            DockTab.Conversations -> inboxScroll
                            DockTab.Contacts -> contactsScroll
                            DockTab.Settings -> settingsScroll
                        }
                        if (state.firstVisibleItemIndex > 0) 1f
                        else (state.firstVisibleItemScrollOffset / topScrimRampPx).coerceIn(0f, 1f)
                    }
                }
            }
            val topScrimAlpha by animateFloatAsState(
                targetValue = rawTopScrim,
                animationSpec = tween(160),
                label = "Top scrim alpha",
            )

            Box(
                Modifier.fillMaxSize().background(colours.background),
            ) {
                Box(
                    Modifier.fillMaxSize()
                        .then(if (active && !profileOpen && viewerRequest == null && actionMessage == null) Modifier else Modifier.clearAndSetSemantics {}),
                ) {
                    Box(Modifier.fillMaxSize().hazeSource(haze)) {
                    Atmosphere(Modifier.fillMaxSize())
                    if (showingThread) {
                        if (conversation != null && chatWallpaper !is ChatWallpaper.Default) {
                            ChatWallpaperBackdrop(chatWallpaper, chatWallpaperPhoto, Modifier.fillMaxSize())
                        }
                        Thread(
                            input = input,
                            scroll = threadScroll,
                            messages = resolvedThread.visibleMessages,
                            reactionsByKey = resolvedThread.reactionsByMessageKey,
                            pinnedKeys = pinnedKeys,
                            highlightedPinKey = highlightedPinKey,
                            jumpToPinKey = jumpPinKey,
                            onJumpConsumed = { jumpPinKey = null },
                            modifier = Modifier.fillMaxSize().navigationBarsPadding().imePadding(),
                            headerHeight = maxOf(topInset + 90.dp, with(density) { headerHeight.toDp() } + 16.dp),
                            footerHeight = maxOf(96.dp, with(density) { dockHeight.toDp() } + 8.dp),
                            loadOlderMessages = loadOlderMessages,
                            downloadMms = downloadMms,
                            groupChoices = groupChoices,
                            chooseGroupNumber = chooseGroupNumber,
                            canToggleReaction = onReact != null && conversation != null && conversation.address.isNotEmpty(),
                            onToggleReaction = { msg, emoji ->
                                val alreadyMine = resolvedThread.reactionsByMessageKey[msg.threadKey]
                                    ?.any { it.outgoing && it.emoji == emoji } == true
                                onReact?.invoke(msg, emoji, alreadyMine)
                            },
                            onOpenViewer = { partIds, index, caption ->
                                viewerRequest = ViewerMediaRequest(partIds, index, caption)
                            },
                            onLongPressMessage = { message ->
                                if (active) actionMessage = message
                            },
                        )
                    } else {
                        AnimatedContent(
                            targetState = activeTab,
                            transitionSpec = {
                                val forward = targetState.ordinal > initialState.ordinal
                                (fadeIn(tween(200)) + slideInHorizontally(tween(260, easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f))) {
                                    direction * if (forward) it / 8 else -it / 8
                                }).togetherWith(
                                    fadeOut(tween(140)) + slideOutHorizontally(tween(220)) {
                                        direction * if (forward) -it / 8 else it / 8
                                    },
                                )
                            },
                            label = "Dock tab switch",
                        ) { tab ->
                            when (tab) {
                                DockTab.Conversations -> {
                                    val filtered = remember(conversations, query) {
                                        conversations.filter {
                                            searchField != null || query.isBlank() || it.title.contains(query, ignoreCase = true) ||
                                                it.address.contains(query, ignoreCase = true) || it.preview.contains(query, ignoreCase = true)
                                        }
                                    }
                                    LazyColumn(
                                        state = inboxScroll,
                                        modifier = Modifier.fillMaxSize().navigationBarsPadding(),
                                        contentPadding = PaddingValues(start = 21.dp, end = 21.dp, top = topInset + 77.dp, bottom = 112.dp),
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
                                                Text(
                                                    if (searching) "Search results" else "Conversations",
                                                    color = colours.onSurfaceVariant,
                                                    style = type.labelMedium,
                                                )
                                                Text(filtered.size.toString(), color = colours.onSurfaceVariant, style = type.labelMedium)
                                            }
                                        }
                                        if (error != null) item {
                                            Text(error, Modifier.padding(12.dp), color = colours.error, style = type.bodyMedium)
                                        }
                                        if (!conversationsLoading && filtered.isEmpty() && error == null) item {
                                            Text(
                                                if (searching) "No matching conversations" else "No conversations yet",
                                                color = colours.onBackground,
                                                style = type.titleMedium,
                                                modifier = Modifier.padding(12.dp),
                                            )
                                        }
                                        items(filtered, key = { it.id }) { conversation ->
                                            val title = conversation.displayTitle(contactNames, groupNameProvider)
                                            Column(
                                                Modifier.animateItem(
                                                    fadeInSpec = null,
                                                    fadeOutSpec = null,
                                                    placementSpec = spring(
                                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                                        stiffness = Spring.StiffnessMedium,
                                                    ),
                                                ),
                                            ) {
                                                ConversationRow(
                                                    conversation, title, compact,
                                                    conversation.avatarPhoto(contactPhotos, groupPhotos, groupPhotoRevision),
                                                ) { if (active) onSelect(conversation) }
                                                Spacer(Modifier.height(5.dp))
                                            }
                                        }
                                        if (loadOlderConversations != null) item {
                                            TextButton(onClick = loadOlderConversations, modifier = Modifier.fillMaxWidth()) {
                                                Text("Load older conversations")
                                            }
                                        }
                                    }
                                }
                                DockTab.Contacts -> {
                                    ContactsTab(
                                        contacts = directoryContacts,
                                        contactPhotos = contactPhotos,
                                        hasPermission = contactsPermissionGranted,
                                        query = query,
                                        searching = searching,
                                        topPadding = topInset + 77.dp,
                                        compact = compact,
                                        onRequestPermission = { onRequestContactsPermission?.invoke() },
                                        onOpenContact = { entry -> if (active) onOpenContact?.invoke(entry) },
                                        listState = contactsScroll,
                                    )
                                }
                                DockTab.Settings -> {
                                    SettingsTab(
                                        wallpaperAccent = wallpaperAccent,
                                        onWallpaperAccentChange = { onWallpaperAccentChange?.invoke(it) },
                                        glassAppearance = glassAppearance,
                                        onGlassAppearanceChange = { onGlassAppearanceChange?.invoke(it) },
                                        hideContactNames = hideContactNames,
                                        changeHideContactNames = { onChangeHideContactNames?.invoke(it) },
                                        hideContactPhotos = hideContactPhotos,
                                        changeHideContactPhotos = { onChangeHideContactPhotos?.invoke(it) },
                                        contactsPermissionGranted = contactsPermissionGranted,
                                        onRequestContactsPermission = { onRequestContactsPermission?.invoke() },
                                        contactsDenied = contactsDenied,
                                        onOpenLink = { url -> onOpenLink?.invoke(url) },
                                        topPadding = topInset + 77.dp,
                                        listState = settingsScroll,
                                    )
                                }
                            }
                        }
                    }
                    // Soft top scroll-edge gradient inside hazeSource, shown only when content scrolls under header
                    if (topScrimAlpha > 0.005f) {
                        Box(
                            Modifier.fillMaxWidth().height(topInset + 138.dp).align(Alignment.TopCenter)
                                .background(
                                    Brush.verticalGradient(
                                        0.0f to colours.background.copy(alpha = (if (showingThread && chatWallpaper !is ChatWallpaper.Default) 0.86f else 1.0f) * topScrimAlpha),
                                        0.48f to colours.background.copy(alpha = (if (showingThread && chatWallpaper !is ChatWallpaper.Default) 0.64f else 1.0f) * topScrimAlpha),
                                        0.70f to colours.background.copy(alpha = (if (showingThread && chatWallpaper !is ChatWallpaper.Default) 0.36f else 0.90f) * topScrimAlpha),
                                        0.88f to colours.background.copy(alpha = (if (showingThread && chatWallpaper !is ChatWallpaper.Default) 0.12f else 0.42f) * topScrimAlpha),
                                        1.0f to Color.Transparent,
                                    ),
                                ),
                        )
                    }
                    if (!showingThread) {
                        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                            Box(
                                Modifier.fillMaxWidth().height(if (searching) 124.dp else 114.dp)
                                    .background(
                                        if (searching) {
                                            Brush.verticalGradient(
                                                0.0f to Color.Transparent,
                                                0.34f to colours.background.copy(alpha = 0.72f),
                                                0.66f to colours.background.copy(alpha = 0.98f),
                                                1.0f to colours.background,
                                            )
                                        } else {
                                            Brush.verticalGradient(
                                                0.0f to Color.Transparent,
                                                0.45f to colours.background.copy(alpha = 0.34f),
                                                0.82f to colours.background.copy(alpha = 0.80f),
                                                1.0f to colours.background.copy(alpha = 0.95f),
                                            )
                                        },
                                    ),
                            )
                            Box(
                                Modifier.fillMaxWidth()
                                    .background(colours.background)
                                    .navigationBarsPadding()
                                    .imePadding(),
                            )
                        }
                    }
                }

                // Floating top bar
                Column(
                    Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding()
                        .padding(start = 24.dp, end = 24.dp, top = 17.dp)
                        .onSizeChanged { headerHeight = it.height },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 49.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (showingThread) {
                            GlassSurface(input, Modifier.size(49.dp), onClick = { if (active) onBack() }) {
                                Glyph(Symbol.Back, "Back")
                            }
                            Spacer(Modifier.width(12.dp))
                            val displayTitle = conversation?.displayTitle(contactNames, groupNameProvider) ?: "New message"
                            val isSingle = conversation != null && ',' !in conversation.address
                            val dialNumber = if (isSingle) dialablePhoneNumber(conversation.address) else null

                            Row(
                                Modifier.weight(1f)
                                    .clip(GlassPill)
                                    .then(
                                        if (conversation != null) {
                                            Modifier.clickable(role = Role.Button) {
                                                if (active) profileOpen = true
                                            }.semantics { contentDescription = "Conversation details" }
                                        } else Modifier,
                                    )
                                    .padding(horizontal = 4.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (conversation != null) {
                                    val photo = conversation.avatarPhoto(contactPhotos, groupPhotos, groupPhotoRevision)
                                    Avatar(conversation, displayTitle, photo, Modifier.size(38.dp))
                                    Spacer(Modifier.width(10.dp))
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
                            }

                            if (conversation != null && dialNumber != null && onCall != null) {
                                Spacer(Modifier.width(9.dp))
                                Box {
                                    GlassSurface(input, Modifier.size(49.dp), onClick = { if (active) callMenuOpen = true }) {
                                        Glyph(Symbol.Call, "Call")
                                    }
                                    GlassMenu(expanded = callMenuOpen && active, dismiss = { callMenuOpen = false }) {
                                        DropdownMenuItem(
                                            text = { Text("Call $dialNumber") },
                                            leadingIcon = { Glyph(Symbol.Call, null, colours.primary) },
                                            onClick = {
                                                callMenuOpen = false
                                                onCall(dialNumber)
                                            },
                                        )
                                    }
                                }
                            }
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
                            Spacer(Modifier.weight(1f))
                            AnimatedVisibility(
                                visible = activeTab != DockTab.Settings,
                                enter = fadeIn(tween(180)) + scaleIn(
                                    initialScale = 0.80f,
                                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
                                ),
                                exit = fadeOut(tween(130)) + scaleOut(targetScale = 0.80f),
                            ) {
                                GlassSurface(
                                    input,
                                    Modifier.size(49.dp),
                                    tint = colours.primary.copy(alpha = 0.28f),
                                    onClick = { if (active) onCompose() },
                                ) {
                                    Glyph(Symbol.Compose, "New message", colours.onBackground)
                                }
                            }
                        }
                    }
                }

                // Bottom floating chrome: Composer in thread, Refractive Liquid Dock on main tabs
                if (showingThread) {
                    if (conversation?.address != "") Box(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().imePadding()
                            .onSizeChanged { dockHeight = it.height }
                            .padding(horizontal = 21.dp, vertical = 12.dp),
                    ) {
                        GlassSurface(
                            input = input,
                            modifier = Modifier.fillMaxWidth(),
                            tint = colours.surface.copy(alpha = if (compact) 0.56f else 0.42f),
                            shape = RoundedCornerShape(29.dp),
                        ) {
                            Composer(
                                conversation, fields, active, sending || !active, error, pickRecipient, pickPhoto,
                                compact, onResumeKeyboard?.takeIf { active }, onSend,
                            )
                        }
                    }
                } else {
                    Box(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().imePadding()
                            .onSizeChanged { dockHeight = it.height }
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                    ) {
                        LiquidDock(
                            input = input,
                            activeTab = activeTab,
                            searching = searching,
                            queryState = queryState,
                            compact = compact,
                            active = active,
                            onSelectTab = { tab ->
                                if (searching) {
                                    searching = false
                                    queryState.clearText()
                                }
                                activeTab = tab
                            },
                            onStartSearch = {
                                if (activeTab == DockTab.Settings) activeTab = DockTab.Conversations
                                searching = true
                            },
                            onCloseSearch = {
                                searching = false
                                queryState.clearText()
                            },
                        )
                    }
                }

                }

                // Long-press Liquid Glass Reaction & Action Overlay with choreographed enter/exit
                val overlayTarget = actionMessage ?: lastActionMessage
                AnimatedVisibility(
                    visible = actionMessage != null && active && showingThread,
                    enter = fadeIn(tween(160)),
                    exit = fadeOut(tween(170)),
                ) {
                    if (overlayTarget != null) {
                        val reactions = resolvedThread.reactionsByMessageKey[overlayTarget.threadKey].orEmpty()
                        val isPinned = overlayTarget.pinKey() in pinnedKeys
                        val canReact = onReact != null && conversation != null && conversation.address.isNotEmpty() && !overlayTarget.downloadable
                        val canCopy = !(overlayTarget.captionlessMedia && overlayTarget.imageParts.isNotEmpty()) && overlayTarget.body.isNotBlank()
                        val canDelete = !overlayTarget.locked && onDeleteMessage != null
                        MessageActionOverlay(
                            input = input,
                            visible = actionMessage != null,
                            message = overlayTarget,
                            reactions = reactions,
                            isPinned = isPinned,
                            canReact = canReact,
                            canCopy = canCopy,
                            canDelete = canDelete,
                            onReact = { emoji ->
                                val alreadyMine = reactions.any { it.outgoing && it.emoji == emoji }
                                onReact?.invoke(overlayTarget, emoji, alreadyMine)
                            },
                            onTogglePin = { onTogglePin?.invoke(overlayTarget) },
                            onCopy = {
                                val clipboard = context.getSystemService(ClipboardManager::class.java)
                                clipboard?.setPrimaryClip(ClipData.newPlainText("Message", overlayTarget.body))
                            },
                            onDelete = { onDeleteMessage?.invoke(overlayTarget) },
                            onDismiss = { actionMessage = null },
                        )
                    }
                }
            }
        }

        // Conversation Profile slide-over screen
        val activeConv = selected
        AnimatedVisibility(
            visible = profileOpen && activeConv != null,
            enter = slideInHorizontally(tween(300, easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f))) { direction * it } + fadeIn(tween(180)),
            exit = slideOutHorizontally(tween(260, easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f))) { direction * it } + fadeOut(tween(160)),
        ) {
            if (activeConv != null) {
                val displayTitle = activeConv.displayTitle(contactNames, groupNameProvider)
                val photo = activeConv.avatarPhoto(contactPhotos, groupPhotos, groupPhotoRevision)
                val isGroup = ',' in activeConv.address
                val gKey = remember(groupPhotos, activeConv) { groupPhotos?.key(activeConv) }
                ConversationProfile(
                    conversation = activeConv,
                    displayTitle = displayTitle,
                    photo = photo,
                    isGroup = isGroup,
                    groupKey = gKey,
                    localGroupName = groupNameProvider?.invoke(activeConv),
                    links = sharedLinks,
                    attachments = sharedAttachments,
                    pinnedMessages = pinnedMessages,
                    wallpaper = chatWallpaper,
                    wallpaperPhoto = chatWallpaperPhoto,
                    onBack = { profileOpen = false },
                    onRenameGroup = onRenameGroup?.let { rename -> { newName -> rename(activeConv, newName) } },
                    onEditContact = onEditContact,
                    onPickGroupPhoto = onPickGroupPhoto,
                    onRemoveGroupPhoto = onRemoveGroupPhoto,
                    onCall = onCall,
                    onDeleteConversation = onDeleteConversation?.let { del ->
                        {
                            profileOpen = false
                            del()
                        }
                    },
                    onOpenLink = { url -> onOpenLink?.invoke(url) },
                    onOpenAttachment = { all, idx ->
                        viewerRequest = ViewerMediaRequest(all.map { it.partId }, idx, all.getOrNull(idx)?.caption)
                    },
                    onJumpToPinned = { msg ->
                        val pk = msg.pinKey()
                        profileOpen = false
                        jumpPinKey = pk
                        highlightedPinKey = pk
                    },
                    onUnpin = { msg -> onTogglePin?.invoke(msg) },
                    onSelectWallpaperPreset = { presetId -> onSelectWallpaperPreset?.invoke(presetId) },
                    onPickWallpaperPhoto = { onPickWallpaperPhoto?.invoke() },
                    onClearWallpaper = { onClearWallpaper?.invoke() },
                    profileError = profileError,
                )
            }
        }

        // Edge-to-edge full-screen immersive image viewer
        val activeViewer = viewerRequest ?: lastViewerRequest
        AnimatedVisibility(
            visible = viewerRequest != null,
            enter = fadeIn(tween(200)) + scaleIn(initialScale = 0.92f, animationSpec = spring(dampingRatio = 0.78f, stiffness = 400f)),
            exit = fadeOut(tween(170)) + scaleOut(targetScale = 0.92f),
        ) {
            if (activeViewer != null) {
                FullScreenImageViewer(
                    request = activeViewer,
                    onDismiss = { viewerRequest = null },
                )
            }
        }
    }
}

@Composable
internal fun Atmosphere(modifier: Modifier) {
    val colours = MaterialTheme.colorScheme
    val wallpaperTheme = LocalWallpaperTheme.current
    val night = colours.background.red < 0.35f
    val top = if (wallpaperTheme) {
        lerp(colours.background, colours.primaryContainer, if (night) 0.52f else 0.72f)
    } else {
        if (night) Color(0xFF1B4670) else Color(0xFFB0CDE7)
    }
    val lower = if (wallpaperTheme) {
        lerp(colours.background, colours.tertiaryContainer, if (night) 0.45f else 0.65f)
    } else {
        if (night) Color(0xFF15534F) else Color(0xFFB5E5DF)
    }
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
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.975f else 1f,
        animationSpec = spring(dampingRatio = 0.74f, stiffness = 460f),
        label = "Conversation row press",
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
            .background(colours.surface.copy(alpha = if (conversation.unread) 0.68f else 0.32f))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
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
            Image(
                image,
                if (',' in conversation.address) "Group photo" else "Contact photo",
                Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.High,
            )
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
private fun Conversation.displayTitle(
    names: ContactNames?,
    groupNames: ((Conversation) -> String?)?,
): String {
    if (',' in address) {
        val local = groupNames?.invoke(this)
        if (!local.isNullOrBlank()) return local
    }
    if (names == null) return title
    return key(names, address, unavailableReplyAddress) {
        val label by produceState("") { value = names.title(this@displayTitle) }
        label.ifEmpty { title }
    }
}

private val TextMessage.threadKey: Long get() = if (mms) -id else id

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Thread(
    input: HazeInput,
    scroll: LazyListState,
    messages: List<TextMessage>,
    reactionsByKey: Map<Long, List<MessageReaction>>,
    pinnedKeys: Set<String>,
    highlightedPinKey: String?,
    jumpToPinKey: String?,
    onJumpConsumed: () -> Unit,
    modifier: Modifier,
    headerHeight: androidx.compose.ui.unit.Dp,
    footerHeight: androidx.compose.ui.unit.Dp,
    loadOlderMessages: (() -> Unit)?,
    downloadMms: ((Long) -> Unit)?,
    groupChoices: (suspend (Long) -> MmsGroupOptions?)?,
    chooseGroupNumber: ((Long, MmsGroupOptions) -> Unit)?,
    canToggleReaction: Boolean,
    onToggleReaction: (TextMessage, String) -> Unit,
    onOpenViewer: (List<Long>, Int, String?) -> Unit,
    onLongPressMessage: (TextMessage) -> Unit,
) {
    val colours = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val haptic = LocalHapticFeedback.current
    val newestKey = messages.firstOrNull()?.threadKey
    var previousNewestKey by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(jumpToPinKey, messages) {
        val target = jumpToPinKey ?: return@LaunchedEffect
        val index = messages.indexOfFirst { it.pinKey() == target }
        if (index >= 0) {
            scroll.animateScrollToItem(index)
            onJumpConsumed()
        }
    }

    SideEffect {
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
            val later = messages.getOrNull(index - 1)
            val showTime = later == null ||
                message.time / DateUtils.MINUTE_IN_MILLIS != later.time / DateUtils.MINUTE_IN_MILLIS
            val reactions = reactionsByKey[message.threadKey].orEmpty()
            val pk = message.pinKey()
            val isPinned = pk in pinnedKeys
            val isHighlighted = pk == highlightedPinKey
            val bubbleShape = if (message.outgoing) RoundedCornerShape(20.dp, 20.dp, 5.dp, 20.dp)
            else RoundedCornerShape(20.dp, 20.dp, 20.dp, 5.dp)

            Row(
                Modifier.fillMaxWidth().animateItem(fadeInSpec = null, fadeOutSpec = null).semantics { isTraversalGroup = true },
                horizontalArrangement = if (message.outgoing) Arrangement.End else Arrangement.Start,
            ) {
                Column(
                    Modifier.weight(1f, fill = false),
                    horizontalAlignment = if (message.outgoing) Alignment.End else Alignment.Start,
                ) {
                    Box(contentAlignment = Alignment.TopEnd) {
                        Column(
                            horizontalAlignment = if (message.outgoing) Alignment.End else Alignment.Start,
                            modifier = Modifier.padding(top = if (reactions.isNotEmpty()) 26.dp else 0.dp),
                        ) {
                            if (message.imageParts.isNotEmpty()) {
                                MmsImages(
                                    parts = message.imageParts,
                                    onOpenViewer = { idx ->
                                        val caption = if (message.captionlessMedia) null else message.body
                                        onOpenViewer(message.imageParts, idx, caption)
                                    },
                                    onLongPress = { onLongPressMessage(message) },
                                )
                                if (!message.captionlessMedia && message.body.isNotBlank()) {
                                    Spacer(Modifier.height(5.dp))
                                }
                            }
                            if (!message.captionlessMedia || message.imageParts.isEmpty()) {
                                val bubbleInteraction = remember { MutableInteractionSource() }
                                val bubblePressed by bubbleInteraction.collectIsPressedAsState()
                                val bubbleScale by animateFloatAsState(
                                    targetValue = if (bubblePressed) 0.95f else 1f,
                                    animationSpec = spring(dampingRatio = 0.68f, stiffness = 460f),
                                    label = "Bubble hold scale",
                                )
                                Text(
                                    message.body,
                                    Modifier.widthIn(max = 305.dp)
                                        .then(
                                            if (bubbleScale != 1f) Modifier.graphicsLayer {
                                                scaleX = bubbleScale
                                                scaleY = bubbleScale
                                            } else Modifier,
                                        )
                                        .clip(bubbleShape)
                                        .background(if (message.outgoing) colours.primary else colours.surface)
                                        .then(
                                            if (isHighlighted) Modifier.border(2.dp, colours.tertiary, bubbleShape)
                                            else Modifier,
                                        )
                                        .combinedClickable(
                                            interactionSource = bubbleInteraction,
                                            indication = null,
                                            onClick = {},
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                onLongPressMessage(message)
                                            },
                                        )
                                        .padding(horizontal = 15.dp, vertical = 10.dp),
                                    color = if (message.outgoing) colours.onPrimary else colours.onSurface,
                                    style = type.bodyLarge,
                                )
                            }
                        }
                        if (reactions.isNotEmpty()) {
                            ReactionBadges(
                                input = input,
                                reactions = reactions,
                                outgoing = message.outgoing,
                                canToggle = canToggleReaction,
                                onToggle = { emoji -> onToggleReaction(message, emoji) },
                                modifier = Modifier
                                    .align(if (message.outgoing) Alignment.TopStart else Alignment.TopEnd)
                                    .offset(x = if (message.outgoing) (-2).dp else 2.dp, y = (-6).dp),
                            )
                        }
                    }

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
                    if (label != null || isPinned) {
                        Row(
                            Modifier.padding(horizontal = 4.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            AnimatedVisibility(
                                visible = isPinned,
                                enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.5f),
                                exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.5f),
                            ) {
                                Glyph(Symbol.Pin, "Pinned", colours.primary, size = 12.dp)
                            }
                            if (label != null) {
                                Text(
                                    label,
                                    color = colours.onSurfaceVariant,
                                    style = type.labelMedium,
                                )
                            }
                        }
                    }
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
private fun timeLabel(milliseconds: Long): String {
    val now = System.currentTimeMillis()
    return if (now - milliseconds in 0 until DateUtils.MINUTE_IN_MILLIS) "Just now"
    else DateUtils.getRelativeTimeSpanString(milliseconds, now, DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()
}
