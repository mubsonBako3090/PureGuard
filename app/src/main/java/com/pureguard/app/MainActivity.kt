package com.pureguard.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.VpnService
import android.provider.Settings
import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalLifecycleOwner

private val Orange = Color(0xFFF97316)
private val Cream = Color(0xFFFFF7ED)
private val Ink = Color(0xFF431407)
private val Muted = Color(0xFF9A3412)
private val Green = Color(0xFF15803D)

private enum class Page { HOME, BLOCKLIST, RECOVERY, SCAN, SETTINGS }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { PureGuardScreen() }
    }
}

@Composable
private fun PureGuardScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var running by remember { mutableStateOf(DnsFilterVpnService.isRunning) }
    var domain by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("Your protection settings are stored on this phone.") }
    var page by remember { mutableStateOf(Page.HOME) }
    var refresh by remember { mutableIntStateOf(0) }
    val domainSnapshot = remember(refresh) { DomainStore.all(context) }
    val customSnapshot = remember(refresh) { DomainStore.custom(context).sorted() }
    var completedToday by remember {
        mutableStateOf(RecoveryStore.isTodayComplete(context))
    }
    var urgeHelp by remember { mutableStateOf(false) }
    var recoveryRefresh by remember { mutableIntStateOf(0) }
    val recoveryStreak = remember(recoveryRefresh) { RecoveryStore.currentStreak(context) }
    val completedDaysCount = remember(recoveryRefresh) { RecoveryStore.totalCompleted(context) }
    var remindersEnabled by remember { mutableStateOf(RecoveryReminderStore.isEnabled(context)) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            RecoveryReminderStore.setEnabled(context, true)
            remindersEnabled = true
            message = "Daily recovery reminders enabled."
        } else {
            remindersEnabled = false
            message = "Notification permission was not granted. Reminders remain off."
        }
    }
    var scanBusy by remember { mutableStateOf(false) }
    var feedBusy by remember { mutableStateOf(false) }
    var feedMessage by remember { mutableStateOf("Adult-domain feed has not been updated yet.") }
    var feedCount by remember { mutableIntStateOf(DomainStore.feed(context).size) }
    var feedUpdated by remember { mutableLongStateOf(context.getSharedPreferences("pureguard_preferences", 0).getLong("feed_updated_at", 0L)) }
    var blockedTotal by remember { mutableLongStateOf(context.getSharedPreferences("pureguard_stats", 0).getLong("blocked_total", 0L)) }
    var selectedApps by remember { mutableStateOf(AppProtectionStore.selected(context)) }
    var realTimeEnabled by remember { mutableStateOf(RealTimeProtectionStore.isEnabled(context)) }
    val launchableApps = remember {
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        context.packageManager.queryIntentActivities(launcher, PackageManager.MATCH_ALL)
            .mapNotNull { info ->
                val appInfo = info.activityInfo?.applicationInfo ?: return@mapNotNull null
                val packageName = appInfo.packageName
                if (packageName == context.packageName) null
                else packageName to info.loadLabel(context.packageManager).toString()
            }
            .distinctBy { it.first }
            .sortedBy { it.second.lowercase() }
    }
    val accessibilityComponent = remember { ComponentName(context, AppGuardAccessibilityService::class.java).flattenToString() }
    val accessibilityEnabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        ?.split(':')?.any { it.equals(accessibilityComponent, ignoreCase = true) } == true
    var scanMessage by remember { mutableStateOf("Choose an image to check it on this device.") }
    var scanResult by remember { mutableStateOf<NsfwImageScanner.Result?>(null) }
    val coroutineScope = rememberCoroutineScope()

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scanBusy = true
            scanResult = null
            scanMessage = "Scanning selected image on this phone…"
            coroutineScope.launch {
                try {
                    val bitmap = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                            ?: throw IllegalStateException("Could not read the selected image")
                    } ?: throw IllegalStateException("The selected file is not a supported image")
                    val result = withContext(Dispatchers.Default) {
                        val scanner = NsfwImageScanner(context.applicationContext)
                        try { scanner.scan(bitmap) } finally { scanner.close(); bitmap.recycle() }
                    }
                    scanResult = result
                    scanMessage = if (result.flagged) {
                        "Potential explicit content detected. Treat this as a warning, not a certainty."
                    } else {
                        "No strong explicit-content signal was detected. This does not guarantee the image is safe."
                    }
                } catch (e: Exception) {
                    scanMessage = if (e.message?.contains("moderation/nsfw.tflite") == true ||
                        e is java.io.FileNotFoundException) {
                        "AI model is missing. Build with the GitHub Actions workflow so it can download the model."
                    } else {
                        "Scan failed: ${e.message ?: "unknown error"}"
                    }
                } finally {
                    scanBusy = false
                }
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) running = DnsFilterVpnService.isRunning
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val blocklistImport = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: throw IllegalStateException("Unable to read the selected file")
                val parsed = DomainStore.parseBlocklist(text)
                val added = DomainStore.addAll(context, parsed)
                refresh++
                message = "Imported $added new domains (${parsed.size} valid entries found)."
            } catch (e: Exception) {
                message = "Import failed. Choose a readable text or hosts file."
            }
        }
    }

    val vpnPermission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            context.startForegroundService(Intent(context, DnsFilterVpnService::class.java))
            running = true
            message = "Protection service was requested. Check the status below after it starts."
        } else message = "VPN permission was not granted. Protection remains off."
    }

    MaterialTheme(colorScheme = lightColorScheme(primary = Orange, background = Cream, surface = Color.White)) {
        Scaffold(
            containerColor = Cream,
            bottomBar = {
                NavigationBar(containerColor = Color.White) {
                    NavigationBarItem(selected = page == Page.HOME, onClick = { page = Page.HOME }, icon = { Icon(Icons.Default.Home, null) }, label = { Text("Home") })
                    NavigationBarItem(selected = page == Page.BLOCKLIST, onClick = { page = Page.BLOCKLIST }, icon = { Icon(Icons.Default.List, null) }, label = { Text("Blocklist") })
                    NavigationBarItem(selected = page == Page.RECOVERY, onClick = { page = Page.RECOVERY }, icon = { Icon(Icons.Default.Favorite, null) }, label = { Text("Recovery") })
                    NavigationBarItem(selected = page == Page.SCAN, onClick = { page = Page.SCAN }, icon = { Icon(Icons.Default.Shield, null) }, label = { Text("AI Scan") })
                    NavigationBarItem(selected = page == Page.SETTINGS, onClick = { page = Page.SETTINGS }, icon = { Icon(Icons.Default.Settings, null) }, label = { Text("Settings") })
                }
            }
        ) { padding ->
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding).background(Cream),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 20.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(48.dp).background(Orange, RoundedCornerShape(15.dp)), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Shield, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("PureGuard", fontSize = 27.sp, fontWeight = FontWeight.Bold, color = Ink)
                            Text("Your safer digital space", color = Muted, fontSize = 14.sp)
                        }
                    }
                }
                when (page) {
                    Page.HOME -> {
                        item {
                            val stats = context.getSharedPreferences("pureguard_stats", 0)
                            val currentBlockedTotal = stats.getLong("blocked_total", 0L)
                            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(18.dp)) {
                                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Protection activity", fontWeight = FontWeight.Bold, color = Ink)
                                    SummaryLine("Blocked DNS requests", currentBlockedTotal.toString())
                                    SummaryLine("Adult feed domains", DomainStore.feed(context).size.toString())
                                    Text("Counts DNS requests blocked while PureGuard VPN is active; they are not unique websites or proof that every app is covered.", color = Color.Gray, fontSize = 11.sp)
                                }
                            }
                        }
                        item {
                            Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                                Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(Modifier.size(62.dp).background(if (running) Color(0xFFE7F6EC) else Color(0xFFFFEDD5), CircleShape), contentAlignment = Alignment.Center) {
                                        Icon(if (running) Icons.Default.CheckCircle else Icons.Default.Warning, null, tint = if (running) Green else Orange, modifier = Modifier.size(34.dp))
                                    }
                                    Spacer(Modifier.height(10.dp))
                                    Text(if (running) "Protection is ON" else "Protection is OFF", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = if (running) Green else Ink)
                                    Text("DNS domain filtering", color = Color.Gray)
                                    Spacer(Modifier.height(16.dp))
                                    Button(onClick = {
                                        if (running) {
                                            context.stopService(Intent(context, DnsFilterVpnService::class.java))
                                            running = false
                                            message = "Protection stop was requested."
                                        } else {
                                            val prepare = VpnService.prepare(context)
                                            if (prepare == null) {
                                                context.startForegroundService(Intent(context, DnsFilterVpnService::class.java))
                                                running = true
                                                message = "Protection start was requested."
                                            } else vpnPermission.launch(prepare)
                                        }
                                    }, colors = ButtonDefaults.buttonColors(containerColor = Orange), modifier = Modifier.fillMaxWidth()) {
                                        Text(if (running) "Turn protection off" else "Turn protection on", fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                        item {
                            Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Protection summary", fontWeight = FontWeight.Bold, color = Ink, fontSize = 18.sp)
                                    SummaryLine("Custom domains", customSnapshot.size.toString())
                                    SummaryLine("Starter domains", "${domainSnapshot.size - customSnapshot.size}")
                                    SummaryLine("Filtering method", "DNS only")
                                    Text("This starter blocks domain requests. It does not yet detect images, videos, or sexual content inside otherwise safe apps.", color = Color.Gray, fontSize = 12.sp)
                                }
                            }
                        }
                        item {
                            Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Quick actions", fontWeight = FontWeight.Bold, color = Ink)
                                    OutlinedButton(onClick = { page = Page.BLOCKLIST }, modifier = Modifier.fillMaxWidth()) { Text("Manage blocked websites") }
                                    OutlinedButton(onClick = { page = Page.RECOVERY }, modifier = Modifier.fillMaxWidth()) { Text("Open urge support") }
                                }
                            }
                        }
                    }
                    Page.BLOCKLIST -> {
                        item { Text("Website blocklist", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink) }
                        item {
                            Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("Add a website", fontWeight = FontWeight.Bold, color = Ink)
                                    OutlinedTextField(value = domain, onValueChange = { domain = it }, label = { Text("example.com") }, placeholder = { Text("Enter domain or website URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                    Button(onClick = {
                                        val normalized = DomainStore.normalize(domain)
                                        if (DomainStore.isValidDomain(normalized)) {
                                            DomainStore.add(context, normalized)
                                            domain = ""
                                            refresh++
                                            message = "Added to your personal blocklist."
                                        } else message = "Enter a valid domain, such as example.com"
                                    }, colors = ButtonDefaults.buttonColors(containerColor = Orange), modifier = Modifier.fillMaxWidth()) {
                                        Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Add to blocklist")
                                    }
                                    OutlinedButton(
                                        onClick = { blocklistImport.launch(arrayOf("text/plain", "text/*", "application/octet-stream")) },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Import blocklist from .txt / hosts file")
                                    }
                                    Text("Import accepts one domain per line or hosts-file rows such as 0.0.0.0 example.com. Entries are stored locally.", color = Color.Gray, fontSize = 12.sp)
                                    Text(message, color = Muted, fontSize = 12.sp)
                                }
                            }
                        }
                        item {
                            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(18.dp)) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                    Text("Automatic adult-domain updates", fontWeight = FontWeight.Bold, color = Ink)
                                    Text("Download a community-maintained adult-domain list from The Block List Project. The list may contain mistakes and is not exhaustive.", color = Color.Gray, fontSize = 12.sp)
                                    Button(onClick = {
                                        feedBusy = true; feedMessage = "Downloading and checking the latest list…"
                                        coroutineScope.launch {
                                            try {
                                                val count = withContext(Dispatchers.IO) { DomainFeedUpdater.update(context) }
                                                feedCount = count; feedUpdated = System.currentTimeMillis()
                                                context.getSharedPreferences("pureguard_preferences", 0).edit().putLong("feed_updated_at", feedUpdated).apply()
                                                refresh++; feedMessage = "Updated successfully: $count domains are now in the feed."
                                            } catch (e: Exception) { feedMessage = "Update failed: ${e.message ?: "check your internet connection"}. Your previous list was kept." }
                                            finally { feedBusy = false }
                                        }
                                    }, enabled = !feedBusy, colors = ButtonDefaults.buttonColors(containerColor = Orange), modifier = Modifier.fillMaxWidth()) {
                                        Text(if (feedBusy) "Updating…" else "Update adult blocklist")
                                    }
                                    if (feedBusy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = Orange)
                                    Text("Saved feed: $feedCount domains", color = Ink, fontWeight = FontWeight.SemiBold)
                                    Text(feedMessage, color = Muted, fontSize = 12.sp)
                                    Text("Source: Block List Project • GPL-3.0. DNS domain lists can overblock shared domains and cannot stop all bypass methods.", color = Color.Gray, fontSize = 11.sp)
                                }
                            }
                        }
                        item { Text("Your domains (${customSnapshot.size})", fontWeight = FontWeight.Bold, color = Ink) }
                        val customDomains = customSnapshot
                        if (customDomains.isEmpty()) item {
                            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(16.dp)) {
                                Text("No personal domains yet. Add a website above to block it.", modifier = Modifier.padding(16.dp), color = Color.Gray)
                            }
                        }
                        items(customDomains, key = { it }) { host ->
                            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(host, modifier = Modifier.weight(1f), color = Ink)
                                    IconButton(onClick = { DomainStore.remove(context, host); refresh++ }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Remove $host", tint = Color(0xFFB91C1C))
                                    }
                                }
                            }
                        }
                        item {
                            Text("Starter list (${domainSnapshot.size - customSnapshot.size})", fontWeight = FontWeight.Bold, color = Ink)
                            Text("The included list is small. You can import a trusted adult-domain list from a text/hosts file; review its source and license before importing.", color = Color.Gray, fontSize = 12.sp)
                        }
                    }
                    Page.RECOVERY -> {
                        item { Text("Recovery support", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink) }
                        item {
                            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(22.dp)) {
                                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("One day at a time", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = Ink)
                                    Text("Your progress is personal. A difficult moment does not erase the effort you've made.", color = Color.Gray)
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        RecoveryMetric("Current streak", "${recoveryStreak} days", Modifier.weight(1f))
                                        RecoveryMetric("Completed days", completedDaysCount.toString(), Modifier.weight(1f))
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(checked = completedToday, onCheckedChange = { checked ->
                                            RecoveryStore.setTodayComplete(context, checked)
                                            completedToday = checked
                                            recoveryRefresh++
                                        })
                                        Text("I completed my goal today", color = Ink)
                                    }
                                    Text("A streak counts consecutive calendar days you mark as completed. You can correct today's check-in at any time.", color = Color.Gray, fontSize = 12.sp)
                                    Divider()
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(checked = remindersEnabled, onCheckedChange = { enabled ->
                                            if (!enabled) {
                                                RecoveryReminderStore.setEnabled(context, false)
                                                remindersEnabled = false
                                            } else if (Build.VERSION.SDK_INT >= 33) {
                                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                            } else {
                                                RecoveryReminderStore.setEnabled(context, true)
                                                remindersEnabled = true
                                            }
                                        })
                                        Column(Modifier.weight(1f)) {
                                            Text("Daily recovery reminder", color = Ink, fontWeight = FontWeight.SemiBold)
                                            Text("A gentle notification approximately every 24 hours. Android controls the exact delivery time.", color = Color.Gray, fontSize = 12.sp)
                                        }
                                    }
                                    Button(onClick = { urgeHelp = true }, colors = ButtonDefaults.buttonColors(containerColor = Orange), modifier = Modifier.fillMaxWidth()) {
                                        Text("I need help with an urge")
                                    }
                                }
                            }
                        }
                        item {
                            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(18.dp)) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Try this now", fontWeight = FontWeight.Bold, color = Ink)
                                    Text("1. Put your phone down for a moment.\n2. Move to a different room or a public space.\n3. Take ten slow breaths.\n4. Walk or do another activity for 10 minutes.", color = Color.Gray)
                                }
                            }
                        }
                    }
                    Page.SCAN -> {
                        item { Text("AI image scan", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink) }
                        item {
                            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(22.dp)) {
                                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text("Check an image", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Ink)
                                    Text("Select one image. PureGuard analyzes it locally and does not upload it. The scan does not monitor other apps or your gallery.", color = Color.Gray)
                                    Button(
                                        onClick = { imagePicker.launch("image/*") },
                                        enabled = !scanBusy,
                                        colors = ButtonDefaults.buttonColors(containerColor = Orange),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(if (scanBusy) "Scanning…" else "Choose image to scan")
                                    }
                                    if (scanBusy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = Orange)
                                    Text(scanMessage, color = if (scanResult?.flagged == true) Color(0xFFB91C1C) else Muted)
                                    scanResult?.let { result ->
                                        Divider()
                                        Text(if (result.flagged) "Potential explicit content" else "No strong explicit signal", fontWeight = FontWeight.Bold, color = Ink)
                                        SummaryLine("Explicit score", "${(result.explicitScore.coerceIn(0f, 1f) * 100).toInt()}%")
                                        SummaryLine("Highest class", result.strongestClass)
                                        Text("Threshold: 70% combined hentai + porn + sexy scores. Scores can be wrong; use caution and don't rely on this as a complete filter.", color = Color.Gray, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                        item {
                            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(18.dp)) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("AI scan limitations", fontWeight = FontWeight.Bold, color = Ink)
                                    Text("This is a user-triggered image check only. It does not scan video, inspect every app, or detect all explicit content. A false positive or missed image is possible.", color = Color.Gray, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                    Page.SETTINGS -> {
                        item { Text("Settings & protection", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink) }
                        item {
                            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(20.dp)) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("Current capabilities", fontWeight = FontWeight.Bold, color = Ink)
                                    Text("• Local DNS domain filtering\n• Personal and downloadable adult-domain lists\n• Blocked DNS request counter\n• Recovery streak and completed-day history\n• Optional daily recovery reminders\n• Real-time AI screen monitoring for selected apps", color = Color.Gray)
                                    Divider()
                                    Text("Real-time AI content protection", fontWeight = FontWeight.Bold, color = Ink, fontSize = 18.sp)
                                    Text(if (accessibilityEnabled) "Accessibility permission: enabled" else "Accessibility permission: not enabled", color = if (accessibilityEnabled) Green else Muted, fontWeight = FontWeight.SemiBold)
                                    Text("Choose the apps PureGuard should monitor. It captures the visible screen automatically and analyses it on this phone. It does not require manual screenshots or uploads.", color = Color.Gray, fontSize = 12.sp)
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text("Enable live AI protection", color = Ink, fontWeight = FontWeight.SemiBold)
                                            Text("Analyses selected apps while you use them", color = Color.Gray, fontSize = 12.sp)
                                        }
                                        Switch(checked = realTimeEnabled, onCheckedChange = { enabled ->
                                            realTimeEnabled = enabled
                                            RealTimeProtectionStore.setEnabled(context, enabled)
                                        })
                                    }
                                    Button(onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }, colors = ButtonDefaults.buttonColors(containerColor = Orange), modifier = Modifier.fillMaxWidth()) {
                                        Text("Open Accessibility settings")
                                    }
                                    Text("Apps to monitor (${selectedApps.size} selected)", fontWeight = FontWeight.SemiBold, color = Ink)
                                    launchableApps.forEach { (packageName, label) ->
                                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                            Checkbox(checked = packageName in selectedApps, onCheckedChange = { checked ->
                                                AppProtectionStore.setSelected(context, packageName, checked)
                                                selectedApps = AppProtectionStore.selected(context)
                                            })
                                            Text(label, color = Ink, modifier = Modifier.weight(1f))
                                        }
                                    }
                                    Divider()
                                    Text("Privacy and limits", fontWeight = FontWeight.Bold, color = Ink)
                                    Text("Live protection uses Android Accessibility screenshot capture and the existing AI model on-device. Screenshots are processed in memory and are not uploaded or saved. Android or individual apps may block capture; detection can be delayed and may miss or misclassify content. This is not guaranteed protection. Disable the live switch or Accessibility Service to stop monitoring.", color = Color.Gray, fontSize = 12.sp)
                                    Text("Your selected app list, personal domains, recovery check-ins, and reminder preference are stored locally on this device. They are not uploaded by this version.", color = Color.Gray, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
                item { Text("PureGuard • early test build", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center)) }
            }
        }
    }

    if (urgeHelp) {
        AlertDialog(
            onDismissRequest = { urgeHelp = false },
            title = { Text("Pause. This urge will pass.") },
            text = { Text("Take a slow breath, put the phone aside, and change your surroundings. Choose one small action: walk, drink water, pray or meditate, or contact someone you trust.") },
            confirmButton = { TextButton(onClick = { urgeHelp = false }) { Text("I can take the next step") } }
        )
    }
}

@Composable
private fun RecoveryMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier, colors = CardDefaults.cardColors(containerColor = Cream), shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(value, color = Ink, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            Text(label, color = Muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun SummaryLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Color.Gray)
        Text(value, color = Ink, fontWeight = FontWeight.SemiBold)
    }
}
