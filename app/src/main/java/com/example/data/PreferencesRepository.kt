package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AppPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.amFreenetDataStore: DataStore<Preferences> by preferencesDataStore(
  name = "am_freenet_prefs"
)

class PreferencesRepository(private val context: Context) {
  private object Keys {
    val DISPLAY_NAME = stringPreferencesKey("display_name")
    val DARK_MODE = booleanPreferencesKey("dark_mode")
    val GATEWAY_BASE_URL = stringPreferencesKey("gateway_base_url")
    val RELAY_HOST = stringPreferencesKey("relay_host")
    val RELAY_PORT = intPreferencesKey("relay_port")
    val VPN_SERVER_ID = stringPreferencesKey("vpn_server_id")
    val CUSTOM_VPN_HOST = stringPreferencesKey("custom_vpn_host")
    val CUSTOM_VPN_PORT = intPreferencesKey("custom_vpn_port")
  }

  val preferences: Flow<AppPreferences> =
    context.amFreenetDataStore.data.map { prefs ->
      AppPreferences(
        displayName = prefs[Keys.DISPLAY_NAME] ?: "",
        darkMode = prefs[Keys.DARK_MODE] ?: false,
        gatewayBaseUrl = prefs[Keys.GATEWAY_BASE_URL] ?: "https://relay.amfreenet.net",
        relayHost = prefs[Keys.RELAY_HOST] ?: "relay.amfreenet.net",
        relayPort = prefs[Keys.RELAY_PORT] ?: 1080,
        vpnServerId = prefs[Keys.VPN_SERVER_ID] ?: "sg-1",
        customVpnHost = prefs[Keys.CUSTOM_VPN_HOST] ?: "",
        customVpnPort = prefs[Keys.CUSTOM_VPN_PORT] ?: 51820,
      )
    }

  suspend fun updateDisplayName(name: String) {
    context.amFreenetDataStore.edit { it[Keys.DISPLAY_NAME] = name.trim().take(40) }
  }

  suspend fun setDarkMode(enabled: Boolean) {
    context.amFreenetDataStore.edit { it[Keys.DARK_MODE] = enabled }
  }

  suspend fun updateGatewayEndpoints(
    gatewayBaseUrl: String,
    relayHost: String,
    relayPort: Int,
  ) {
    context.amFreenetDataStore.edit {
      it[Keys.GATEWAY_BASE_URL] = gatewayBaseUrl.trim()
      it[Keys.RELAY_HOST] = relayHost.trim()
      it[Keys.RELAY_PORT] = relayPort.coerceIn(1, 65535)
    }
  }

  suspend fun updateVpnSelection(
    serverId: String,
    customHost: String = "",
    customPort: Int = 51820,
  ) {
    context.amFreenetDataStore.edit {
      it[Keys.VPN_SERVER_ID] = serverId
      it[Keys.CUSTOM_VPN_HOST] = customHost.trim()
      it[Keys.CUSTOM_VPN_PORT] = customPort.coerceIn(1, 65535)
    }
  }
}
