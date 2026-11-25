package dev.glissend.sms

import android.content.Context
import android.database.sqlite.SQLiteException
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.glissend.ui.Conversation
import dev.glissend.ui.Inbox
import dev.glissend.ui.TextMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class ComposeRequest(
    val address: String,
    val body: String,
    val sequence: Long,
    val validation: String? = null,
)

@Composable
internal fun LiveInbox(
    context: Context,
    hasRole: Boolean,
    available: Boolean,
    request: ComposeRequest?,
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
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val store = remember(context) { SmsStore(context) }
    var conversations by remember { mutableStateOf(emptyList<Conversation>()) }
    var messages by remember { mutableStateOf(emptyList<TextMessage>()) }
    var selected by remember { mutableStateOf<Conversation?>(null) }
    var composing by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var handledRequest by remember { mutableStateOf<ComposeRequest?>(null) }
    var draftRevision by remember { mutableIntStateOf(0) }

    LaunchedEffect(request, composing, selected?.id, sending, foreground) {
        if (request != null && !composing && selected == null && !sending && foreground) {
            selected = null
            messages = emptyList()
            handledRequest = request
            error = request.validation
            composing = true
            draftRevision++
            consumeRequest(request.sequence)
        }
    }

    LaunchedEffect(foreground) {
        if (foreground) requestNotifications()
    }

    LaunchedEffect(store, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                withContext(Dispatchers.IO) { store.reconcileSendResults() }
            } catch (_: SQLiteException) {
                // Keep durable outcomes available for the next role or foreground transition.
            } catch (_: SecurityException) {
                roleMayHaveChanged()
            }

            store.changes().collectLatest {
                try {
                    conversations = withContext(Dispatchers.IO) { store.conversations() }
                } catch (_: SecurityException) {
                    conversations = emptyList()
                    roleMayHaveChanged()
                } catch (_: SQLiteException) {
                    if (selected == null) error = "Could not load conversations."
                }
            }
        }
    }

    LaunchedEffect(selected?.id, lifecycle) {
        val thread = selected?.id ?: return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            store.changes().collectLatest {
                try {
                    val history = withContext(Dispatchers.IO) {
                        val loaded = store.messages(thread)
                        ensureActive()
                        val lastId = loaded.maxOfOrNull { it.id }
                        if (lastId != null && loaded.any { it.unread } && store.markRead(thread, lastId)) {
                            loaded.filter { it.unread }.forEach { cancelIncomingNotification(context, it.id) }
                        }
                        loaded
                    }
                    messages = history
                } catch (_: SecurityException) {
                    messages = emptyList()
                    roleMayHaveChanged()
                } catch (_: SQLiteException) {
                    error = "Could not load the conversation."
                }
            }
        }
    }

    Inbox(
        conversations = conversations,
        messages = messages,
        selected = selected,
        composing = composing,
        sending = sending,
        error = error,
        nextAddress = handledRequest?.address.orEmpty(),
        nextBody = handledRequest?.body.orEmpty(),
        draftRevision = draftRevision,
        onSelect = {
            error = null
            messages = emptyList()
            selected = it
            composing = false
        },
        onCompose = {
            error = null
            handledRequest = null
            draftRevision++
            composing = true
        },
        onBack = {
            if (!sending) {
                error = null
                selected = null
                composing = false
                handledRequest = null
                messages = emptyList()
            }
        },
        onSend = { address, body ->
            if (!sending) {
                sending = true
                error = null
                scope.launch {
                    try {
                        val sent = withContext(Dispatchers.IO) { store.send(address, body) }
                        handledRequest = null
                        if (sent.id != selected?.id) messages = emptyList()
                        selected = sent
                        composing = false
                        draftRevision++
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
}

@Composable
private fun RoleScreen(available: Boolean, requestRole: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Box(
        Modifier.fillMaxSize().background(colors.background).padding(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(Modifier.widthIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(17.dp)) {
            Text("Glissend", color = colors.onBackground, style = type.displaySmall)
            Text(
                if (available) "Set Glissend as your default SMS app to read and send texts on this device."
                else "Android SMS is unavailable on this device or build.",
                color = colors.onSurfaceVariant,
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
