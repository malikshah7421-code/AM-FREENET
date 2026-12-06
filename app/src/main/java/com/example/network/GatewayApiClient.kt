package com.example.network

import android.util.Log
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST

@JsonClass(generateAdapter = true)
data class BootstrapProbeResponse(
  val ok: Boolean = false,
  val carrierWhitelisted: Boolean = false,
  val region: String = "global",
  val timestampMs: Long = 0L,
)

@JsonClass(generateAdapter = true)
data class GatewaySenderDto(
  val senderId: String,
  val displayName: String,
  val region: String,
  val status: String,
  val networkSource: String,
  val uploadSpeedMbps: Double,
  val pingMs: Long,
  val quotaBytes: Long,
  val usedBytes: Long,
  val activeReceivers: Int,
  val maxReceivers: Int,
  val passwordProtected: Boolean,
  val relayEndpoint: String,
)

@JsonClass(generateAdapter = true)
data class GatewayVpnNodeDto(
  val id: String,
  val name: String,
  val country: String,
  val host: String,
  val port: Int,
  val protocol: String,
)

interface GatewayRestApi {
  @GET("bootstrap/probe")
  suspend fun bootstrapProbe(): BootstrapProbeResponse

  @GET("api/v1/senders")
  suspend fun listSenders(): List<GatewaySenderDto>

  @POST("api/v1/senders/heartbeat")
  suspend fun sendHeartbeat(@Body body: GatewaySenderDto): Map<String, Any>

  @GET("api/v1/vpn/servers")
  suspend fun listVpnServers(): List<GatewayVpnNodeDto>
}

class GatewayApiClient {
  private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()

  private val okHttp =
    OkHttpClient.Builder()
      .connectTimeout(4, TimeUnit.SECONDS)
      .readTimeout(6, TimeUnit.SECONDS)
      .build()

  private var activeWebSocket: WebSocket? = null

  private fun createApi(baseUrl: String): GatewayRestApi {
    val sanitized =
      baseUrl.trim().let { if (it.endsWith("/")) it else "$it/" }
    return Retrofit.Builder()
      .baseUrl(sanitized)
      .client(okHttp)
      .addConverterFactory(MoshiConverterFactory.create(moshi))
      .build()
      .create(GatewayRestApi::class.java)
  }

  suspend fun testGatewayReachable(baseUrl: String): Result<BootstrapProbeResponse> =
    withContext(Dispatchers.IO) {
      try {
        val resp = createApi(baseUrl).bootstrapProbe()
        Result.success(resp)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Result.failure(e)
      }
    }

  suspend fun fetchVpnServers(baseUrl: String): Result<List<GatewayVpnNodeDto>> =
    withContext(Dispatchers.IO) {
      try {
        Result.success(createApi(baseUrl).listVpnServers())
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Result.failure(e)
      }
    }

  fun connectWebSocket(
    baseUrl: String,
    onMessage: (String) -> Unit,
    onStateChanged: (Boolean) -> Unit,
  ) {
    disconnectWebSocket()
    val wsUrl =
      baseUrl
        .trim()
        .replace("https://", "wss://")
        .replace("http://", "ws://")
        .trimEnd('/') + "/ws"

    try {
      val request = Request.Builder().url(wsUrl).build()
      activeWebSocket =
        okHttp.newWebSocket(
          request,
          object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
              onStateChanged(true)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
              onMessage(text)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
              onStateChanged(false)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
              Log.d(TAG, "Gateway WS offline: ${t.message}")
              onStateChanged(false)
            }
          },
        )
    } catch (e: Exception) {
      Log.d(TAG, "Gateway WS connect error: ${e.message}")
      onStateChanged(false)
    }
  }

  fun disconnectWebSocket() {
    activeWebSocket?.close(1000, "Client closed")
    activeWebSocket = null
  }

  companion object {
    private const val TAG = "GatewayApiClient"
  }
}
