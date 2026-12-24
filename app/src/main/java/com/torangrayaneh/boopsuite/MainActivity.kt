package com.torangrayaneh.boopsuite

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class NetworkRow(
    val ssid: String,
    val bssid: String,
    val capabilities: String,
    val frequency: Int,
    val rssi: Int,
    val signal: Int,
    val timestamp: Long
) {
    val security: String get() = when {
        capabilities.contains("WPA3", true) || capabilities.contains("SAE", true) -> "WPA3"
        capabilities.contains("WPA2", true) -> "WPA2"
        capabilities.contains("WPA", true) -> "WPA"
        capabilities.contains("WEP", true) -> "WEP"
        else -> "Open / Unknown"
    }
    val channel: Int get() = when {
        frequency == 2484 -> 14
        frequency in 2412..2472 -> (frequency - 2407) / 5
        frequency in 5000..5900 -> (frequency - 5000) / 5
        frequency in 5955..7115 -> (frequency - 5950) / 5
        else -> 0
    }
    val band: String get() = when {
        frequency in 2400..2500 -> "2.4 GHz"
        frequency in 4900..5900 -> "5 GHz"
        frequency in 5925..7125 -> "6 GHz"
        else -> "نامشخص"
    }
    val risk: String get() = when {
        capabilities.contains("WEP", true) -> "ناامن: WEP"
        capabilities.contains("WPA-PSK", true) && !capabilities.contains("WPA2", true) -> "قدیمی: WPA"
        security == "Open / Unknown" -> "باز یا نامشخص"
        else -> "نشانه آشکار ناامنی دیده نشد"
    }
}

class MainActivity : ComponentActivity() {
    private lateinit var wifi: WifiManager
    private var scanCallback: (() -> Unit)? = null
    private val handler = Handler(Looper.getMainLooper())
    private var receiverRegistered = false

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (hasScanPermission()) startWifiScan()
        else scanCallback?.invoke()
    }

    private val exportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use {
                    it.write(exportCsv(lastNetworks))
                }
            } catch (_: Exception) {
                android.widget.Toast.makeText(this, "ذخیره گزارش ناموفق بود.", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    private var lastNetworks: List<NetworkRow> = emptyList()

    private val scanReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == WifiManager.SCAN_RESULTS_AVAILABLE_ACTION) {
                scanCallback?.invoke()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = androidx.compose.ui.graphics.Color(0xFFB69CFF),
                secondary = androidx.compose.ui.graphics.Color(0xFF76D7C4),
                background = androidx.compose.ui.graphics.Color(0xFF101426),
                surface = androidx.compose.ui.graphics.Color(0xFF202941)
            )) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    WifiScannerScreen(
                        onScan = { callback ->
                            scanCallback = callback
                            val permissions = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
                            if (Build.VERSION.SDK_INT >= 33) permissions += Manifest.permission.NEARBY_WIFI_DEVICES
                            val missing = permissions.filter {
                                ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
                            }
                            if (missing.isNotEmpty()) permissionLauncher.launch(missing.toTypedArray())
                            else startWifiScan()
                        },
                        getNetworks = { readNetworks().also { lastNetworks = it } },
                        wifiEnabled = { wifi.isWifiEnabled },
                        onExport = { exportLauncher.launch("boopsuite-wifi-report.csv") },
                        onCopy = { value ->
                            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("BoopSuite", value))
                            android.widget.Toast.makeText(this, "کپی شد", android.widget.Toast.LENGTH_SHORT).show()
                        },
                        onWifiSettings = { startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) }
                    )
                }
            }
        }
    }

    private fun hasScanPermission() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @Suppress("DEPRECATION")
    override fun onStart() {
        super.onStart()
        if (!receiverRegistered) {
            val filter = IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(scanReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            else registerReceiver(scanReceiver, filter)
            receiverRegistered = true
        }
    }

    override fun onStop() {
        if (receiverRegistered) {
            try { unregisterReceiver(scanReceiver) } catch (_: IllegalArgumentException) { }
            receiverRegistered = false
        }
        handler.removeCallbacksAndMessages(null)
        super.onStop()
    }

    @Suppress("DEPRECATION")
    private fun startWifiScan() {
        if (!wifi.isWifiEnabled) {
            scanCallback?.invoke()
            return
        }
        try {
            val accepted = wifi.startScan()
            if (!accepted) handler.postDelayed({ scanCallback?.invoke() }, 1200)
            else handler.postDelayed({ scanCallback?.invoke() }, 9000)
        } catch (_: SecurityException) {
            scanCallback?.invoke()
        }
    }

    @Suppress("DEPRECATION")
    private fun readNetworks(): List<NetworkRow> {
        if (!hasScanPermission()) return emptyList()
        return try {
            wifi.scanResults.orEmpty()
                .distinctBy { it.BSSID }
                .sortedByDescending { it.level }
                .map { result ->
                    NetworkRow(
                        ssid = result.SSID.ifBlank { "(Hidden SSID)" },
                        bssid = result.BSSID ?: "—",
                        capabilities = result.capabilities ?: "Unknown",
                        frequency = result.frequency,
                        rssi = result.level,
                        signal = WifiManager.calculateSignalLevel(result.level, 5) + 1,
                        timestamp = result.timestamp
                    )
                }
        } catch (_: SecurityException) { emptyList() }
    }

    private fun exportCsv(rows: List<NetworkRow>): String {
        fun q(value: String) = "\"" + value.replace("\"", "\"\"") + "\""
        val header = "SSID,BSSID,Security,Capabilities,FrequencyMHz,Band,Channel,RSSIdBm,SignalLevel,Risk"
        return buildString {
            append("\uFEFF").appendLine(header)
            rows.forEach { n ->
                append(listOf(n.ssid,n.bssid,n.security,n.capabilities,n.frequency.toString(),n.band,n.channel.toString(),n.rssi.toString(),n.signal.toString(),n.risk).joinToString(",") { q(it) })
                appendLine()
            }
        }
    }
}

