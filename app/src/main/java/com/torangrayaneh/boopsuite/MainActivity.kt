package com.torangrayaneh.boopsuite

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat

data class NetworkRow(
    val ssid: String,
    val bssid: String,
    val security: String,
    val frequency: Int,
    val rssi: Int,
    val level: Int
)

class MainActivity : ComponentActivity() {
    private lateinit var wifi: WifiManager
    private var scanCallback: (() -> Unit)? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { scanCallback?.invoke() }

    private val scanReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            scanCallback?.invoke()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    WifiScannerScreen(
                        onScan = { callback ->
                            scanCallback = callback
                            val permissions = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
                            if (Build.VERSION.SDK_INT >= 33) {
                                permissions += Manifest.permission.NEARBY_WIFI_DEVICES
                            }
                            val missing = permissions.filter {
                                ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
                            }
                            if (missing.isNotEmpty()) permissionLauncher.launch(missing.toTypedArray())
                            else performScan(callback)
                        },
                        getNetworks = { readNetworks() },
                        wifiEnabled = { wifi.isWifiEnabled }
                    )
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(scanReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(scanReceiver, filter)
    }

    override fun onStop() {
        try { unregisterReceiver(scanReceiver) } catch (_: IllegalArgumentException) { }
        super.onStop()
    }

    private fun performScan(callback: () -> Unit) {
        if (!wifi.isWifiEnabled) {
            callback()
            return
        }
        try {
            wifi.startScan()
            callback()
        } catch (_: SecurityException) {
            callback()
        }
    }

    @Suppress("DEPRECATION")
    private fun readNetworks(): List<NetworkRow> {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return emptyList()
        return try {
            wifi.scanResults
                .sortedByDescending { it.level }
                .map { result ->
                    NetworkRow(
                        ssid = result.SSID.ifBlank { "<Hidden SSID>" },
                        bssid = result.BSSID ?: "—",
                        security = result.capabilities ?: "Unknown",
                        frequency = result.frequency,
                        rssi = result.level,
                        level = WifiManager.calculateSignalLevel(result.level, 5)
                    )
                }
        } catch (_: SecurityException) { emptyList() }
    }
}

@Composable
private fun WifiScannerScreen(
    onScan: (() -> Unit) -> Unit,
    getNetworks: () -> List<NetworkRow>,
    wifiEnabled: () -> Boolean
) {
    var networks by remember { mutableStateOf(emptyList<NetworkRow>()) }
    var status by remember { mutableStateOf("برای مشاهده شبکه‌های اطراف، اسکن را اجرا کنید.") }
    var scanning by remember { mutableStateOf(false) }

    fun refresh() {
        networks = getNetworks()
        status = if (networks.isEmpty()) "نتیجه‌ای دریافت نشد؛ مجوز مکان و روشن بودن Wi‑Fi را بررسی کنید." else "${networks.size} شبکه پیدا شد."
        scanning = false
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("BoopSuite", style = MaterialTheme.typography.headlineMedium)
        Text("تحلیل‌گر شبکه‌های Wi‑Fi", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = {
                scanning = true
                status = "در حال درخواست اسکن…"
                if (!wifiEnabled()) {
                    status = "Wi‑Fi خاموش است؛ آن را روشن کنید."
                    scanning = false
                } else onScan { refresh() }
            },
            enabled = !scanning,
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (scanning) "در حال اسکن…" else "اسکن شبکه‌های اطراف") }
        Spacer(Modifier.height(8.dp))
        Text(status, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(12.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(networks) { network ->
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(network.ssid, style = MaterialTheme.typography.titleMedium)
                        Text("BSSID: ${network.bssid}")
                        Text("امنیت: ${network.security}")
                        Text("کانال/فرکانس: ${network.frequency} MHz")
                        Text("قدرت سیگنال: ${network.rssi} dBm  •  سطح: ${network.level}/4")
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "توجه: اندروید ممکن است اسکن‌ها را محدود کند. این نسخه از API رسمی دستگاه استفاده می‌کند و جایگزین Monitor Mode لینوکس نیست.",
            style = MaterialTheme.typography.bodySmall
        )
    }
}
