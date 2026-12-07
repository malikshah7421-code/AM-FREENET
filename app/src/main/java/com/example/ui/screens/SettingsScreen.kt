package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.model.AppPreferences
import com.example.ui.theme.AccentElectricBlue
import com.example.ui.theme.AccentRoyalViolet
import com.example.ui.theme.AccentTeal
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusCrimson

@Composable
fun SettingsScreen(
  preferences: AppPreferences,
  gatewayStatus: String,
  onSaveDisplayName: (String) -> Unit,
  onToggleDarkMode: (Boolean) -> Unit,
  onSaveGatewaySettings: (String, String, Int) -> Unit,
  onTestGateway: () -> Unit,
  onSignOut: () -> Unit,
) {
  var nameInput by remember(preferences.displayName) { mutableStateOf(preferences.displayName) }
  var gatewayUrl by remember(preferences.gatewayBaseUrl) { mutableStateOf(preferences.gatewayBaseUrl) }
  var relayHost by remember(preferences.relayHost) { mutableStateOf(preferences.relayHost) }
  var relayPort by remember(preferences.relayPort) { mutableStateOf(preferences.relayPort.toString()) }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    item {
      Column {
        Text("Settings", style = MaterialTheme.typography.headlineMedium, color = StatusAmber)
        Text("AM FREENET by Mr AM ♥", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }

    item {
      Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, AccentElectricBlue.copy(alpha = 0.35f)),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Text("Profile & Display Name", style = MaterialTheme.typography.titleMedium, color = AccentElectricBlue)
          OutlinedTextField(
            value = nameInput,
            onValueChange = { nameInput = it },
            label = { Text("Display Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("settings_display_name_input"),
          )
          Button(
            onClick = { onSaveDisplayName(nameInput) },
            modifier = Modifier.testTag("save_display_name_button"),
          ) {
            Text("Save Display Name")
          }
        }
      }
    }

    item {
      Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, AccentRoyalViolet.copy(alpha = 0.35f)),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(16.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text("Dark Mode", style = MaterialTheme.typography.titleMedium, color = AccentRoyalViolet)
            Text(
              text = if (preferences.darkMode) "Dark Mode enabled" else "Vibrant Daylight Theme",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Switch(
            checked = preferences.darkMode,
            onCheckedChange = onToggleDarkMode,
            modifier = Modifier.testTag("dark_mode_switch"),
          )
        }
      }
    }

    item {
      Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, AccentTeal.copy(alpha = 0.35f)),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text("Relay & Gateway Server Infrastructure", style = MaterialTheme.typography.titleMedium, color = AccentTeal)
          Text(
            text = gatewayStatus,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
          )
          OutlinedTextField(
            value = gatewayUrl,
            onValueChange = { gatewayUrl = it },
            label = { Text("Gateway Base URL") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(
            value = relayHost,
            onValueChange = { relayHost = it },
            label = { Text("SOCKS5 / VPN Relay Host") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(
            value = relayPort,
            onValueChange = { relayPort = it.filter { c -> c.isDigit() } },
            label = { Text("Relay Port") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
              onClick = {
                onSaveGatewaySettings(
                  gatewayUrl,
                  relayHost,
                  relayPort.toIntOrNull() ?: 1080,
                )
              },
            ) {
              Text("Save Endpoints")
            }
            OutlinedButton(onClick = onTestGateway) {
              Text("Test Gateway")
            }
          }
        }
      }
    }

    item {
      Button(
        onClick = onSignOut,
        colors = ButtonDefaults.buttonColors(containerColor = StatusCrimson),
        modifier = Modifier.fillMaxWidth().testTag("sign_out_button"),
      ) {
        Text("Sign Out")
      }
    }
  }
}
