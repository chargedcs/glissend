package dev.glissend.sms

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteException
import android.graphics.Bitmap
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.telephony.PhoneNumberUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.glissend.ui.ComposerFields
import dev.glissend.ui.Conversation
import dev.glissend.ui.GlassAppearance
import dev.glissend.ui.Inbox
import dev.glissend.ui.TextMessage
import dev.glissend.ui.GlassPanelShape
import dev.glissend.ui.glassPanelColour
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class ComposeRequest(
    val address: String,
    val body: String,
    val sequence: Long,
    val validation: String? = null,
    val forceMms: Boolean = false,
)

private data class GroupSetup(val row: Long, val thread: Long, val options: MmsGroupOptions)
private data class DeleteSelection(val conversation: Conversation, val message: TextMessage? = null)

@Composable
internal fun LiveInbox(
    context: Context,
    wallpaperAccent: Boolean,
    onWallpaperAccentChange: (Boolean) -> Unit,
    glassAppearance: GlassAppearance,
    onGlassAppearanceChange: (GlassAppearance) -> Unit,
    hasRole: Boolean,
    available: Boolean,
    request: ComposeRequest?,
    notificationTarget: NotificationTarget?,
    consumeNotification: (NotificationTarget) -> Unit,
    foreground: Boolean,
    consumeRequest: (Long) -> Unit,
    requestRole: () -> Unit,
    requestNotifications: () -> Unit,
    roleMayHaveChanged: () -> Unit,
) {
    if (!hasRole) {
        RoleScreen(available, requestRole)
        return
    }

    val scope = rememberCoroutineScope()
    val activityContext = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val store = remember(context) { SmsStore(context) }
    val drafts = remember(context) { Drafts(context) }
    val groupPhotos = remember(context) { GroupPhotos(context) }
    val chatPrefs = remember(context) { ChatPreferences(context) }
    var chatPrefsRevision by remember { mutableIntStateOf(0) }
    var groupPhotoRevision by remember { mutableIntStateOf(0) }
    var groupPhotoTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var groupPhotoBusy by remember { mutableStateOf(false) }
    var groupPhotoError by remember { mutableStateOf<String?>(null) }
    var wallpaperTargetKey by rememberSaveable { mutableStateOf<String?>(null) }
    val groupPhotoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val target = groupPhotoTarget
        groupPhotoTarget = null
        if (target != null && uri != null && context.isDefaultSms()) {
            groupPhotoBusy = true
            scope.launch {
                try {
                    if (groupPhotos.save(target, uri)) groupPhotoRevision++
                    else groupPhotoError = "Could not save the selected photo."
                } finally {
                    groupPhotoBusy = false
                }
            }
        }
    }
    val wallpaperPhotoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val target = wallpaperTargetKey
        wallpaperTargetKey = null
        if (target != null && uri != null) {
            scope.launch {
                if (chatPrefs.savePhoto(target, uri)) chatPrefsRevision++
                else groupPhotoError = "Could not save the selected wallpaper."
            }
        }
    }
    val searchField = remember { TextFieldState() }
    val query = searchField.text.toString().trim()
    var messages by remember { mutableStateOf(SmsPage<TextMessage>()) }
    var conversationLimit by remember(query) { mutableIntStateOf(60) }
    var selected by remember { mutableStateOf<Conversation?>(null) }
    var profileError by remember(selected?.id) { mutableStateOf<String?>(null) }
    var threadLimit by remember(selected?.id) { mutableIntStateOf(100) }
    var composing by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var editor by remember { mutableStateOf<ComposerFields?>(null) }
    var resumeKeyboardThread by remember { mutableStateOf<Long?>(null) }
    var draftKey by remember { mutableStateOf<String?>(null) }
    var downloadingRow by remember { mutableStateOf<Long?>(null) }
    var groupSetup by remember { mutableStateOf<GroupSetup?>(null) }
    var groupSetupBusy by remember { mutableStateOf(false) }
    var groupSetupError by remember { mutableStateOf<String?>(null) }
    var deleteTarget by remember { mutableStateOf<DeleteSelection?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var deleteError by remember { mutableStateOf<String?>(null) }
    var permissionRow by rememberSaveable { mutableStateOf<Long?>(null) }
    var explainPhoneNumber by rememberSaveable { mutableStateOf(false) }
    val mmsChoices = remember(context) { context.getSharedPreferences("mms_choices", Context.MODE_PRIVATE) }
    val contactChoices = remember(context) { context.getSharedPreferences("contact_names", Context.MODE_PRIVATE) }
    var hideContactNames by remember { mutableStateOf(contactChoices.getBoolean("hide_names", false)) }
    var hideContactPhotos by remember { mutableStateOf(contactChoices.getBoolean("hide_photos", false)) }
    var contactsDenied by remember { mutableStateOf(false) }
    var pendingContactsAction by remember { mutableStateOf<String?>(null) }
    val canReadContacts = context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
    fun setHideContactNames(hide: Boolean) {
        contactChoices.edit().putBoolean("hide_names", hide).apply()
        hideContactNames = hide
        contactsDenied = false
    }
    fun setHideContactPhotos(hide: Boolean) {
        contactChoices.edit().putBoolean("hide_photos", hide).apply()
        hideContactPhotos = hide
        contactsDenied = false
    }
    val contactsPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) {
            when (pendingContactsAction) {
                "photos" -> setHideContactPhotos(false)
                "names" -> setHideContactNames(false)
                else -> contactsDenied = false
            }
        } else contactsDenied = true
        pendingContactsAction = null
    }
    val contacts = rememberContactNames(canReadContacts && foreground, context.contentResolver)
    val contactNames = contacts.takeIf { !hideContactNames }
    val contactSearch = contactNames.takeIf { foreground && query.isNotBlank() }
    val country = LocalConfiguration.current.locales[0]?.country.orEmpty()
    var conversations by remember(query, contactSearch) { mutableStateOf(SmsPage<Conversation>()) }
    var conversationsLoaded by remember(query, contactSearch) { mutableStateOf(false) }
    var directoryContacts by remember { mutableStateOf<List<ContactDirectoryEntry>>(emptyList()) }
    LaunchedEffect(contacts, canReadContacts, foreground, conversationsLoaded) {
        directoryContacts = if (canReadContacts && foreground && conversationsLoaded && contacts != null) {
            contacts.allContacts()
        } else emptyList()
    }
    fun startDownload(id: Long) {
        downloadingRow = id
        context.sendBroadcast(Intent(context, MmsDownloadReceiver::class.java).putExtra("row", id))
    }
    val phoneNumberPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        permissionRow?.let(::startDownload)
        permissionRow = null
    }
    fun openConversation(conversation: Conversation) {
        error = null
        resumeKeyboardThread = null
        downloadingRow = null
        messages = SmsPage()
        draftKey = conversation.replyDraftKey()
        editor = draftKey?.let { drafts.open(it, conversation.address) }
        selected = conversation
        composing = false
    }
    fun saveOpenDraft(): Boolean {
        val fields = editor ?: return true
        val key = draftKey ?: return true
        return drafts.save(key, fields.address.text.toString(), fields.body.text.toString(), fields.photo)
    }

    var pickerEditor by remember { mutableStateOf<ComposerFields?>(null) }
    val contactPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val fields = pickerEditor
        pickerEditor = null
        if (result.resultCode == Activity.RESULT_OK && fields != null && fields === editor && !sending) {
            val uri = result.data?.data
            if (uri?.scheme == "content" && uri.authority == ContactsContract.AUTHORITY) {
                scope.launch {
                    val number = withContext(Dispatchers.IO) {
                        try {
                            context.contentResolver.query(uri, arrayOf(Phone.NUMBER), null, null, null)?.use { row ->
                                if (row.moveToFirst()) row.getString(0)?.let(PhoneNumberUtils::stripSeparators) else null
                            }
                        } catch (_: SecurityException) {
                            null
                        } catch (_: IllegalArgumentException) {
                            null
                        } catch (_: SQLiteException) {
                            null
                        }
                    }
                    if (fields === editor && !sending) {
                        if (number.isNullOrBlank()) error = "Could not read the selected phone number."
                        else {
                            val previous = fields.address.text.toString().substringBeforeLast(',', "")
                            val address = if (previous.isEmpty()) number else "$previous, $number"
                            fields.address.setTextAndPlaceCursorAtEnd(address)
                            error = null
                        }
                    }
                }
            } else {
                error = "Could not read the selected phone number."
            }
        }
    }

    var photoEditor by remember { mutableStateOf<ComposerFields?>(null) }
    var photoDraftKey by rememberSaveable { mutableStateOf<String?>(null) }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val fields = photoEditor?.takeIf { it === editor && !sending }
        val key = photoDraftKey
        photoEditor = null
        photoDraftKey = null
        if (uri?.scheme != "content" || (fields == null && key == null)) return@rememberLauncherForActivityResult

        if (key != null && !drafts.retainPhoto(uri)) {
            error = "Could not keep access to the selected photo."
            return@rememberLauncherForActivityResult
        }
        if (key != null) {
            val replyAddress = if (key.startsWith("thread:")) key.removePrefix("thread:") else ""
            val draft = fields ?: drafts.open(key, replyAddress)
            if (!drafts.save(key, draft.address.text.toString(), draft.body.text.toString(), uri)) {
                error = "Could not save the selected photo."
                return@rememberLauncherForActivityResult
            }
            if (fields == null && key == "new" && editor == null) {
                draft.photo = uri
                editor = draft
                draftKey = key
                composing = true
            }
        }
        if (fields != null) fields.photo = uri
        error = null
    }

    LaunchedEffect(editor, draftKey, sending, deleting) {
        val fields = editor ?: return@LaunchedEffect
        val key = draftKey ?: return@LaunchedEffect
        if (sending || deleting) return@LaunchedEffect
        snapshotFlow { Triple(fields.address.text.toString(), fields.body.text.toString(), fields.photo) }
            .collect { (address, body, photo) ->
                if (editor === fields && !sending && !deleting && !drafts.save(key, address, body, photo)) {
                    error = "Could not save the draft."
                }
            }
    }

    LaunchedEffect(request, notificationTarget, composing, selected?.id, sending, foreground) {
        if (request != null && notificationTarget == null && !composing && selected == null &&
            !sending && foreground
        ) {
            selected = null
            messages = SmsPage()
            draftKey = null
            editor = ComposerFields(request.address, request.body, request.forceMms)
            error = request.validation
            composing = true
            consumeRequest(request.sequence)
        }
    }

    val notificationBlocked = composing || sending || deleteTarget != null || groupSetup != null ||
        permissionRow != null || pickerEditor != null || photoEditor != null ||
        groupPhotoTarget != null || wallpaperTargetKey != null || groupPhotoError != null
    LaunchedEffect(notificationTarget, notificationBlocked, selected?.id, foreground) {
        val target = notificationTarget ?: return@LaunchedEffect
        if (!foreground || notificationBlocked) return@LaunchedEffect
        try {
            val conversation = withContext(Dispatchers.IO) { store.notificationConversation(target) }
            if (conversation != null && selected?.id != conversation.id) {
                if (saveOpenDraft()) {
                    searchField.setTextAndPlaceCursorAtEnd("")
                    openConversation(conversation)
                } else error = "Could not save the current draft."
            }
        } catch (_: SecurityException) {
            roleMayHaveChanged()
        } catch (_: SQLiteException) {
            error = "Could not open this message."
        }
        consumeNotification(target)
    }

    LaunchedEffect(foreground) {
        if (foreground) requestNotifications()
    }

    LaunchedEffect(store, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                withContext(Dispatchers.IO) {
                    store.reconcileSendResults()
                    MmsSend.reconcile(context)
                }
            } catch (_: SQLiteException) {
                // Keep durable outcomes available for the next role or foreground transition.
            } catch (_: SecurityException) {
                roleMayHaveChanged()
            }

        }
    }

    LaunchedEffect(store, lifecycle, query, conversationLimit, contactSearch) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (query.isNotEmpty()) delay(140)
            val contacts = contactSearch?.search(query)
            store.changes().collectLatest {
                try {
                    conversations = withContext(Dispatchers.IO) { store.conversations(conversationLimit, query, contacts) }
                    conversationsLoaded = true
                } catch (_: SecurityException) {
                    conversations = SmsPage()
                    conversationsLoaded = true
                    roleMayHaveChanged()
                } catch (_: SQLiteException) {
                    conversationsLoaded = true
                    if (selected == null) error = "Could not load conversations."
                }
            }
        }
    }

    LaunchedEffect(selected?.id, lifecycle, threadLimit, downloadingRow, sending, deleteTarget) {
        val thread = selected?.id?.takeIf { it > 0L } ?: return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            store.changes().collectLatest {
                try {
                    val history = withContext(Dispatchers.IO) {
                        val loaded = store.messages(thread, threadLimit)
                        ensureActive()
                        val (mms, sms) = loaded.items.filter { it.unread }.partition { it.mms }
                        val texts = sms.map { it.id }
                        store.markRead(thread, texts)
                        texts.forEach { cancelIncomingNotification(context, it) }
                        val multimedia = mms.map { it.id }
                        store.markMmsRead(thread, multimedia)
                        multimedia.forEach { cancelIncomingNotification(context, it, multimedia = true) }
                        loaded
                    }
                    messages = history
                    val download = downloadingRow
                    val current = history.items.firstOrNull { it.mms && it.id == download }
                    if (!sending && deleteTarget == null && download != null && current?.downloadable != true) {
                        val conversation = withContext(Dispatchers.IO) { store.mmsConversationAfterDownload(download) }
                        if (selected?.id != thread || downloadingRow != download || sending || deleteTarget != null) return@collectLatest
                        if (current != null || conversation != null) downloadingRow = null
                        if (conversation?.id == thread && conversation.mmsReplySubscription != null) {
                            if (selected?.address.isNullOrEmpty()) openConversation(conversation)
                        } else if (conversation != null && conversation.id != thread) {
                            if (saveOpenDraft()) {
                                openConversation(conversation)
                            } else {
                                downloadingRow = null
                                error = "Could not save the current draft. Open the group from Messages."
                            }
                        }
                    }
                } catch (_: SecurityException) {
                    messages = SmsPage()
                    roleMayHaveChanged()
                } catch (_: SQLiteException) {
                    error = "Could not load the conversation."
                }
            }
        }
    }

    val currentThread = selected?.takeUnless { ',' in it.address || it.id <= 0L }?.id
    val groupChoices = remember(store, currentThread) {
        currentThread?.let { thread ->
            val load: suspend (Long) -> MmsGroupOptions? = { row ->
                try {
                    withContext(Dispatchers.IO) { store.mmsGroupChoices(row, thread) }
                } catch (_: SecurityException) {
                    null
                } catch (_: SQLiteException) {
                    null
                }
            }
            load
        }
    }

    val activeConversation = selected
    val activeChatKey = remember(activeConversation, chatPrefs) { activeConversation?.let(chatPrefs::key) }
    val activePinnedKeys = remember(activeChatKey, chatPrefsRevision) {
        activeChatKey?.let(chatPrefs::pinnedKeys).orEmpty()
    }
    var activePinnedMessages by remember(activeConversation?.id, activePinnedKeys) {
        mutableStateOf<List<TextMessage>>(emptyList())
    }
    LaunchedEffect(activeConversation?.id, activePinnedKeys, messages.items) {
        val threadId = activeConversation?.id ?: 0L
        if (threadId <= 0L || activePinnedKeys.isEmpty()) {
            activePinnedMessages = emptyList()
            return@LaunchedEffect
        }
        val inMemory = messages.items.filter { it.pinKey() in activePinnedKeys }
        val foundKeys = inMemory.map { it.pinKey() }.toSet()
        val missing = activePinnedKeys - foundKeys
        val loaded = if (missing.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                runCatching { store.messagesByKeys(threadId, missing) }.getOrDefault(emptyList())
            }
        } else emptyList()
        activePinnedMessages = (inMemory + loaded).sortedByDescending(TextMessage::time)
    }

    var sharedLinks by remember(activeConversation?.id) { mutableStateOf<List<SharedLink>>(emptyList()) }
    var sharedAttachments by remember(activeConversation?.id) { mutableStateOf<List<SharedAttachment>>(emptyList()) }
    LaunchedEffect(activeConversation?.id, messages.items.size) {
        val threadId = activeConversation?.id ?: 0L
        if (threadId <= 0L) {
            sharedLinks = emptyList()
            sharedAttachments = emptyList()
            return@LaunchedEffect
        }
        withContext(Dispatchers.IO) {
            val links = runCatching { store.conversationLinks(threadId) }.getOrDefault(emptyList())
            val media = runCatching { store.conversationImageParts(threadId) }.getOrDefault(emptyList())
            withContext(Dispatchers.Main) {
                sharedLinks = links
                sharedAttachments = media
            }
        }
    }

    val activeWallpaper = remember(activeChatKey, chatPrefsRevision) {
        activeChatKey?.let(chatPrefs::wallpaper) ?: ChatWallpaper.Default
    }
    var activeWallpaperPhoto by remember(activeWallpaper, chatPrefsRevision) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(activeWallpaper, chatPrefsRevision) {
        activeWallpaperPhoto = when (activeWallpaper) {
            is ChatWallpaper.Photo -> chatPrefs.loadPhoto(activeWallpaper.key)
            else -> null
        }
    }

    Inbox(
        conversations = conversations.items,
        messages = messages.items,
        searchField = searchField,
        loadOlderConversations = if (conversations.hasOlder) { { conversationLimit += 60 } } else null,
        loadOlderMessages = if (messages.hasOlder) { { threadLimit += 100 } } else null,
        downloadMms = { id ->
            if (context.checkSelfPermission(Manifest.permission.READ_PHONE_NUMBERS) == PackageManager.PERMISSION_GRANTED ||
                mmsChoices.getBoolean("asked_for_group_replies", false)
            ) {
                startDownload(id)
            } else {
                permissionRow = id
                explainPhoneNumber = true
            }
        },
        groupChoices = groupChoices,
        chooseGroupNumber = { id, choices ->
            if (currentThread != null && !sending && !groupSetupBusy) {
                groupSetup = GroupSetup(id, currentThread, choices)
                groupSetupError = null
            }
        },
        selected = selected,
        composing = composing,
        sending = sending,
        onResumeKeyboard = if (selected?.id != null && selected?.id == resumeKeyboardThread) {
            { resumeKeyboardThread = null }
        } else null,
        contactNames = contactNames.takeIf { foreground },
        contactPhotos = contacts.takeIf { !hideContactPhotos },
        conversationsLoading = !conversationsLoaded,
        groupPhotos = groupPhotos,
        groupPhotoRevision = groupPhotoRevision,
        onPickGroupPhoto = if (!groupPhotoBusy && groupPhotoTarget == null) { key ->
            groupPhotoTarget = key
            try {
                groupPhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            } catch (_: ActivityNotFoundException) {
                groupPhotoTarget = null
                groupPhotoError = "A system photo picker is unavailable."
            }
        } else null,
        onRemoveGroupPhoto = if (!groupPhotoBusy && groupPhotoTarget == null) { key ->
            groupPhotoBusy = true
            scope.launch {
                try {
                    if (groupPhotos.remove(key)) groupPhotoRevision++
                    else groupPhotoError = "Could not remove the group photo."
                } finally {
                    groupPhotoBusy = false
                }
            }
        } else null,
        directoryContacts = directoryContacts,
        contactsPermissionGranted = canReadContacts,
        onRequestContactsPermission = {
            pendingContactsAction = "directory"
            contactsPermission.launch(Manifest.permission.READ_CONTACTS)
        },
        onOpenContact = { entry ->
            scope.launch {
                val existing = withContext(Dispatchers.IO) {
                    runCatching { store.findConversationByNumber(entry.number, country) }.getOrNull()
                }
                if (existing != null) openConversation(existing)
                else openConversation(
                    Conversation(
                        id = -1L,
                        address = entry.number,
                        title = entry.name,
                        preview = "",
                        time = System.currentTimeMillis(),
                    ),
                )
            }
        },
        wallpaperAccent = wallpaperAccent,
        onWallpaperAccentChange = onWallpaperAccentChange,
        glassAppearance = glassAppearance,
        onGlassAppearanceChange = onGlassAppearanceChange,
        profileError = profileError,
        hideContactNames = hideContactNames,
        onChangeHideContactNames = { hide ->
            if (hide) setHideContactNames(true)
            else if (canReadContacts) setHideContactNames(false)
            else {
                pendingContactsAction = "names"
                contactsPermission.launch(Manifest.permission.READ_CONTACTS)
            }
        },
        hideContactPhotos = hideContactPhotos,
        onChangeHideContactPhotos = { hide ->
            if (hide) setHideContactPhotos(true)
            else if (canReadContacts) setHideContactPhotos(false)
            else {
                pendingContactsAction = "photos"
                contactsPermission.launch(Manifest.permission.READ_CONTACTS)
            }
        },
        contactsDenied = contactsDenied,
        onCall = { number ->
            val dial = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)).apply {
                if (activityContext !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { activityContext.startActivity(dial) }.onFailure {
                error = "Could not open the phone app."
                profileError = "Could not open the phone app."
            }
        },
        onEditContact = { address ->
            profileError = null
            scope.launch {
                val targetNumber = address.trim()
                val lookup = if (canReadContacts && contacts != null) {
                    contacts.contactLookupUri(targetNumber)
                } else null
                val candidates = if (lookup != null) {
                    listOf(
                        Intent(Intent.ACTION_EDIT).apply {
                            setDataAndType(lookup, ContactsContract.Contacts.CONTENT_ITEM_TYPE)
                            putExtra("finishActivityOnSaveCompleted", true)
                        },
                        Intent(Intent.ACTION_VIEW, lookup),
                    )
                } else {
                    listOf(
                        Intent(ContactsContract.Intents.Insert.ACTION).apply {
                            type = ContactsContract.RawContacts.CONTENT_TYPE
                            putExtra(ContactsContract.Intents.Insert.PHONE, targetNumber)
                            putExtra("finishActivityOnSaveCompleted", true)
                        },
                        Intent(Intent.ACTION_INSERT_OR_EDIT).apply {
                            type = ContactsContract.Contacts.CONTENT_ITEM_TYPE
                            putExtra(ContactsContract.Intents.Insert.PHONE, targetNumber)
                        },
                    )
                }
                var launched = false
                for (candidate in candidates) {
                    if (activityContext !is Activity) candidate.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    try {
                        activityContext.startActivity(candidate)
                        launched = true
                        break
                    } catch (_: ActivityNotFoundException) {
                        // Try next fallback intent.
                    } catch (_: SecurityException) {
                        // Try next fallback intent.
                    }
                }
                if (!launched) {
                    profileError = "Could not open the contacts editor."
                }
            }
        },
        groupNameProvider = { conv ->
            chatPrefsRevision // observe updates
            chatPrefs.key(conv)?.let(chatPrefs::groupName)
        },
        onRenameGroup = { conv, newName ->
            chatPrefs.key(conv)?.let { key ->
                chatPrefs.setGroupName(key, newName)
                chatPrefsRevision++
            }
        },
        pinnedKeys = activePinnedKeys,
        pinnedMessages = activePinnedMessages,
        onTogglePin = { message ->
            activeChatKey?.let { key ->
                chatPrefs.togglePin(key, message.pinKey())
                chatPrefsRevision++
            }
        },
        sharedLinks = sharedLinks,
        sharedAttachments = sharedAttachments,
        onOpenLink = { url ->
            val uri = runCatching { Uri.parse(url) }.getOrNull()
            if (uri != null && uri.scheme in listOf("http", "https")) {
                val view = Intent(Intent.ACTION_VIEW, uri).apply {
                    if (activityContext !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { activityContext.startActivity(view) }.onFailure {
                    error = "No app available to open this link."
                    profileError = "No app available to open this link."
                }
            }
        },
        chatWallpaper = activeWallpaper,
        chatWallpaperPhoto = activeWallpaperPhoto,
        onSelectWallpaperPreset = { presetId ->
            activeChatKey?.let { key ->
                chatPrefs.setPreset(key, presetId)
                chatPrefsRevision++
            }
        },
        onPickWallpaperPhoto = {
            activeChatKey?.let { key ->
                wallpaperTargetKey = key
                try {
                    wallpaperPhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                } catch (_: ActivityNotFoundException) {
                    wallpaperTargetKey = null
                    groupPhotoError = "A system photo picker is unavailable."
                }
            }
        },
        onClearWallpaper = {
            activeChatKey?.let { key ->
                chatPrefs.clearWallpaper(key)
                chatPrefsRevision++
            }
        },
        onReact = { target, emoji, removing ->
            val conv = selected
            if (conv != null && conv.address.isNotEmpty() && !sending) {
                val text = encodeReactionText(emoji, target, removing)
                val threadId = conv.id.takeIf { it > 0L }
                val replySubscription = conv.mmsReplySubscription
                val useMms = replySubscription != null || ',' in conv.address
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            if (useMms) MmsSend.send(context, conv.address, text, null, threadId, replySubscription)
                            else store.send(conv.address, text, threadId)
                        }
                    } catch (failure: RuntimeException) {
                        error = failure.message ?: "Could not send reaction."
                    }
                }
            }
        },
        onDeleteConversation = if (selected != null && (selected?.id ?: 0L) > 0L && !sending) {
            {
                deleteTarget = selected?.let { DeleteSelection(it) }
                deleteError = null
            }
        } else null,
        onDeleteMessage = if (selected != null && (selected?.id ?: 0L) > 0L && !sending) {
            { message ->
                deleteTarget = selected?.let { DeleteSelection(it, message) }
                deleteError = null
            }
        } else null,
        error = error,
        composerFields = editor,
        pickRecipient = {
            pickerEditor = editor
            try {
                contactPicker.launch(Intent(Intent.ACTION_PICK).setType(Phone.CONTENT_TYPE))
            } catch (_: ActivityNotFoundException) {
                pickerEditor = null
                error = "A contacts picker is unavailable."
            }
        },
        pickPhoto = {
            photoEditor = editor
            photoDraftKey = draftKey
            try {
                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            } catch (_: ActivityNotFoundException) {
                photoEditor = null
                photoDraftKey = null
                error = "A system photo picker is unavailable."
            }
        },
        onSelect = ::openConversation,
        onCompose = {
            error = null
            draftKey = "new"
            editor = drafts.open("new")
            composing = true
        },
        onBack = {
            if (!sending) {
                error = null
                downloadingRow = null
                saveOpenDraft()
                selected = null
                resumeKeyboardThread = null
                composing = false
                editor = null
                draftKey = null
                messages = SmsPage()
            }
        },
        onSend = { address, body, keyboardVisible ->
            if (!sending && (composing || !selected?.address.isNullOrEmpty())) {
                val sendingDraft = draftKey
                val replyThread = selected?.id?.takeIf { it > 0L }
                sending = true
                error = null
                scope.launch {
                    try {
                        val photo = editor?.photo
                        val replySubscription = selected?.mmsReplySubscription
                        val useMms = replySubscription != null || editor?.forceMms == true || ',' in address || photo != null
                        val sent = withContext(Dispatchers.IO) {
                            if (useMms) MmsSend.send(context, address, body, photo, replyThread, replySubscription)
                            else store.send(address, body, replyThread)
                        }
                        if (sendingDraft != null) drafts.clear(sendingDraft)
                        val nextDraft = sent.replyDraftKey()
                        if (sent.id == replyThread && nextDraft == sendingDraft) {
                            editor?.let { fields ->
                                fields.body.clearText()
                                fields.photo = null
                            }
                        } else {
                            editor = nextDraft?.let { drafts.open(it, sent.address) }
                        }
                        draftKey = nextDraft
                        if (sent.id != selected?.id) {
                            messages = SmsPage()
                            if (keyboardVisible) resumeKeyboardThread = sent.id
                        }
                        selected = sent.copy(mmsReplySubscription = replySubscription)
                        composing = false
                    } catch (failure: IllegalArgumentException) {
                        error = failure.message ?: "Check the recipient and try again."
                    } catch (failure: IllegalStateException) {
                        error = if (failure.message?.startsWith("Choose a default") == true) failure.message
                        else "Android could not queue the message."
                    } catch (_: SecurityException) {
                        roleMayHaveChanged()
                        error = "Glissend needs to be the default SMS app."
                    } catch (_: SQLiteException) {
                        error = "Android’s message storage is unavailable."
                    } finally {
                        sending = false
                    }
                }
            }
        },
    )
    groupPhotoError?.let { message ->
        val dismiss = { groupPhotoError = null }
        AlertDialog(
            onDismissRequest = dismiss,
            title = { Text("Group photo") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = dismiss) { Text("OK") } },
            containerColor = glassPanelColour(),
            shape = GlassPanelShape,
        )
    }
    deleteTarget?.let { selection ->
        val target = selection.conversation
        val message = selection.message
        var snapshot by remember(target.id) { mutableStateOf<ConversationDeletion?>(null) }
        var historyDeleted by remember(target.id) { mutableStateOf(false) }
        LaunchedEffect(selection) {
            if (message != null) return@LaunchedEffect
            try {
                snapshot = withContext(Dispatchers.IO) { store.prepareConversationDeletion(target.id) }
            } catch (_: SecurityException) {
                roleMayHaveChanged()
                deleteError = "Glissend needs to be the default SMS app."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: RuntimeException) {
                deleteError = "Could not read this conversation. Close the dialogue and try again."
            }
        }
        val dismiss = { if (!deleting) deleteTarget = null }
        AlertDialog(
            onDismissRequest = dismiss,
            shape = GlassPanelShape,
            containerColor = glassPanelColour(),
            title = { Text(if (message == null) "Delete this conversation?" else "Delete this message?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(target.title, style = MaterialTheme.typography.titleSmall)
                    if (message == null) {
                        Text("Delete the current messages, attachments and draft from this device? Locked messages and new arrivals stay.")
                    } else {
                        Text(message.body, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Text("This message and its attachments will be removed from this device.")
                    }
                    deleteError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(enabled = (message != null || snapshot != null) && !deleting, onClick = {
                    val rows = snapshot
                    val key = target.replyDraftKey() ?: target.unavailableReplyAddress.takeIf(String::isNotEmpty)?.let { "thread:$it" }
                    val retryDraft = historyDeleted
                    deleting = true
                    deleteError = null
                    scope.launch {
                        try {
                            if (message != null) {
                                val removed = withContext(Dispatchers.IO) { store.deleteMessage(target.id, message) }
                                if (removed) deleteTarget = null
                                else deleteError = "Could not remove this message. It may be locked or in another conversation."
                                return@launch
                            }
                            if (rows == null) return@launch
                            val draftRemoved = withContext(Dispatchers.IO) {
                                if (retryDraft || store.deleteConversation(rows)) key?.let(drafts::delete) ?: true
                                else null
                            }
                            if (draftRemoved != null) {
                                historyDeleted = true
                                chatPrefs.key(target)?.let(chatPrefs::clearConversation)
                                chatPrefsRevision++
                                if (selected?.id == target.id) {
                                    selected = null
                                    messages = SmsPage()
                                    editor = null
                                    draftKey = null
                                    downloadingRow = null
                                    error = null
                                }
                                if (draftRemoved) deleteTarget = null
                                else deleteError = "The draft could not be removed. You can retry."
                            } else deleteError = "Android could not remove all selected messages or attachments. You can retry."
                        } catch (_: SecurityException) {
                            roleMayHaveChanged()
                            deleteError = "Glissend needs to be the default SMS app."
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: RuntimeException) {
                            deleteError = "Android could not finish deleting the conversation."
                        } finally {
                            deleting = false
                        }
                    }
                }) {
                    Text(
                        when {
                            deleting -> "Deleting…"
                            historyDeleted -> "Retry draft removal"
                            else -> "Delete"
                        },
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = { TextButton(enabled = !deleting, onClick = dismiss) { Text("Cancel") } },
        )
    }
    groupSetup?.let { setup ->
        var ownNumber by remember(setup) { mutableStateOf<String?>(null) }
        val recipients = ownNumber?.let { setup.options.addresses.members(it, setup.options.country).sorted() }
        val choices = remember(setup) { setup.options.addresses.destinations.sorted() }
        val dismiss = { if (!groupSetupBusy) groupSetup = null }
        AlertDialog(
            onDismissRequest = dismiss,
            title = { Text("Which number is yours?") },
            text = {
                Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                    Text("Select the receiving number to leave it out of this message’s group replies.")
                    Column(Modifier.selectableGroup()) {
                        for (number in choices) {
                            val chosen = number == ownNumber
                            Row(
                                Modifier.fillMaxWidth().selectable(
                                    selected = chosen,
                                    enabled = !groupSetupBusy,
                                    role = Role.RadioButton,
                                    onClick = { ownNumber = number },
                                ).padding(vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = chosen, onClick = null, modifier = Modifier.padding(end = 12.dp))
                                Text(number)
                            }
                        }
                    }
                    if (!recipients.isNullOrEmpty()) {
                        Text("Reply recipients", style = MaterialTheme.typography.labelMedium)
                        Text(recipients.joinToString(", "))
                    }
                    groupSetupError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(enabled = (recipients?.size ?: 0) in 2..10 && !groupSetupBusy, onClick = {
                    val number = ownNumber ?: return@TextButton
                    if (!saveOpenDraft()) {
                        groupSetupError = "Could not save the current draft."
                        return@TextButton
                    }
                    groupSetupBusy = true
                    groupSetupError = null
                    scope.launch {
                        try {
                            val group = withContext(Dispatchers.IO) {
                                store.resolveMmsGroup(setup.row, setup.thread, setup.options, number)
                            }
                            if (group == null) groupSetupError = "Could not open this group. Check the number you selected."
                            else {
                                groupSetup = null
                                if (selected?.id == setup.thread) openConversation(group)
                            }
                        } catch (_: SecurityException) {
                            roleMayHaveChanged()
                            groupSetupError = "Glissend needs to be the default SMS app."
                        } catch (_: SQLiteException) {
                            groupSetupError = "Could not save this group in Android messages."
                        } finally {
                            groupSetupBusy = false
                        }
                    }
                }) { Text("Open group") }
            },
            dismissButton = { TextButton(enabled = !groupSetupBusy, onClick = dismiss) { Text("Cancel") } },
        )
    }
    if (explainPhoneNumber) {
        AlertDialog(
            onDismissRequest = {
                explainPhoneNumber = false
                permissionRow = null
            },
            title = { Text("Enable group MMS replies?") },
            text = { Text("Glissend uses your SIM number on this device to leave you out of group replies.") },
            confirmButton = {
                TextButton(onClick = {
                    explainPhoneNumber = false
                    mmsChoices.edit().putBoolean("asked_for_group_replies", true).apply()
                    phoneNumberPermission.launch(Manifest.permission.READ_PHONE_NUMBERS)
                }) { Text("Enable group replies") }
            },
            dismissButton = {
                TextButton(onClick = {
                    explainPhoneNumber = false
                    mmsChoices.edit().putBoolean("asked_for_group_replies", true).apply()
                    permissionRow?.let(::startDownload)
                    permissionRow = null
                }) { Text("Download only") }
            },
        )
    }
}

private fun Conversation.replyDraftKey(): String? = when {
    address.isEmpty() -> null
    ',' in address -> "group:$id"
    else -> "thread:$address"
}

@Composable
private fun RoleScreen(available: Boolean, requestRole: () -> Unit) {
    val colours = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Box(
        Modifier.fillMaxSize().background(colours.background).padding(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(Modifier.widthIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(17.dp)) {
            Text("Glissend", color = colours.onBackground, style = type.displaySmall)
            Text(
                if (available) "Set Glissend as your default SMS app to read and send texts on this device."
                else "Android SMS is unavailable on this device or build.",
                color = colours.onSurfaceVariant,
                style = type.bodyLarge,
            )
            if (available) {
                Button(onClick = requestRole, modifier = Modifier.fillMaxWidth()) {
                    Text("Set as default SMS app")
                }
            }
        }
    }
}