@Composable
private fun WifiScannerScreen(
    onScan: (() -> Unit) -> Unit,
    getNetworks: () -> List<NetworkRow>,
    wifiEnabled: () -> Boolean,
    onExport: () -> Unit,
    onCopy: (String) -> Unit,
    onWifiSettings: () -> Unit
) {
    var networks by remember { mutableStateOf(emptyList<NetworkRow>()) }
    var status by remember { mutableStateOf("برای مشاهده شبکه‌های اطراف، اسکن را اجرا کنید.") }
    var scanning by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var band by remember { mutableStateOf("همه باندها") }
    var sort by remember { mutableStateOf("قدرت سیگنال") }
    var selected by remember { mutableStateOf<NetworkRow?>(null) }

    fun refresh() {
        networks = getNetworks()
        status = if (networks.isEmpty()) "نتیجه‌ای دریافت نشد؛ مجوز مکان، روشن بودن Wi-Fi و سرویس مکان را بررسی کنید." else "آخرین نتیجه: ${networks.size} شبکه"
        scanning = false
    }

    val filtered = networks.filter {
        (it.ssid.contains(query, true) || it.bssid.contains(query, true) || it.security.contains(query, true)) &&
            (band == "همه باندها" || it.band == band)
    }.let { list ->
        when (sort) {
            "نام شبکه" -> list.sortedBy { it.ssid.lowercase(Locale.getDefault()) }
            "قدرت سیگنال" -> list.sortedByDescending { it.rssi }
            "فرکانس" -> list.sortedBy { it.frequency }
            else -> list
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text("BoopSuite", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Text("تحلیل‌گر شبکه‌های Wi-Fi", style = MaterialTheme.typography.bodyMedium)
            }
            Text("v1.1", style = MaterialTheme.typography.labelMedium)
        }
        Spacer(Modifier.height(12.dp))
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text(status, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            scanning = true
                            status = "درخواست اسکن ارسال شد…"
                            if (!wifiEnabled()) {
                                status = "Wi-Fi خاموش است؛ تنظیمات Wi-Fi را باز کنید."
                                scanning = false
                                onWifiSettings()
                            } else onScan { refresh() }
                        },
                        enabled = !scanning,
                        modifier = Modifier.weight(1f)
                    ) { Text(if (scanning) "در انتظار…" else "اسکن شبکه‌ها") }
                    OutlinedButton(onClick = onExport, enabled = networks.isNotEmpty()) { Text("خروجی CSV") }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            label = { Text("جست‌وجوی SSID، BSSID یا امنیت") },
            singleLine = true, modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            var bandExpanded by remember { mutableStateOf(false) }
            var sortExpanded by remember { mutableStateOf(false) }
            Box(Modifier.weight(1f)) {
                OutlinedButton(onClick = { bandExpanded = true }, modifier = Modifier.fillMaxWidth()) { Text(band) }
                DropdownMenu(expanded = bandExpanded, onDismissRequest = { bandExpanded = false }) {
                    listOf("همه باندها", "2.4 GHz", "5 GHz", "6 GHz", "نامشخص").forEach {
                        DropdownMenuItem(text = { Text(it) }, onClick = { band = it; bandExpanded = false })
                    }
                }
            }
            Box(Modifier.weight(1f)) {
                OutlinedButton(onClick = { sortExpanded = true }, modifier = Modifier.fillMaxWidth()) { Text("مرتب‌سازی: $sort") }
                DropdownMenu(expanded = sortExpanded, onDismissRequest = { sortExpanded = false }) {
                    listOf("قدرت سیگنال", "نام شبکه", "فرکانس").forEach {
                        DropdownMenuItem(text = { Text(it) }, onClick = { sort = it; sortExpanded = false })
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatChip("کل", networks.size.toString())
            StatChip("نمایش", filtered.size.toString())
            StatChip("ضعیف", networks.count { it.rssi < -75 }.toString())
            StatChip("باز/WEP", networks.count { it.security == "Open / Unknown" || it.security == "WEP" }.toString())
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
            items(filtered, key = { it.bssid }) { network ->
                ElevatedCard(onClick = { selected = network }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(network.ssid, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text("${network.signal}/5", color = MaterialTheme.colorScheme.secondary)
                        }
                        Text("${network.band}  •  کانال ${network.channel.takeIf { it > 0 } ?: "—"}  •  ${network.frequency} MHz")
                        Text("${network.security}  •  ${network.rssi} dBm")
                        Text(network.risk, style = MaterialTheme.typography.bodySmall, color = if (network.risk.startsWith("ناامن") || network.risk.startsWith("باز")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary)
                        LinearProgressIndicator(progress = { network.signal / 5f }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                    }
                }
            }
        }
        Text(
            "این برنامه فقط داده‌هایی را نشان می‌دهد که API رسمی اندروید در اختیار برنامه می‌گذارد؛ اسکن ممکن است توسط سیستم‌عامل محدود شود.",
            style = MaterialTheme.typography.bodySmall
        )
    }

    selected?.let { n ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(n.ssid) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    DetailLine("BSSID", n.bssid)
                    DetailLine("نوع امنیت تبلیغ‌شده", n.security)
                    DetailLine("قابلیت‌ها", n.capabilities)
                    DetailLine("باند", n.band)
                    DetailLine("فرکانس", "${n.frequency} MHz")
                    DetailLine("کانال تخمینی", n.channel.toString())
                    DetailLine("قدرت سیگنال", "${n.rssi} dBm")
                    DetailLine("سطح سیگنال", "${n.signal}/5")
                    DetailLine("ارزیابی", n.risk)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onCopy("SSID: ${n.ssid}\nBSSID: ${n.bssid}\nSecurity: ${n.security}\nCapabilities: ${n.capabilities}\nBand: ${n.band}\nFrequency: ${n.frequency} MHz\nChannel: ${n.channel}\nRSSI: ${n.rssi} dBm")
                    selected = null
                }) { Text("کپی مشخصات") }
            },
            dismissButton = { TextButton(onClick = { selected = null }) { Text("بستن") } }
        )
    }
}

@Composable
private fun StatChip(label: String, value: String) {
    AssistChip(onClick = {}, label = { Text("$label: $value") })
}

@Composable
private fun DetailLine(label: String, value: String) {
    Text("$label: $value", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 3.dp))
}
