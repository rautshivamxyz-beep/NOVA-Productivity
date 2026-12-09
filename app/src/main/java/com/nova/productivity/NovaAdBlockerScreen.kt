package com.nova.productivity

import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable
fun NovaAdBlockerScreen() {
    val context = LocalContext.current
    var running by remember { mutableStateOf(AdBlockVpnState.running) }
    var blockedCount by remember { mutableIntStateOf(NovaBlocklist.blockedTotal(context)) }
    var errorMessage by remember { mutableStateOf(AdBlockVpnState.lastError) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            startNovaDnsProtection(context)
        } else {
            errorMessage = "VPN permission was not granted. DNS protection remains off."
        }
    }

    DisposableEffect(Unit) {
        val listener: (Boolean) -> Unit = { running = it }
        AdBlockVpnState.subscribe(listener)
        onDispose { AdBlockVpnState.unsubscribe(listener) }
    }

    LaunchedEffect(Unit) {
        while (true) {
            blockedCount = NovaBlocklist.blockedTotal(context)
            running = AdBlockVpnState.running
            errorMessage = AdBlockVpnState.lastError
            delay(900)
        }
    }

    val surface = MaterialTheme.colorScheme.surface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        Text("NOVA SHIELD", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            "Block known advertising and tracker domains using NOVA's local DNS filter.",
            color = muted,
            style = MaterialTheme.typography.bodyMedium
        )

        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = if (running) Color(0xFF173E38) else surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Shield, null, tint = if (running) Color(0xFF7BE0C7) else MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(9.dp))
                    Text("System-wide DNS filter", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (running) Color(0xFF245E50) else MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            if (running) "ACTIVE" else "OFF",
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (running) Color.White else muted
                        )
                    }
                }

                Text(
                    if (running) "NOVA is filtering DNS lookups that use the phone's system resolver."
                    else "Protection is off. Your phone's normal DNS settings are unchanged.",
                    color = if (running) Color.White else muted,
                    style = MaterialTheme.typography.bodySmall
                )

                Button(
                    onClick = {
                        if (running) {
                            context.stopService(Intent(context, NovaDnsVpnService::class.java))
                        } else {
                            errorMessage = null
                            val permissionIntent = VpnService.prepare(context)
                            if (permissionIntent == null) startNovaDnsProtection(context)
                            else permissionLauncher.launch(permissionIntent)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (running) Color(0xFF9C4650) else MaterialTheme.colorScheme.primary,
                        contentColor = if (running) Color.White else MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(if (running) Icons.Default.Stop else Icons.Default.Shield, null)
                    Spacer(Modifier.width(7.dp))
                    Text(if (running) "Stop DNS protection" else "Enable DNS protection")
                }

                if (!errorMessage.isNullOrBlank()) {
                    Text(errorMessage!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            SummaryCard(
                label = "Blocked requests",
                value = blockedCount.toString(),
                modifier = Modifier.weight(1f)
            )
            SummaryCard(
                label = "Blocklist domains",
                value = NovaBlocklist.domainCount.toString(),
                modifier = Modifier.weight(1f)
            )
        }

        InfoCard(
            title = "What NOVA filters",
            body = "NOVA checks DNS hostnames against its bundled offline advertising and tracker domain list. Blocked names receive an NXDOMAIN response. Other DNS requests are forwarded to Cloudflare DNS at 1.1.1.1."
        )
        InfoCard(
            title = "Important limitations",
            body = "This is DNS-level filtering, not a full VPN or HTTPS content filter. Apps that use their own encrypted DNS, hard-coded IP addresses, or unsupported IPv6 DNS paths may bypass it. NOVA currently handles UDP DNS, not TCP DNS fallback, so unusually large DNS answers may fail while protection is active. It cannot remove empty ad spaces or cosmetic page elements. Some apps or networks may behave differently while the local DNS filter is active."
        )
        InfoCard(
            title = "Privacy",
            body = "NOVA does not send your browsing history to NOVA servers. Allowed DNS questions are sent to Cloudflare over ordinary UDP DNS, which is not encrypted. Stop protection to restore the phone's previous DNS configuration."
        )
        Text(
            "The built-in NOVA browser keeps using its offline blocklist even when system-wide DNS protection is off.",
            color = muted,
            style = MaterialTheme.typography.labelSmall
        )
    }
}

@Composable
private fun SummaryCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier, shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun InfoCard(title: String, body: String) {
    Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun startNovaDnsProtection(context: android.content.Context) {
    val intent = Intent(context, NovaDnsVpnService::class.java).setAction(NovaDnsVpnService.ACTION_START)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
    } else {
        context.startService(intent)
    }
}
