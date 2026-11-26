package dev.glissend.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

internal class ComposerFields(address: String = "", body: String = "") {
    val address = TextFieldState(address)
    val body = TextFieldState(body)
}

@Composable
internal fun Composer(
    selected: Conversation?,
    fields: ComposerFields?,
    sending: Boolean,
    error: String?,
    pickRecipient: (() -> Unit)?,
    onSend: (String, String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val localFields = remember(selected?.id) { ComposerFields(selected?.address.orEmpty()) }
    val editor = fields ?: localFields
    val address = editor.address
    val body = editor.body
    Column(Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 7.dp)) {
        if (selected == null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Field(
                    address, "Recipient number",
                    Modifier.weight(1f).padding(horizontal = 4.dp),
                    keyboardType = KeyboardType.Phone, singleLine = true, enabled = !sending,
                )
                if (pickRecipient != null) {
                    Box(
                        Modifier.size(48.dp).clip(CircleShape)
                            .clickable(enabled = !sending, onClick = pickRecipient),
                        contentAlignment = Alignment.Center,
                    ) {
                        Glyph(Symbol.Contact, "Choose recipient from contacts", colors.primary)
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Field(body, "Text message", Modifier.weight(1f).padding(start = 4.dp), enabled = !sending)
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
internal fun Field(
    state: TextFieldState,
    hint: String,
    modifier: Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = false,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.bodyLarge
    BasicTextField(
        state = state,
        enabled = enabled,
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
