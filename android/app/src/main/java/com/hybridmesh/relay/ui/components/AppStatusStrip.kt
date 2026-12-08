package com.hybridmesh.relay.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hybridmesh.relay.messaging.MessagingManager
import com.hybridmesh.relay.network.MeshTransportPreferences
import com.hybridmesh.relay.permissions.PermissionManager
import com.hybridmesh.relay.ui.theme.RelayAccent
import com.hybridmesh.relay.ui.theme.RelaySurface
import com.hybridmesh.relay.ui.theme.RelayTextMuted
import com.hybridmesh.relay.ui.theme.TechnicalTextStyle

@Composable
fun AppStatusStrip() {
    val context = LocalContext.current
    val manager = MessagingManager.getInstance(context)
    val mesh by manager.mesh.collectAsStateWithLifecycle()
    val peers by manager.meshPeers.collectAsStateWithLifecycle()
    val wifiEnabled = rememberWifiEnabled()
    val wifiSupported = context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_WIFI_DIRECT)
    val wifiPermissionGranted = PermissionManager.wifiDirectPermissionGranted(context)

    val bleReady = mesh.bleEnabled && "BLE_GATT" in mesh.availableTransports
    val wifiReady = mesh.wifiDirectEnabled && wifiSupported && wifiEnabled && wifiPermissionGranted &&
        "WIFI_DIRECT" in mesh.availableTransports
    // "LORA" is listed only while the LoRa toggle is on and a NEYRA-LORA bridge is connected.
    val selection by MeshTransportPreferences.getInstance(context).selection.collectAsStateWithLifecycle()
    val loraReady = selection.loraEnabled && "LORA" in mesh.availableTransports
    val activeBearers = buildList {
        if (bleReady) add("BLE")
        if (wifiReady) add("WI-FI DIRECT")
        if (loraReady) add("LORA")
    }
    val label = when {
        activeBearers.isNotEmpty() -> "MESH ACTIVE · " + activeBearers.joinToString(" + ")
        mesh.running && !mesh.bleEnabled && !mesh.wifiDirectEnabled && !selection.loraEnabled -> "MESH PAUSED · ALL CARRIERS OFF"
        mesh.running -> "MESH RUNNING · CONNECTING"
        else -> "MESH STARTING"
    }

    Row(
        modifier = Modifier.fillMaxWidth().height(34.dp).background(RelaySurface).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("●", color = if (activeBearers.isNotEmpty()) RelayAccent else RelayTextMuted, style = TechnicalTextStyle)
        Text(label, color = RelayAccent, style = TechnicalTextStyle, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text("${peers.size} nearby", color = RelayTextMuted, style = TechnicalTextStyle, maxLines = 1)
    }
}
