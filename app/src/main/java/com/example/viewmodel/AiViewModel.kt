package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.model.NetworkSnapshot
import com.example.model.SenderNode
import com.example.model.ZeroBalanceProbeResult
import com.example.network.VpnRuntimeState
import com.example.util.Formatters
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

private const val AI_TAG = "AiViewModel"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES =
  listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
  )

data class AiChatMessage(
  val id: String = UUID.randomUUID().toString(),
  val isUser: Boolean,
  val text: String,
)

sealed interface AiStreamState {
  data object Idle : AiStreamState
  data object Loading : AiStreamState
  data class Streaming(val partialText: String) : AiStreamState
  data class Success(val text: String) : AiStreamState
  data class Error(val message: String) : AiStreamState
}

class AiViewModel : ViewModel() {

  private val sharedSystemInstruction =
    content {
      text(
        "You are the built-in Gemini assistant for AM Freenet, an Android peer-to-peer internet sharing and VPN app. " +
          "Give concise, practical, accurate guidance based on the user's question and live network/Sender telemetry when provided. " +
          "Keep answers clear and actionable."
      )
    }

  private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
    Firebase.ai.generativeModel(
      modelName = modelName,
      generationConfig =
        generationConfig {
          thinkingConfig = thinkingConfig {
            thinkingLevel = level
          }
        },
      systemInstruction = sharedSystemInstruction,
    )

  private val primaryModel by lazy {
    createModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
  }

  private val fallbackModel by lazy {
    createModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
  }

  private val chatHistory = mutableListOf<Content>()

  private val _messages = MutableStateFlow<List<AiChatMessage>>(emptyList())
  val messages: StateFlow<List<AiChatMessage>> = _messages.asStateFlow()

  private val _streamState = MutableStateFlow<AiStreamState>(AiStreamState.Idle)
  val streamState: StateFlow<AiStreamState> = _streamState.asStateFlow()

  private fun isTransientAiFailure(e: Exception): Boolean {
    if (e is RequestTimeoutException || e is QuotaExceededException) {
      return true
    }
    if (e is ServerException) {
      val message = e.message.orEmpty().lowercase()
      if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
        return false
      }
      return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
        TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
    }
    return false
  }

  private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
    try {
      return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
    } catch (e: TimeoutCancellationException) {
      currentCoroutineContext().ensureActive()
      Log.w(AI_TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      if (!isTransientAiFailure(e)) {
        throw e
      }
      Log.w(AI_TAG, "Primary model hit transient error; falling back", e)
    }
    return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
  }

  fun sendMessage(
    userPrompt: String,
    networkSnapshot: NetworkSnapshot,
    zeroBalanceProbe: ZeroBalanceProbeResult,
    senders: List<SenderNode>,
    vpnState: VpnRuntimeState,
  ) {
    val trimmed = userPrompt.trim()
    if (trimmed.isEmpty()) return
    if (_streamState.value is AiStreamState.Loading || _streamState.value is AiStreamState.Streaming) {
      return
    }

    _messages.value = _messages.value + AiChatMessage(isUser = true, text = trimmed)
    _streamState.value = AiStreamState.Loading

    val contextSummary =
      buildContextSnapshot(networkSnapshot, zeroBalanceProbe, senders, vpnState)
    val modelInput =
      if (chatHistory.isEmpty()) {
        "Live App Telemetry:\n$contextSummary\n\nUser Question: $trimmed"
      } else {
        "Updated Telemetry: Net=${if (networkSnapshot.connected) networkSnapshot.activeSource?.label ?: "Connected" else "Offline"}, " +
          "Ping=${Formatters.formatPing(networkSnapshot.pingMs)}, Senders=${senders.size}, " +
          "VPN=${if (vpnState.connected) vpnState.serverLabel else "Off"}\n\nUser Question: $trimmed"
      }

    viewModelScope.launch {
      try {
        val replyText =
          runWithFallback { model ->
            _streamState.value = AiStreamState.Loading
            val chat = model.startChat(history = chatHistory.toList())
            val accumulatedText = StringBuilder()
            chat.sendMessageStream(modelInput).collect { chunk ->
              val delta = chunk.text
              if (!delta.isNullOrEmpty()) {
                accumulatedText.append(delta)
                _streamState.value = AiStreamState.Streaming(accumulatedText.toString())
              }
            }
            accumulatedText.toString()
          }

        if (replyText.isNotBlank()) {
          chatHistory.add(content("user") { text(modelInput) })
          chatHistory.add(content("model") { text(replyText) })
          _messages.value = _messages.value + AiChatMessage(isUser = false, text = replyText)
          _streamState.value = AiStreamState.Success(replyText)
        } else {
          _streamState.value = AiStreamState.Error("Gemini returned an empty response.")
        }
      } catch (e: TimeoutCancellationException) {
        Log.e(AI_TAG, "Gemini request timed out after fallback attempt", e)
        _streamState.value = AiStreamState.Error("Request timed out. Please try again.")
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.e(AI_TAG, "Firebase AI Logic generation failed", e)
        _streamState.value =
          AiStreamState.Error(e.localizedMessage ?: "Failed to get response from Gemini.")
      }
    }
  }

  fun clearConversation() {
    chatHistory.clear()
    _messages.value = emptyList()
    _streamState.value = AiStreamState.Idle
  }

  private fun buildContextSnapshot(
    network: NetworkSnapshot,
    probe: ZeroBalanceProbeResult,
    senders: List<SenderNode>,
    vpn: VpnRuntimeState,
  ): String {
    val topSenders =
      senders.take(5).joinToString("\n") { s ->
        "- ${s.displayName} (${s.region}, ${s.parsedSource.label}): " +
          "up=${Formatters.formatSpeedMbps(s.uploadSpeedMbps)}, " +
          "ping=${Formatters.formatPing(s.pingMs)}, " +
          "remaining=${Formatters.formatBytes(s.remainingBytes)}, " +
          "slots=${s.activeReceivers}/${s.maxReceivers}, status=${s.effectiveStatus.label}"
      }.ifBlank { "- None online right now" }

    return """
      |Network: connected=${network.connected}, source=${network.activeSource?.label ?: "None"}, carrier=${network.carrierName}, down=${Formatters.formatSpeedMbps(network.downloadSpeedMbps)}, up=${Formatters.formatSpeedMbps(network.uploadSpeedMbps)}, ping=${Formatters.formatPing(network.pingMs)}, quality=${network.quality.label}
      |Zero-Balance Probe: ${probe.reachability.name} (${probe.message})
      |VPN Runtime: connected=${vpn.connected}, receiverTunnel=${vpn.isReceiverTunnel}, server=${vpn.serverLabel.ifBlank { "None" }}
      |Online Senders (${senders.size}):
      |$topSenders
    """.trimMargin()
  }
}
