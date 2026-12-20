package dev.glissend.ui

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal class ComposerFields(
    address: String = "",
    body: String = "",
    val forceMms: Boolean = false,
    photo: Uri? = null,
) {
    var photo by mutableStateOf(photo)
    val address = TextFieldState(address)
    val body = TextFieldState(body)
}

private val FreezeComposerInput = InputTransformation { revertAllChanges() }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Composer(
    selected: Conversation?,
    fields: ComposerFields?,
    active: Boolean,
    sending: Boolean,
    error: String?,
    pickRecipient: (() -> Unit)?,
    pickPhoto: (() -> Unit)?,
    compact: Boolean,
    onResumeKeyboard: (() -> Unit)?,
    onSend: (String, String, Boolean) -> Unit,
) {
    val colours = MaterialTheme.colorScheme
    val localFields = remember(selected?.id) { ComposerFields(selected?.address.orEmpty()) }
    val editor = fields ?: localFields
    val address = editor.address
    val body = editor.body
    val keyboardVisible = WindowInsets.isImeVisible
    val keyboard = LocalSoftwareKeyboardController.current
    val bodyFocus = remember { FocusRequester() }
    val resumeKeyboard = onResumeKeyboard != null
    LaunchedEffect(resumeKeyboard, sending) {
        if (!sending && onResumeKeyboard != null) {
            if (bodyFocus.requestFocus()) keyboard?.show()
            onResumeKeyboard()
        }
    }
    val recipient = address.text.toString().trimEnd()
    val group = ',' in recipient
    val photo = editor.photo
    val mms = group || selected?.mmsReplySubscription != null || editor.forceMms || photo != null
    val canSend = recipient.isNotBlank() && !recipient.endsWith(',') && (body.text.isNotBlank() || photo != null) && !sending
    val sendLabel = when {
        group -> "Send group MMS"
        selected?.mmsReplySubscription != null -> "Send MMS to sender"
        mms -> "Send MMS"
        else -> "Send text message"
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 7.dp)) {
        if (selected == null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Field(
                    address, "Recipient number",
                    Modifier.weight(1f).padding(horizontal = 4.dp),
                    keyboardType = KeyboardType.Phone, singleLine = true, enabled = active,
                    placeholder = if (compact) "Number" else "Recipient number",
                    inputTransformation = FreezeComposerInput.takeIf { sending },
                )
                if (pickRecipient != null) {
                    Box(
                        Modifier.size(48.dp).clip(CircleShape)
                            .clickable(enabled = !sending && recipient.isNotBlank() && !recipient.endsWith(',')) {
                                address.setTextAndPlaceCursorAtEnd("$recipient, ")
                            }
                            .semantics { contentDescription = "Add another recipient" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("+", color = colours.primary, style = MaterialTheme.typography.headlineSmall)
                    }
                    Box(
                        Modifier.size(48.dp).clip(CircleShape)
                            .clickable(enabled = !sending, onClick = pickRecipient),
                        contentAlignment = Alignment.Center,
                    ) {
                        Glyph(Symbol.Contact, "Choose recipient from contacts", colours.primary)
                    }
                }
            }
        }
        AnimatedVisibility(
            visible = photo != null,
            enter = expandVertically(spring(dampingRatio = 0.78f, stiffness = 420f)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(150)) + fadeOut(tween(120)),
        ) {
            if (photo != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(48.dp).clip(CircleShape)) {
                        DraftMmsImage(photo)
                    }
                    Text("Photo attached", Modifier.weight(1f).padding(horizontal = 8.dp), style = MaterialTheme.typography.labelMedium)
                    TextButton(enabled = !sending, onClick = { editor.photo = null }) { Text("Remove photo") }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (pickPhoto != null) Box(
                Modifier.size(48.dp).clip(CircleShape).clickable(enabled = !sending, onClick = pickPhoto),
                contentAlignment = Alignment.Center,
            ) {
                Glyph(Symbol.Photo, "Attach photo", colours.primary)
            }
            Field(
                body, "Text message", Modifier.weight(1f).padding(start = 4.dp).focusRequester(bodyFocus),
                enabled = active,
                placeholder = if (compact) "Message" else "Text message",
                inputTransformation = FreezeComposerInput.takeIf { sending },
            )
            val sendBg by animateColorAsState(
                targetValue = colours.primary.copy(alpha = if (canSend) 1f else 0.3f),
                animationSpec = tween(200),
                label = "Send background",
            )
            val sendInteraction = remember { MutableInteractionSource() }
            val sendPressed by sendInteraction.collectIsPressedAsState()
            val sendScale by animateFloatAsState(
                targetValue = if (sendPressed && canSend) 0.88f else 1f,
                animationSpec = spring(dampingRatio = 0.65f, stiffness = 480f),
                label = "Send scale",
            )
            Box(
                Modifier.size(48.dp)
                    .graphicsLayer {
                        scaleX = sendScale
                        scaleY = sendScale
                    }
                    .clip(CircleShape)
                    .background(sendBg)
                    .clickable(interactionSource = sendInteraction, indication = null, enabled = canSend) {
                        onSend(recipient, body.text.toString(), keyboardVisible)
                    },
                contentAlignment = Alignment.Center,
            ) { Glyph(Symbol.Send, sendLabel, colours.onPrimary) }
        }
        AnimatedVisibility(
            visible = mms,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Text(
                if (group) "Group MMS" else "MMS",
                Modifier.padding(start = 4.dp, bottom = 5.dp),
                color = colours.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium,
            )
        }
        AnimatedVisibility(
            visible = error != null,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            if (error != null) {
                Text(error, Modifier.padding(start = 4.dp, bottom = 5.dp), color = colours.error, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
internal fun Field(
    state: TextFieldState,
    hint: String,
    modifier: Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = false,
    enabled: Boolean = true,
    placeholder: String = hint,
    placeholderColour: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    inputTransformation: InputTransformation? = null,
) {
    val colours = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.bodyLarge
    BasicTextField(
        state = state,
        enabled = enabled,
        inputTransformation = inputTransformation,
        modifier = modifier.sizeIn(minHeight = 46.dp).semantics { contentDescription = hint },
        textStyle = style.copy(color = colours.onSurface),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        lineLimits = if (singleLine) TextFieldLineLimits.SingleLine else TextFieldLineLimits.MultiLine(maxHeightInLines = 5),
        cursorBrush = SolidColor(colours.primary),
        decorator = { input ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (state.text.isEmpty()) Text(
                    placeholder, color = placeholderColour, style = style,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                input()
            }
        },
    )
}
