package com.pureguard.app

import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Orange = Color(0xFFF97316)
private val Cream = Color(0xFFFFF7ED)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { PureGuardScreen() }
    }
}

@Composable
private fun PureGuardScreen() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var running by remember { mutableStateOf(DnsFilterVpnService.isRunning) }
    var domain by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("DNS filtering is ready to configure.") }
    val vpnPermission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            context.startForegroundService(Intent(context, DnsFilterVpnService::class.java))
            running = true
            message = "PureGuard protection started."
        } else message = "VPN permission was not granted."
    }

    MaterialTheme(colorScheme = lightColorScheme(primary = Orange, background = Cream)) {
        Column(
            Modifier.fillMaxSize().background(Cream).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("🛡", fontSize = 32.sp)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("PureGuard", fontSize = 28.sp, color = Color(0xFF431407))
                    Text("Your safer digital space", color = Color(0xFF9A3412))
                }
            }
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (running) "Protection is ON" else "Protection is OFF", fontSize = 22.sp, color = if (running) Color(0xFF15803D) else Color(0xFF9A3412))
                    Spacer(Modifier.height(8.dp))
                    Text("Local DNS filter", color = Color.Gray)
                    Spacer(Modifier.height(18.dp))
                    Button(onClick = {
                        if (running) {
                            context.stopService(Intent(context, DnsFilterVpnService::class.java))
                            running = false
                            message = "Protection stopped."
                        } else {
                            val prepare = VpnService.prepare(context)
                            if (prepare == null) {
                                context.startForegroundService(Intent(context, DnsFilterVpnService::class.java))
                                running = true
                            } else vpnPermission.launch(prepare)
                        }
                    }, colors = ButtonDefaults.buttonColors(containerColor = Orange), modifier = Modifier.fillMaxWidth()) {
                        Text(if (running) "Turn protection off" else "Turn protection on")
                    }
                }
            }
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Block a domain", fontSize = 20.sp, color = Color(0xFF431407))
                    OutlinedTextField(value = domain, onValueChange = { domain = it }, label = { Text("example.com") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Button(onClick = {
                        val normalized = domain.trim().lowercase().removePrefix("https://").removePrefix("http://").substringBefore('/').removePrefix("www.")
                        if (normalized.contains('.') && !normalized.contains(' ')) {
                            DomainStore.add(context, normalized)
                            domain = ""
                            message = "Added to your block list: $normalized"
                        } else message = "Enter a valid domain, such as example.com"
                    }, colors = ButtonDefaults.buttonColors(containerColor = Orange), modifier = Modifier.fillMaxWidth()) { Text("Add to block list") }
                    Text("Built-in demo blocklist plus your own domains. Use a DNS filter for domain-level blocking; this starter does not inspect page images or video.", color = Color.Gray, fontSize = 13.sp)
                }
            }
            Text(message, color = Color(0xFF7C2D12))
            Spacer(Modifier.weight(1f))
            Text("PureGuard MVP • v0.1.0", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
        }
    }
}
