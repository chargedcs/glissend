package dev.glissend.ui

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeSourceRetention
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

internal data class Conversation(
    val id: Long,
    val address: String,
    val title: String,
    val preview: String,
    val time: Long,
    val unread: Boolean = false,
)

internal data class TextMessage(
    val id: Long,
    val body: String,
    val time: Long,
    val outgoing: Boolean,
    val status: String? = null,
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
    onSend: (address: String, body: String) -> Unit,
    sending: Boolean = false,
    error: String? = null,
    nextAddress: String = "",
    nextBody: String = "",
    draftRevision: Int = 0,
) {
    var searching by remember { mutableStateOf(false) }
    val queryState = remember { TextFieldState() }
    val query = queryState.text.toString()
    val threadOpen = composing || selected != null
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    BackHandler(threadOpen || searching) {
        if (threadOpen) onBack() else {
            searching = false
            queryState.clearText()
        }
    }

    key(selected?.id) {
        val haze = rememberHazeState()
        val input = remember(haze) {
            HazeInput.Sources(state = haze, retention = HazeSourceRetention.ClearWhenUnavailable)
        }

        Box(Modifier.fillMaxSize().background(colors.background)) {
            Box(Modifier.fillMaxSize().hazeSource(haze)) {
                Atmosphere(Modifier.fillMaxSize())
                if (threadOpen) {
                    Thread(messages, Modifier.fillMaxSize().navigationBarsPadding().imePadding(), topInset + 163.dp)
                } else {
                    val filtered = remember(conversations, query) {
                        conversations.filter {
                            query.isBlank() || it.title.contains(query, ignoreCase = true) ||
                                it.address.contains(query, ignoreCase = true) || it.preview.contains(query, ignoreCase = true)
                        }
                    }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().navigationBarsPadding(),
                        contentPadding = PaddingValues(start = 21.dp, end = 21.dp, top = topInset + 172.dp, bottom = 100.dp),
                    ) {
                        item {
                            Row(
                                Modifier.fillMaxWidth().padding(start = 7.dp, end = 7.dp, bottom = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(if (searching) "Search results" else "Conversations", color = colors.onSurfaceVariant, style = type.labelMedium)
                                Text(filtered.size.toString(), color = colors.onSurfaceVariant, style = type.labelMedium)
                            }
                        }
                        if (filtered.isEmpty()) item {
                            Text(
                                if (searching) "No matching conversations" else "No conversations yet",
                                color = colors.onBackground,
                                style = type.titleMedium,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                        items(filtered, key = { it.id }) { conversation ->
                            ConversationRow(conversation) { onSelect(conversation) }
                            Spacer(Modifier.height(5.dp))
                        }
                    }
                }
            }

            Box(
                Modifier.fillMaxWidth().height(topInset + 120.dp).align(Alignment.TopCenter)
                    .background(Brush.verticalGradient(listOf(colors.background.copy(alpha = 0.96f), colors.background.copy(alpha = 0.82f), Color.Transparent))),
            )
            Column(
                Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding()
                    .padding(start = 24.dp, end = 24.dp, top = 17.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (threadOpen) {
                        GlassSurface(input, Modifier.size(49.dp), onClick = onBack) { Glyph(Symbol.Back, "Back") }
                        Spacer(Modifier.width(13.dp))
                    } else {
                        GlassSurface(input, Modifier.size(42.dp), tint = colors.primary.copy(alpha = 0.14f)) {
                            Glyph(Symbol.Mark, null, colors.primary)
                        }
                        Spacer(Modifier.width(10.dp))
                        Text("Glissend", color = colors.onBackground, style = type.titleMedium)
                    }
                    if (threadOpen) {
                        Text(
                            selected?.title ?: "New message",
                            color = colors.onBackground,
                            style = type.headlineSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.semantics { heading() },
                        )
                    }
                }
                if (!threadOpen) {
                    Spacer(Modifier.height(17.dp))
                    Text(
                        "Messages",
                        style = type.displaySmall,
                        color = colors.onBackground,
                        modifier = Modifier.semantics { heading() },
                    )
                }
            }

            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().imePadding()
                    .padding(horizontal = 21.dp, vertical = 12.dp),
            ) {
                GlassSurface(
                    input = input,
                    modifier = Modifier.fillMaxWidth().animateContentSize(
                        spring(dampingRatio = 0.84f, stiffness = Spring.StiffnessMediumLow),
                        alignment = Alignment.BottomEnd,
                    ),
                    tint = colors.surface.copy(alpha = 0.34f),
                    shape = RoundedCornerShape(29.dp),
                ) {
                    AnimatedContent(
                        targetState = when { threadOpen -> 2; searching -> 1; else -> 0 },
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        contentAlignment = Alignment.BottomEnd,
                        label = "Composer",
                    ) { mode ->
                        when (mode) {
                            2 -> key(draftRevision) {
                                Composer(selected, nextAddress, nextBody, sending, error, onSend)
                            }
                            1 -> Row(
                                Modifier.fillMaxWidth().padding(start = 17.dp, end = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Glyph(Symbol.Search, null, colors.onSurfaceVariant)
                                Field(
                                    queryState, "Search conversations",
                                    Modifier.weight(1f).padding(start = 10.dp), singleLine = true,
                                )
                                Box(
                                    Modifier.size(48.dp).clip(CircleShape).clickable {
                                        queryState.clearText()
                                        searching = false
                                    },
                                    contentAlignment = Alignment.Center,
                                ) { Glyph(Symbol.Close, "Close search", colors.onBackground) }
                            }
                            else -> Row(
                                Modifier.fillMaxWidth().padding(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    Modifier.weight(1f).sizeIn(minHeight = 49.dp).clip(GlassPill)
                                        .clickable { searching = true }.padding(horizontal = 13.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Glyph(Symbol.Search, null, colors.onSurfaceVariant)
                                    Spacer(Modifier.width(10.dp))
                                    Text("Search", style = type.bodyLarge, color = colors.onSurfaceVariant)
                                }
                                GlassSurface(input, tint = colors.primary.copy(alpha = 0.22f), onClick = onCompose) {
                                    Row(
                                        Modifier.padding(horizontal = 15.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Glyph(Symbol.Compose, null, colors.primary)
                                        Spacer(Modifier.width(8.dp))
                                        Text("New message", style = type.titleMedium, color = colors.onBackground)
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
    val colors = MaterialTheme.colorScheme
    val night = colors.background.red < 0.3f
    val top = if (night) Color(0xFF1B4670) else Color(0xFFB0CDE7)
    val lower = if (night) Color(0xFF15534F) else Color(0xFFB5E5DF)
    Canvas(modifier) {
        drawRect(Brush.radialGradient(listOf(top, Color.Transparent), Offset(size.width * 0.88f, size.height * 0.07f), size.width * 0.94f))
        drawRect(Brush.radialGradient(listOf(lower, Color.Transparent), Offset(size.width * 0.18f, size.height * 0.91f), size.width * 0.9f))
    }
}

@Composable
private fun ConversationRow(conversation: Conversation, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val hue = remember(conversation.address) {
        listOf(Color(0xFF93D9CB), Color(0xFF99BCED), Color(0xFFCAB7EA), Color(0xFFFFCAA8), Color(0xFFA5D7EA))[
            (conversation.address.hashCode() and Int.MAX_VALUE) % 5
        ]
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
            .background(colors.surface.copy(alpha = if (conversation.unread) 0.64f else 0.27f))
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val initials = remember(conversation.title) {
            conversation.title.split(' ').filter { it.isNotBlank() }.take(2)
                .joinToString("") { it.take(1).uppercase() }
        }
        Box(
            Modifier.size(48.dp).clip(CircleShape)
                .background(Brush.linearGradient(listOf(hue, hue.copy(alpha = 0.61f)))),
            contentAlignment = Alignment.Center,
        ) {
            Text(initials, color = Color(0xFF13293B), style = type.titleMedium)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(conversation.title, color = colors.onBackground, style = type.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(conversation.preview, color = colors.onSurfaceVariant, style = type.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(timeLabel(conversation.time), color = colors.onSurfaceVariant, style = type.labelMedium, maxLines = 1)
            if (conversation.unread) {
                Spacer(Modifier.height(6.dp))
                Box(Modifier.size(7.dp).clip(CircleShape).background(colors.primary).semantics { contentDescription = "Unread" })
            }
        }
    }
}

@Composable
private fun Thread(messages: List<TextMessage>, modifier: Modifier, headerHeight: androidx.compose.ui.unit.Dp) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    LazyColumn(
        modifier,
        reverseLayout = true,
        contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = headerHeight - 73.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(messages, key = { it.id }) { message ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = if (message.outgoing) Arrangement.End else Arrangement.Start,
            ) {
                Column(horizontalAlignment = if (message.outgoing) Alignment.End else Alignment.Start) {
                    val shape = if (message.outgoing) RoundedCornerShape(20.dp, 20.dp, 5.dp, 20.dp)
                    else RoundedCornerShape(20.dp, 20.dp, 20.dp, 5.dp)
                    SelectionContainer {
                        Text(
                            message.body,
                            Modifier.widthIn(max = 305.dp).clip(shape)
                                .background(if (message.outgoing) colors.primary else colors.surface)
                                .padding(horizontal = 15.dp, vertical = 10.dp),
                            color = if (message.outgoing) colors.onPrimary else colors.onSurface,
                            style = type.bodyLarge,
                        )
                    }
                    Text(
                        message.status?.let { "${timeLabel(message.time)} · $it" } ?: timeLabel(message.time),
                        Modifier.padding(horizontal = 4.dp, vertical = 3.dp),
                        color = colors.onSurfaceVariant,
                        style = type.labelMedium,
                    )
                }
            }
        }
    }
}

@Composable
private fun Composer(
    selected: Conversation?,
    nextAddress: String,
    nextBody: String,
    sending: Boolean,
    error: String?,
    onSend: (String, String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val address = remember(nextAddress, selected?.id) { TextFieldState(selected?.address ?: nextAddress) }
    val body = remember(nextBody, selected?.id) { TextFieldState(if (selected == null) nextBody else "") }
    Column(Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 7.dp)) {
        if (selected == null) {
            Field(
                address, "Recipient number",
                Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                keyboardType = KeyboardType.Phone, singleLine = true,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Field(body, "Text message", Modifier.weight(1f).padding(start = 4.dp))
            Box(
                Modifier.size(48.dp).clip(CircleShape)
                    .background(colors.primary.copy(alpha = if (body.text.isNotBlank() && !sending) 1f else 0.3f))
                    .clickable(enabled = address.text.isNotBlank() && body.text.isNotBlank() && !sending) {
                        onSend(address.text.toString(), body.text.toString())
                    },
                contentAlignment = Alignment.Center,
            ) { Glyph(Symbol.Send, "Send text message", colors.onPrimary) }
        }
        if (error != null) {
            Text(error, Modifier.padding(start = 4.dp, bottom = 5.dp), color = colors.error, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun Field(
    state: TextFieldState,
    hint: String,
    modifier: Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.bodyLarge
    BasicTextField(
        state = state,
        modifier = modifier.sizeIn(minHeight = 46.dp).semantics { contentDescription = hint },
        textStyle = style.copy(color = colors.onSurface),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        lineLimits = if (singleLine) TextFieldLineLimits.SingleLine else TextFieldLineLimits.MultiLine(maxHeightInLines = 5),
        cursorBrush = SolidColor(colors.primary),
        decorator = { input ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (state.text.isEmpty()) Text(hint, color = colors.onSurfaceVariant, style = style)
                input()
            }
        },
    )
}

@Composable
private fun timeLabel(milliseconds: Long): String =
    DateUtils.getRelativeTimeSpanString(milliseconds, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()

private enum class Symbol { Mark, Search, Compose, Back, Close, Send }

@Composable
private fun Glyph(symbol: Symbol, label: String?, color: Color = MaterialTheme.colorScheme.onSurface) {
    val semantics = if (label == null) Modifier else Modifier.semantics { contentDescription = label }
    Canvas(Modifier.size(22.dp).then(semantics)) {
        val u = size.width / 24f
        fun pos(x: Float, y: Float) = Offset(x * u, y * u)
        val stroke = 1.8f * u
        fun line(x: Float, y: Float, xx: Float, yy: Float) =
            drawLine(color, pos(x, y), pos(xx, yy), stroke, StrokeCap.Round)
        when (symbol) {
            Symbol.Mark -> {
                drawOval(color, pos(2.8f, 4f), Size(18.4f * u, 14f * u), style = Stroke(stroke))
                line(6f, 16f, 4.5f, 20.5f)
                line(4.5f, 20.5f, 10f, 18f)
                line(9f, 12f, 15f, 10f)
            }
            Symbol.Search -> {
                drawCircle(color, 5.5f * u, pos(10.5f, 10.5f), style = Stroke(stroke))
                line(15f, 15f, 20f, 20f)
            }
            Symbol.Compose -> {
                drawRoundRect(color, pos(4f, 6f), Size(14f * u, 14f * u), androidx.compose.ui.geometry.CornerRadius(3 * u), style = Stroke(stroke))
                rotate(-39f, pos(15f, 8f)) { line(11.5f, 8f, 21f, 8f) }
            }
            Symbol.Back -> {
                line(18f, 12f, 6f, 12f)
                line(6f, 12f, 11f, 7f)
                line(6f, 12f, 11f, 17f)
            }
            Symbol.Close -> {
                line(7f, 7f, 17f, 17f)
                line(17f, 7f, 7f, 17f)
            }
            Symbol.Send -> {
                line(12f, 18f, 12f, 6f)
                line(12f, 6f, 7f, 11f)
                line(12f, 6f, 17f, 11f)
            }
        }
    }
}
