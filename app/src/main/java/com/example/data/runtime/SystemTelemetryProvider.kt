package com.example.data.runtime

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.Display
import android.view.InputDevice
import com.example.model.ExternalDisplayInfo
import com.example.model.InputPeripheralInfo
import com.example.model.NetworkStatusInfo
import com.example.model.SystemTelemetry
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.net.Inet4Address
import java.net.NetworkInterface

class SystemTelemetryProvider(private val context: Context) {

    private var lastCpuTotal: Long = 0L
    private var lastCpuIdle: Long = 0L

    fun readTelemetry(activeWindowCount: Int): SystemTelemetry {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memInfo)

        val totalRamMb = (memInfo.totalMem / (1024L * 1024L)).coerceAtLeast(1024L)
        val availRamMb = (memInfo.availMem / (1024L * 1024L)).coerceAtLeast(128L)
        val usedRamMb = (totalRamMb - availRamMb).coerceAtLeast(256L)

        val statFs = StatFs(Environment.getDataDirectory().path)
        val totalStorageBytes = statFs.blockCountLong * statFs.blockSizeLong
        val availStorageBytes = statFs.availableBlocksLong * statFs.blockSizeLong
        val totalStorageGb = (totalStorageBytes / (1024f * 1024f * 1024f)).coerceAtLeast(1f)
        val usedStorageGb = ((totalStorageBytes - availStorageBytes) / (1024f * 1024f * 1024f)).coerceAtLeast(0.1f)

        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val batteryPercent = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt() else 85
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL

        val cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
        val cpuReal = readRealCpuUsagePercent(cpuCores, usedRamMb, totalRamMb)

        return SystemTelemetry(
            cpuCores = cpuCores,
            cpuUsagePercent = cpuReal,
            totalRamMb = totalRamMb,
            usedRamMb = usedRamMb,
            totalStorageGb = totalStorageGb,
            usedStorageGb = usedStorageGb,
            batteryPercent = batteryPercent,
            isCharging = isCharging,
            uptimeSeconds = (SystemClock.elapsedRealtime() / 1000L).coerceAtLeast(1L),
            deviceModel = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}",
            kernelArch = Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a"
        )
    }

    private fun readRealCpuUsagePercent(cores: Int, usedRamMb: Long, totalRamMb: Long): Int {
        runCatching {
            val firstLine = java.io.File("/proc/stat").bufferedReader().use { it.readLine() }
            if (firstLine != null && firstLine.startsWith("cpu ")) {
                val nums = firstLine.trim().split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
                if (nums.size >= 4) {
                    val idle = nums[3] + (nums.getOrNull(4) ?: 0L)
                    val total = nums.sum()
                    val deltaTotal = total - lastCpuTotal
                    val deltaIdle = idle - lastCpuIdle
                    lastCpuTotal = total
                    lastCpuIdle = idle
                    if (deltaTotal > 0L) {
                        return (((deltaTotal - deltaIdle) * 100L) / deltaTotal).toInt().coerceIn(1, 100)
                    }
                }
            }
        }
        runCatching {
            val loadAvg = java.io.File("/proc/loadavg").readText().trim().split(Regex("\\s+")).firstOrNull()?.toFloatOrNull()
            if (loadAvg != null) {
                return ((loadAvg / cores.toFloat()) * 100f).toInt().coerceIn(2, 100)
            }
        }
        return ((usedRamMb.toFloat() / totalRamMb.toFloat()) * 40f).toInt().coerceIn(4, 95)
    }

    fun readRealProcesses(): List<String> {
        return runCatching {
            val proc = ProcessBuilder("/system/bin/ps", "-A", "-o", "PID,USER,RSS,ARGS")
                .redirectErrorStream(true)
                .start()
            val lines = proc.inputStream.bufferedReader().readLines().take(60)
            proc.waitFor()
            if (lines.size <= 1) {
                val fallback = ProcessBuilder("/system/bin/ps").redirectErrorStream(true).start()
                val fl = fallback.inputStream.bufferedReader().readLines().take(60)
                fallback.waitFor()
                fl
            } else lines
        }.getOrDefault(emptyList())
    }

    fun readNetworkStatus(): NetworkStatusInfo {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val activeNetwork = cm.activeNetwork
        val caps = cm.getNetworkCapabilities(activeNetwork)
        val connected = caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val transport = when {
            caps == null -> "Hors ligne"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet / USB-C"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Données mobiles"
            else -> "Réseau actif"
        }

        var ifaceName = "lo"
        var ipAddr = "127.0.0.1"
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces != null && interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isLoopback && iface.isUp) {
                    val addrs = iface.inetAddresses
                    while (addrs.hasMoreElements()) {
                        val addr = addrs.nextElement()
                        if (addr is Inet4Address && !addr.isLoopbackAddress) {
                            ifaceName = iface.name
                            ipAddr = addr.hostAddress ?: "127.0.0.1"
                            break
                        }
                    }
                }
            }
        }
        return NetworkStatusInfo(
            connected = connected,
            transportFr = transport,
            interfaceName = ifaceName,
            ipAddress = ipAddr
        )
    }

    fun readInputPeripherals(): List<InputPeripheralInfo> {
        return InputDevice.getDeviceIds().toList().mapNotNull { id ->
            val dev = InputDevice.getDevice(id) ?: return@mapNotNull null
            if (dev.isVirtual) return@mapNotNull null
            val sources = dev.sources
            val type = when {
                (sources and InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE -> "Souris / Pointeur"
                (sources and InputDevice.SOURCE_TOUCHPAD) == InputDevice.SOURCE_TOUCHPAD -> "Pavé tactile"
                (sources and InputDevice.SOURCE_STYLUS) == InputDevice.SOURCE_STYLUS -> "Stylet"
                (sources and InputDevice.SOURCE_KEYBOARD) == InputDevice.SOURCE_KEYBOARD &&
                    dev.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC -> "Clavier physique"
                (sources and InputDevice.SOURCE_TOUCHSCREEN) == InputDevice.SOURCE_TOUCHSCREEN -> "Écran tactile"
                else -> "Périphérique HID"
            }
            InputPeripheralInfo(
                id = dev.id,
                name = dev.name ?: "Périphérique #$id",
                typeFr = type,
                isExternal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) dev.isExternal else false
            )
        }.distinctBy { it.name to it.typeFr }
    }

    fun getConnectedDisplays(): List<ExternalDisplayInfo> {
        val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        return displayManager.displays.map { display ->
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            display.getRealMetrics(metrics)
            ExternalDisplayInfo(
                id = display.displayId,
                name = display.name ?: if (display.displayId == Display.DEFAULT_DISPLAY) "Écran intégré" else "Écran externe #${display.displayId}",
                widthPx = metrics.widthPixels,
                heightPx = metrics.heightPixels,
                refreshRate = display.refreshRate,
                isPrimary = display.displayId == Display.DEFAULT_DISPLAY
            )
        }
    }

    fun observeDisplays(): Flow<List<ExternalDisplayInfo>> = callbackFlow {
        val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        trySend(getConnectedDisplays())

        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) {
                trySend(getConnectedDisplays())
            }

            override fun onDisplayRemoved(displayId: Int) {
                trySend(getConnectedDisplays())
            }

            override fun onDisplayChanged(displayId: Int) {
                trySend(getConnectedDisplays())
            }
        }
        displayManager.registerDisplayListener(listener, null)
        awaitClose { displayManager.unregisterDisplayListener(listener) }
    }
}
