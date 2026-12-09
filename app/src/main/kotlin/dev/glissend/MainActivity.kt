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
import dev.glissend.sms.ComposeRequest
import dev.glissend.sms.LiveInbox
import dev.glissend.sms.NOTIFICATION_ACTIVITY
import dev.glissend.sms.NotificationTarget
import dev.glissend.sms.isDefaultSms
import dev.glissend.sms.smsRoleChanges
import dev.glissend.ui.Conversation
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
            GlissendTheme(wallpaperAccent) {
                if (demo) LocalInbox()
                else LiveInbox(
                    context = applicationContext,
                    wallpaperAccent = wallpaperAccent,
                    onWallpaperAccentChange = { enabled ->
                        appearance.edit().putBoolean("wallpaper_accent", enabled).apply()
                        wallpaperAccent = enabled
                    },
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
private fun LocalInbox() {
    var selected by remember { mutableStateOf<Conversation?>(null) }
    var composing by remember { mutableStateOf(false) }
    var conversations by remember { mutableStateOf(samples()) }
    var localMessages by remember { mutableStateOf<Map<Long, List<TextMessage>>>(emptyMap()) }
    val thread = selected
    Inbox(
        conversations = conversations,
        messages = if (thread == null) emptyList() else localMessages[thread.id] ?: listOf(
            TextMessage(thread.id, thread.preview, thread.time, false)
        ),
        selected = thread,
        composing = composing,
        onSelect = { item ->
            val read = item.copy(unread = false)
            selected = read
            conversations = conversations.map { if (it.id == item.id) read else it }
        },
        onCompose = { composing = true },
        onBack = { selected = null; composing = false },
        onSend = { address, body, _ ->
            val now = System.currentTimeMillis()
            val item = thread ?: conversations.firstOrNull { it.address == address }
                ?: Conversation(now, address, address, "", now)
            val sent = item.copy(preview = body, time = now, unread = false)
            val history = localMessages[item.id] ?: if (item.preview.isBlank()) emptyList() else listOf(
                TextMessage(item.id, item.preview, item.time, false)
            )
            localMessages = localMessages + (item.id to (listOf(TextMessage(now, body, now, true)) + history))
            conversations = listOf(sent) + conversations.filterNot { it.id == sent.id }
            selected = sent
            composing = false
        },
    )
}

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
