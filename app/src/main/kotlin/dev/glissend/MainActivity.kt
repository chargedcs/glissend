package dev.glissend

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.glissend.ui.Conversation
import dev.glissend.ui.GlissendTheme
import dev.glissend.ui.Inbox
import dev.glissend.ui.TextMessage

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val demo = BuildConfig.DEMO_ALLOWED && intent.getBooleanExtra("demo", false)
        setContent {
            GlissendTheme {
                LocalInbox(demo)
            }
        }
    }
}

@Composable
private fun LocalInbox(demo: Boolean) {
    var selected by remember { mutableStateOf<Conversation?>(null) }
    var composing by remember { mutableStateOf(false) }
    var conversations by remember { mutableStateOf(if (demo) samples() else emptyList()) }
    var localMessages by remember { mutableStateOf<Map<Long, List<TextMessage>>>(emptyMap()) }
    val thread = selected
    Inbox(
        conversations = conversations,
        messages = if (thread == null) emptyList() else localMessages[thread.id] ?: if (demo) listOf(
            TextMessage(thread.id, thread.preview, thread.time, false)
        ) else emptyList(),
        selected = thread,
        composing = composing,
        onSelect = { item ->
            val read = item.copy(unread = false)
            selected = read
            conversations = conversations.map { if (it.id == item.id) read else it }
        },
        onCompose = { composing = demo },
        onBack = { selected = null; composing = false },
        onSend = { address, body ->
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
