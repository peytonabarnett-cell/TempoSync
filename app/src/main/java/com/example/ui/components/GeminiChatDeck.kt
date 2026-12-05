package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.model.AiControllerState
import com.example.model.ChatMessage
import com.example.model.StudioUiState
import com.example.ui.theme.AiTeal
import com.example.ui.theme.AiViolet
import com.example.ui.theme.DeckInputBg
import com.example.ui.theme.ElevatedDeck
import com.example.ui.theme.ErrorCrimson
import com.example.ui.theme.GraphiteSurface
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SuccessEmerald
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

private val PRESET_COMMANDS = listOf(
    "Set all three speed dots to 0.98x",
    "Speed up the middle dot by 0.01x",
    "Nudge Track B left by 0.05 seconds",
    "Rotate Track B -90 degrees",
    "Turn Keep Pitch off"
)

@Composable
fun GeminiChatDeck(
    state: StudioUiState,
    onSendCommand: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val isThinking = state.aiState is AiControllerState.Thinking

    LaunchedEffect(state.chatMessages.size) {
        if (state.chatMessages.isNotEmpty()) {
            listState.animateScrollToItem(state.chatMessages.lastIndex)
        }
    }

    fun submitCurrent() {
        val trimmed = inputText.trim()
        if (trimmed.isNotEmpty() && !isThinking) {
            onSendCommand(trimmed)
            inputText = ""
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = GraphiteSurface,
        border = androidx.compose.foundation.BorderStroke(1.dp, HairlineBorder)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                Brush.linearGradient(listOf(AiViolet, AiTeal))
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = "Gemini AI Studio Controller",
                            tint = ObsidianBg,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "GEMINI AI CONTROLLER",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = "Commands update speed curve, sync & rotations live",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                }
            }

            // Quick Command Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PRESET_COMMANDS.forEachIndexed { idx, cmd ->
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = ElevatedDeck,
                        border = androidx.compose.foundation.BorderStroke(1.dp, AiViolet.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .clickable(enabled = !isThinking) { onSendCommand(cmd) }
                            .testTag("ai_preset_chip_$idx")
                    ) {
                        Text(
                            text = cmd,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextPrimary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // Message History
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 140.dp, max = 240.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(DeckInputBg)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(state.chatMessages, key = { it.id }) { msg ->
                    ChatBubbleItem(msg = msg)
                }

                if (isThinking) {
                    item(key = "thinking_indicator") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(4.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                color = AiViolet,
                                strokeWidth = 2.dp
                            )
                            Text(
                                text = "Gemini is updating studio controls...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = AiViolet
                            )
                        }
                    }
                }
            }

            // Prompt Input Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = {
                        Text(
                            text = "e.g. Set all three speed dots to 0.98x",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted
                        )
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AiViolet,
                        unfocusedBorderColor = HairlineBorder,
                        focusedContainerColor = DeckInputBg,
                        unfocusedContainerColor = DeckInputBg,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        cursorColor = AiViolet
                    ),
                    shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { submitCurrent() }),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ai_chat_input")
                )

                FilledIconButton(
                    onClick = { submitCurrent() },
                    enabled = inputText.isNotBlank() && !isThinking,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = AiViolet,
                        contentColor = ObsidianBg,
                        disabledContainerColor = HairlineBorder,
                        disabledContentColor = TextMuted
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(48.dp)
                        .testTag("ai_chat_send_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send command to Gemini AI"
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatBubbleItem(msg: ChatMessage) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (msg.isUser) Alignment.End else Alignment.Start
    ) {
        val bubbleBg = when {
            msg.isError -> ErrorCrimson.copy(alpha = 0.16f)
            msg.isUser -> AiViolet.copy(alpha = 0.22f)
            else -> ElevatedDeck
        }
        val borderColor = when {
            msg.isError -> ErrorCrimson.copy(alpha = 0.6f)
            msg.isUser -> AiViolet.copy(alpha = 0.5f)
            else -> HairlineBorder
        }

        Column(
            modifier = Modifier
                .widthIn(max = 320.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(bubbleBg)
                .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = msg.text,
                style = MaterialTheme.typography.bodyMedium,
                color = if (msg.isError) ErrorCrimson else TextPrimary
            )

            if (!msg.appliedSummary.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = SuccessEmerald.copy(alpha = 0.14f),
                    border = androidx.compose.foundation.BorderStroke(
                        0.5.dp,
                        SuccessEmerald.copy(alpha = 0.55f)
                    )
                ) {
                    Text(
                        text = "Applied: ${msg.appliedSummary}",
                        style = MaterialTheme.typography.labelSmall,
                        color = SuccessEmerald,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                }
            }
        }
    }
}
