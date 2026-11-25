package dev.glissend.sms

import android.content.Context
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
import dev.glissend.ui.Conversation
import dev.glissend.ui.Inbox
import dev.glissend.ui.TextMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class ComposeRequest(val address: String, val body: String, val sequence: Long)

@Composable
internal fun LiveInbox(
    context: Context,
    hasRole: Boolean,
    available: Boolean,
    request: ComposeRequest?,
    requestRole: () -> Unit,
    requestNotifications: () -> Unit,
    roleMayHaveChanged: () -> Unit,
) {
    if (!hasRole) {
        RoleScreen(available, requestRole)
        return
    }

    val scope = rememberCoroutineScope()
    val store = remember(context) { SmsStore(context) }
    var conversations by remember { mutableStateOf(emptyList<Conversation>()) }
    var messages by remember { mutableStateOf(emptyList<TextMessage>()) }
    var selected by remember { mutableStateOf<Conversation?>(null) }
    var composing by remember { mutableStateOf(request != null) }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var handledRequest by remember { mutableStateOf<ComposeRequest?>(null) }
    var draftRevision by remember { mutableIntStateOf(0) }
    var permissionAsked by remember { mutableStateOf(false) }

    LaunchedEffect(request) {
        if (request != null) {
            selected = null
            messages = emptyList()
            handledRequest = request
            composing = true
            draftRevision++
        }
    }

    LaunchedEffect(Unit) {
        if (!permissionAsked) {
            permissionAsked = true
            requestNotifications()
        }
    }

    LaunchedEffect(store) {
        store.changes().collectLatest {
            try {
                conversations = withContext(Dispatchers.IO) { store.conversations() }
            } catch (_: SecurityException) {
                conversations = emptyList()
                roleMayHaveChanged()
            }
        }
    }

    LaunchedEffect(selected?.id) {
        val thread = selected?.id ?: return@LaunchedEffect
        store.changes().collectLatest {
            try {
                messages = withContext(Dispatchers.IO) {
                    val history = store.messages(thread)
                    if (history.isNotEmpty()) store.markRead(thread)
                    history
                }
                cancelIncomingNotification(context, thread)
            } catch (_: SecurityException) {
                messages = emptyList()
                roleMayHaveChanged()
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
