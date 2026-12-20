package dev.glissend

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.glissend.sms.ChatWallpaper
import dev.glissend.sms.ComposeRequest
import dev.glissend.sms.ContactDirectoryEntry
import dev.glissend.sms.LiveInbox
import dev.glissend.sms.NOTIFICATION_ACTIVITY
import dev.glissend.sms.NotificationTarget
import dev.glissend.sms.SharedLink
import dev.glissend.sms.encodeReactionText
import dev.glissend.sms.isDefaultSms
import dev.glissend.sms.pinKey
import dev.glissend.sms.smsRoleChanges
import dev.glissend.ui.Conversation
import dev.glissend.ui.GlassAppearance
import dev.glissend.ui.GlissendTheme
import dev.glissend.ui.Inbox
import dev.glissend.ui.TextMessage

class MainActivity : ComponentActivity() {
    private var defaultSms by mutableStateOf(false)
    private var foreground by mutableStateOf(false)
    private var composeRequest by mutableStateOf<ComposeRequest?>(null)
    private var notificationTarget by mutableStateOf<NotificationTarget?>(null)
    private var requestSequence = 0L

    private val roleLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        refreshRole()
    }
    private val notificationsLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setRecentsScreenshotEnabled(false)
        refreshRole()
        if (savedInstanceState == null) openEntryPoint(intent)
        else if (defaultSms) notificationTarget = savedInstanceState.getString("notification_target")
            ?.let(Uri::parse)?.let(NotificationTarget::from)
        lifecycleScope.launch { smsRoleChanges.collect { refreshRole() } }
        val demo = BuildConfig.DEMO_ALLOWED && intent.getBooleanExtra("demo", false)
        val role = getSystemService(RoleManager::class.java)
        val available = role?.isRoleAvailable(RoleManager.ROLE_SMS) == true
        val appearance = getSharedPreferences("appearance", MODE_PRIVATE)
        setContent {
            var wallpaperAccent by remember { mutableStateOf(appearance.getBoolean("wallpaper_accent", false)) }
            var glassAppearance by remember {
                mutableStateOf(
                    if (appearance.getString("glass_style", "liquid") == "frosted") GlassAppearance.Frosted
                    else GlassAppearance.Liquid,
                )
            }
            val updateGlass: (GlassAppearance) -> Unit = { style ->
                appearance.edit().putString("glass_style", if (style == GlassAppearance.Frosted) "frosted" else "liquid").apply()
                glassAppearance = style
            }
            GlissendTheme(wallpaperAccent, glassAppearance) {
                if (demo) LocalInbox(
                    wallpaperAccent = wallpaperAccent,
                    onWallpaperAccentChange = { enabled ->
                        appearance.edit().putBoolean("wallpaper_accent", enabled).apply()
                        wallpaperAccent = enabled
                    },
                    glassAppearance = glassAppearance,
                    onGlassAppearanceChange = updateGlass,
                    onOpenLink = { url ->
                        val uri = Uri.parse(url)
                        if (uri.scheme in listOf("http", "https")) {
                            runCatching { startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                        }
                    },
                )
                else LiveInbox(
                    context = applicationContext,
                    wallpaperAccent = wallpaperAccent,
                    onWallpaperAccentChange = { enabled ->
                        appearance.edit().putBoolean("wallpaper_accent", enabled).apply()
                        wallpaperAccent = enabled
                    },
                    glassAppearance = glassAppearance,
                    onGlassAppearanceChange = updateGlass,
                    hasRole = defaultSms,
                    available = available,
                    request = composeRequest,
                    notificationTarget = notificationTarget,
                    consumeNotification = { opened ->
                        if (notificationTarget == opened) notificationTarget = null
                    },
                    foreground = foreground,
                    consumeRequest = { serial ->
                        if (composeRequest?.sequence == serial) composeRequest = null
                    },
                    requestRole = {
                        if (available && !defaultSms) {
                            roleLauncher.launch(role.createRequestRoleIntent(RoleManager.ROLE_SMS))
                        }
                    },
                    requestNotifications = ::askForNotifications,
                    roleMayHaveChanged = ::refreshRole,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshRole()
        foreground = true
    }

    override fun onPause() {
        foreground = false
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openEntryPoint(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        notificationTarget?.let { outState.putString("notification_target", it.uri().toString()) }
    }

    private fun refreshRole() {
        val assigned = isDefaultSms()
        if (defaultSms && !assigned) {
            composeRequest = null
            notificationTarget = null
        }
        defaultSms = assigned
    }

    private fun openEntryPoint(intent: Intent) {
        if (intent.component?.className == packageName + NOTIFICATION_ACTIVITY) {
            if (isDefaultSms()) notificationTarget = NotificationTarget.from(intent.data)
            setIntent(Intent(Intent.ACTION_MAIN))
            return
        }
        if (intent.action != Intent.ACTION_SENDTO) return
        val target = intent.data ?: return
        if (target.scheme !in listOf("sms", "smsto", "mms", "mmsto")) return
        val mms = target.scheme in listOf("mms", "mmsto")
        val address = target.schemeSpecificPart.substringBefore('?')
        val body = (intent.getStringExtra("sms_body") ?: intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()).orEmpty()
        val validation = when {
            address.length > (if (mms || ',' in address) 410 else 40) -> "The shared recipient is too long."
            body.length > 6000 -> "The shared message is too long."
            else -> null
        }
        composeRequest = if (validation == null) ComposeRequest(address, body, ++requestSequence, forceMms = mms)
            else ComposeRequest("", "", ++requestSequence, validation)
        setIntent(Intent(Intent.ACTION_MAIN))
    }

    private fun askForNotifications() {
        val permission = Manifest.permission.POST_NOTIFICATIONS
        val preferences = getPreferences(MODE_PRIVATE)
        if (checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED ||
            preferences.getBoolean("asked_for_notifications", false)
        ) return
        preferences.edit().putBoolean("asked_for_notifications", true).apply()
        notificationsLauncher.launch(permission)
    }
}

@Composable
private fun LocalInbox(
    wallpaperAccent: Boolean,
    onWallpaperAccentChange: (Boolean) -> Unit,
    glassAppearance: GlassAppearance,
    onGlassAppearanceChange: (GlassAppearance) -> Unit,
    onOpenLink: (String) -> Unit,
) {
    var selected by remember { mutableStateOf<Conversation?>(null) }
    var composing by remember { mutableStateOf(false) }
    var conversations by remember { mutableStateOf(samples()) }
    var localMessages by remember { mutableStateOf<Map<Long, List<TextMessage>>>(sampleMessages()) }
    var pinnedMap by remember { mutableStateOf<Map<Long, Set<String>>>(emptyMap()) }
    var wallpaperMap by remember { mutableStateOf<Map<Long, ChatWallpaper>>(emptyMap()) }
    var groupNames by remember { mutableStateOf<Map<Long, String>>(emptyMap()) }
    var demoHideNames by remember { mutableStateOf(false) }
    var demoHidePhotos by remember { mutableStateOf(false) }
    val thread = selected
    val threadMessages = if (thread == null) emptyList() else localMessages[thread.id] ?: listOf(
        TextMessage(thread.id, thread.preview, thread.time, false),
    )
    val activePins = thread?.let { pinnedMap[it.id] }.orEmpty()
    val demoLinks = remember(thread?.id, threadMessages) {
        threadMessages.mapNotNull { msg ->
            if ("https://" in msg.body) {
                val url = msg.body.substringAfter("https://").substringBefore(' ').let { "https://$it" }
                val host = url.removePrefix("https://").substringBefore('/')
                SharedLink(url, url, host, msg.body, msg.time, msg.outgoing)
            } else null
        }
    }
    Inbox(
        conversations = conversations,
        messages = threadMessages,
        selected = thread,
        composing = composing,
        directoryContacts = remember { sampleDirectory() },
        contactsPermissionGranted = true,
        onOpenContact = { entry ->
            val existing = conversations.firstOrNull { it.address == entry.number }
            if (existing != null) {
                selected = existing.copy(unread = false)
                composing = false
            } else {
                selected = Conversation(-1L, entry.number, entry.name, "", System.currentTimeMillis())
                composing = false
            }
        },
        wallpaperAccent = wallpaperAccent,
        onWallpaperAccentChange = onWallpaperAccentChange,
        glassAppearance = glassAppearance,
        onGlassAppearanceChange = onGlassAppearanceChange,
        onOpenLink = onOpenLink,
        hideContactNames = demoHideNames,
        onChangeHideContactNames = { demoHideNames = it },
        hideContactPhotos = demoHidePhotos,
        onChangeHideContactPhotos = { demoHidePhotos = it },
        groupNameProvider = { conv -> groupNames[conv.id] },
        onRenameGroup = { conv, name ->
            groupNames = if (name.isNullOrBlank()) groupNames - conv.id else groupNames + (conv.id to name)
        },
        pinnedKeys = activePins,
        pinnedMessages = threadMessages.filter { it.pinKey() in activePins },
        onTogglePin = { msg ->
            thread?.let { current ->
                val cur = pinnedMap[current.id].orEmpty().toMutableSet()
                val pk = msg.pinKey()
                if (!cur.add(pk)) cur.remove(pk)
                pinnedMap = pinnedMap + (current.id to cur.toSet())
            }
        },
        sharedLinks = demoLinks,
        chatWallpaper = thread?.let { wallpaperMap[it.id] } ?: ChatWallpaper.Default,
        onSelectWallpaperPreset = { preset ->
            thread?.let { current ->
                wallpaperMap = if (preset == null) wallpaperMap - current.id
                else wallpaperMap + (current.id to ChatWallpaper.Preset(preset))
            }
        },
        onClearWallpaper = {
            thread?.let { wallpaperMap = wallpaperMap - it.id }
        },
        onCall = {},
        onEditContact = {},
        onReact = { target, emoji, removing ->
            thread?.let { current ->
                val now = System.currentTimeMillis()
                val reactionBody = encodeReactionText(emoji, target, removing)
                val history = localMessages[current.id] ?: listOf(TextMessage(current.id, current.preview, current.time, false))
                localMessages = localMessages + (current.id to (listOf(TextMessage(now, reactionBody, now, true)) + history))
            }
        },
        onDeleteMessage = { msg ->
            thread?.let { current ->
                val history = localMessages[current.id].orEmpty()
                localMessages = localMessages + (current.id to history.filterNot { it.id == msg.id && it.mms == msg.mms })
            }
        },
        onDeleteConversation = {
            thread?.let { current ->
                conversations = conversations.filterNot { it.id == current.id }
                selected = null
            }
        },
        onSelect = { item ->
            val read = item.copy(unread = false)
            selected = read
            conversations = conversations.map { if (it.id == item.id) read else it }
        },
        onCompose = { composing = true },
        onBack = { selected = null; composing = false },
        onSend = { address, body, _ ->
            val now = System.currentTimeMillis()
            val item = thread?.takeIf { it.id > 0L } ?: conversations.firstOrNull { it.address == address }
                ?: Conversation(now, address, thread?.title ?: address, "", now)
            val sent = item.copy(preview = body, time = now, unread = false)
            val history = localMessages[item.id] ?: if (item.preview.isBlank()) emptyList() else listOf(
                TextMessage(item.id, item.preview, item.time, false),
            )
            localMessages = localMessages + (item.id to (listOf(TextMessage(now, body, now, true)) + history))
            conversations = listOf(sent) + conversations.filterNot { it.id == sent.id }
            selected = sent
            composing = false
        },
    )
}

private fun sampleMessages(): Map<Long, List<TextMessage>> {
    val now = System.currentTimeMillis()
    return mapOf(
        1L to listOf(
            TextMessage(105L, "Loved \u201CThe blue hour photos are in. Wait until you see the first one.\u201D", now - 20_000L, true),
            TextMessage(104L, "The blue hour photos are in. Wait until you see the first one.", now - 60_000L, false),
            TextMessage(103L, "Liked \u201CCan\u2019t wait to see them!\u201D", now - 110_000L, false),
            TextMessage(102L, "Can\u2019t wait to see them!", now - 150_000L, true),
            TextMessage(101L, "Check out the album https://example.org/blue-hour", now - 220_000L, false),
        ),
        3L to listOf(
            TextMessage(302L, "That link worked. Thanks for finding it!", now - 600_000L, false),
            TextMessage(301L, "Try this guide: https://example.org/maps", now - 720_000L, true),
        ),
    )
}

private fun sampleDirectory(): List<ContactDirectoryEntry> = listOf(
    ContactDirectoryEntry(1L, null, "Ash Okafor", "+12025550118"),
    ContactDirectoryEntry(2L, null, "Benji Brooks", "+12025550199"),
    ContactDirectoryEntry(3L, null, "Dad", "+12025550113"),
    ContactDirectoryEntry(4L, null, "Emery Cole", "+12025550112"),
    ContactDirectoryEntry(5L, null, "Jules Rivera", "+12025550111"),
    ContactDirectoryEntry(6L, null, "Leah Ross", "+12025550117"),
    ContactDirectoryEntry(7L, null, "Mira Chen", "+12025550110"),
    ContactDirectoryEntry(8L, null, "Nico Baptiste", "+12025550114"),
    ContactDirectoryEntry(9L, null, "Priya Nair", "+12025550198"),
    ContactDirectoryEntry(10L, null, "Rowan Kim", "+12025550119"),
    ContactDirectoryEntry(11L, null, "Samira Patel", "+12025550115"),
)

private fun samples(): List<Conversation> {
    val now = System.currentTimeMillis()
    val values = listOf(
        "Mira Chen" to "The blue hour photos are in. Wait until you see the first one.",
        "Jules Rivera" to "Meet you by the east entrance at six?",
        "Emery Cole" to "That link worked. Thanks for finding it!",
        "Dad" to "The lasagna is yours if you get here first.",
        "Nico Baptiste" to "I took the long way home. Worth it.",
        "Samira Patel" to "Perfect. I’ll bring the projector.",
        "Studio" to "Your pickup is ready after 3 pm.",
        "Leah Ross" to "Made it back. Thanks for tonight!",
        "Ash Okafor" to "Saturday morning works for me.",
        "Rowan Kim" to "Sent the track!",
    )
    return values.mapIndexed { index, (title, text) ->
        Conversation(
            id = (index + 1).toLong(),
            address = "+120255501%02d".format(index + 10),
            title = title,
            preview = text,
            time = now - (index + 1) * (index + 1) * 120_000L,
            unread = index == 0 || index == 2,
        )
    }
}
