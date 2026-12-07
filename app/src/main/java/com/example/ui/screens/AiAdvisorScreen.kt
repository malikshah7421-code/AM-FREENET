package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.model.NetworkSnapshot
import com.example.model.SenderNode
import com.example.model.ZeroBalanceProbeResult
import com.example.network.VpnRuntimeState
import com.example.ui.theme.AccentElectricBlue
import com.example.ui.theme.AccentRoyalViolet
import com.example.ui.theme.StatusCrimson
import com.example.ui.theme.StatusCrimsonBg
import com.example.viewmodel.AiChatMessage
import com.example.viewmodel.AiStreamState

@Composable
fun AiAdvisorScreen(
  messages: List<AiChatMessage>,
  streamState: AiStreamState,
  networkSnapshot: NetworkSnapshot,
  zeroBalanceProbe: ZeroBalanceProbeResult,
  senders: List<SenderNode>,
  vpnState: VpnRuntimeState,
  onSendMessage: (String) -> Unit,
  onClearChat: () -> Unit,
) {
  var promptText by rememberSaveable { mutableStateOf("") }
  val listState = rememberLazyListState()
  val isGenerating = streamState is AiStreamState.Loading || streamState is AiStreamState.Streaming

  val quickPrompts =
    listOf(
      "Analyze my current network & ping",
      "Which Sender should I connect to?",
      "Help troubleshoot zero-balance connection",
      "Suggest safe bandwidth quota for sharing",
    )

  LaunchedEffect(messages.size, (streamState as? AiStreamState.Streaming)?.partialText?.length) {
    val total = messages.size + if (isGenerating) 1 else 0
    if (total > 0) {
      listState.animateScrollToItem(total - 1)
    }
  }

  Column(
    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    // Header
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(
          shape = CircleShape,
          color = AccentRoyalViolet.copy(alpha = 0.16f),
          modifier = Modifier.size(44.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.Default.AutoAwesome,
              contentDescription = "Gemini AI",
              tint = AccentRoyalViolet,
              modifier = Modifier.size(24.dp),
            )
          }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column {
          Text(
            text = "Gemini Network Advisor",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = AccentRoyalViolet,
          )
          Text(
            text = "Live diagnostics, Sender matching & VPN guidance",
            style = MaterialTheme.typography.bodySmall,
            color = AccentElectricBlue,
          )
        }
      }
      if (messages.isNotEmpty() && !isGenerating) {
        IconButton(
          onClick = onClearChat,
          modifier = Modifier.testTag("ai_clear_chat_button"),
        ) {
          Icon(
            imageVector = Icons.Default.DeleteOutline,
            contentDescription = "Clear conversation",
          )
        }
      }
    }

    // Quick Prompts Strip
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      quickPrompts.forEach { suggestion ->
        AssistChip(
          onClick = { if (!isGenerating) onSendMessage(suggestion) },
          label = { Text(suggestion) },
          enabled = !isGenerating,
        )
      }
    }

    // Conversation Area
    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
      if (messages.isEmpty() && streamState is AiStreamState.Idle) {
        Card(
          modifier = Modifier.fillMaxWidth().align(Alignment.Center),
          shape = RoundedCornerShape(18.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
        ) {
          Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = "Ask Gemini about AM Freenet",
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.primary,
            )
            Text(
              text =
                "Gemini can inspect your live carrier signal (${networkSnapshot.carrierName}), " +
                  "${senders.size} online Senders, zero-balance probe (${zeroBalanceProbe.reachability.name}), " +
                  "and VPN tunnel (${if (vpnState.connected) vpnState.serverLabel else "Inactive"}) to give tailored advice.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      } else {
        LazyColumn(
          state = listState,
          modifier = Modifier.fillMaxSize(),
          contentPadding = PaddingValues(vertical = 4.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          items(messages, key = { it.id }) { msg ->
            ChatBubble(message = msg)
          }

          if (streamState is AiStreamState.Loading) {
            item {
              Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                Text(
                  text = "Gemini is thinking...",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          } else if (streamState is AiStreamState.Streaming) {
            item {
              ChatBubble(
                message = AiChatMessage(id = "streaming", isUser = false, text = streamState.partialText)
              )
            }
          }
        }
      }
    }

    // Error Banner
    if (streamState is AiStreamState.Error) {
      Card(
        colors = CardDefaults.cardColors(containerColor = StatusCrimsonBg),
        modifier = Modifier.fillMaxWidth().testTag("ai_error_card"),
        shape = RoundedCornerShape(12.dp),
      ) {
        Text(
          text = streamState.message,
          color = StatusCrimson,
          style = MaterialTheme.typography.bodyMedium,
          modifier = Modifier.padding(12.dp),
        )
      }
    }

    // Prompt Input Row
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      OutlinedTextField(
        value = promptText,
        onValueChange = { promptText = it },
        placeholder = { Text("Ask Gemini anything...") },
        modifier = Modifier.weight(1f).testTag("ai_prompt_input"),
        shape = RoundedCornerShape(14.dp),
        maxLines = 3,
        enabled = !isGenerating,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
        keyboardActions =
          KeyboardActions(
            onSend = {
              if (promptText.isNotBlank() && !isGenerating) {
                onSendMessage(promptText)
                promptText = ""
              }
            }
          ),
      )
      Surface(
        shape = RoundedCornerShape(14.dp),
        color =
          if (promptText.isNotBlank() && !isGenerating) {
            MaterialTheme.colorScheme.primary
          } else {
            MaterialTheme.colorScheme.surfaceVariant
          },
      ) {
        IconButton(
          onClick = {
            if (promptText.isNotBlank() && !isGenerating) {
              onSendMessage(promptText)
              promptText = ""
            }
          },
          enabled = promptText.isNotBlank() && !isGenerating,
          modifier = Modifier.size(52.dp).testTag("ai_send_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.Send,
            contentDescription = "Send prompt",
            tint =
              if (promptText.isNotBlank() && !isGenerating) {
                MaterialTheme.colorScheme.onPrimary
              } else {
                MaterialTheme.colorScheme.onSurfaceVariant
              },
          )
        }
      }
    }
  }
}

@Composable
private fun ChatBubble(message: AiChatMessage) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = if (message.isUser) Arrangement.End else Arrangement.Start,
  ) {
    Card(
      modifier = Modifier.widthIn(max = 520.dp),
      shape = RoundedCornerShape(16.dp),
      colors =
        CardDefaults.cardColors(
          containerColor =
            if (message.isUser) {
              MaterialTheme.colorScheme.primaryContainer
            } else {
              MaterialTheme.colorScheme.surfaceVariant
            }
        ),
    ) {
      Text(
        text = message.text,
        style = MaterialTheme.typography.bodyMedium,
        color =
          if (message.isUser) {
            MaterialTheme.colorScheme.onPrimaryContainer
          } else {
            MaterialTheme.colorScheme.onSurfaceVariant
          },
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
      )
    }
  }
}
