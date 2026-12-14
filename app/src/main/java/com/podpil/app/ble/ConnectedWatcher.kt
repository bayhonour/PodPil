package com.podpil.app.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ConnectedHeadset(
    val name: String,
    val address: String,
    val level: Int?,
)

/**
 * Bluetooth ile bağlı kulaklığı ve Android'in ondan aldığı pil seviyesini izler.
 * AirPods, bağlıyken pil bilgisini Apple'ın HFP komutu ile telefona bildirir;
 * Android bunu tek ortak değer olarak saklar.
 */
@SuppressLint("MissingPermission")
object ConnectedWatcher {

    private const val ACTION_BATTERY = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
    private const val EXTRA_BATTERY = "android.bluetooth.device.extra.BATTERY_LEVEL"

    private val _state = MutableStateFlow<ConnectedHeadset?>(null)
    val state: StateFlow<ConnectedHeadset?> = _state.asStateFlow()

    private val main = Handler(Looper.getMainLooper())
    private val clients = mutableSetOf<String>()
    private val levels = mutableMapOf<String, Int>()
    private var appContext: Context? = null
    private var a2dp: BluetoothProfile? = null
    private var headset: BluetoothProfile? = null
    private var registered = false

    fun acquire(context: Context, tag: String) = main.post {
        appContext = context.applicationContext
        val first = clients.isEmpty()
        clients += tag
        if (first) start() else refresh()
    }

    fun release(tag: String) = main.post {
        if (clients.remove(tag) && clients.isEmpty()) stop()
    }

    private fun adapter(ctx: Context): BluetoothAdapter? =
        (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    private val listener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (profile == BluetoothProfile.A2DP) a2dp = proxy
            if (profile == BluetoothProfile.HEADSET) headset = proxy
            refresh()
        }

        override fun onServiceDisconnected(profile: Int) {
            if (profile == BluetoothProfile.A2DP) a2dp = null
            if (profile == BluetoothProfile.HEADSET) headset = null
            refresh()
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val device = IntentCompat.getParcelableExtra(i, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            if (i.action == ACTION_BATTERY && device != null) {
                val lvl = i.getIntExtra(EXTRA_BATTERY, -1)
                if (lvl in 0..100) levels[device.address] = lvl else levels.remove(device.address)
            }
            if (i.action == BluetoothAdapter.ACTION_STATE_CHANGED) {
                val ctx = appContext
                if (ctx != null && clients.isNotEmpty()) {
                    stopProxies(ctx)
                    openProxies(ctx)
                }
            }
            // Profil bağlantısı oturana kadar kısa bir gecikmeyle tekrar bak.
            refresh()
            main.postDelayed({ refresh() }, 1_500)
        }
    }

    private val poll = object : Runnable {
        override fun run() {
            refresh()
            if (clients.isNotEmpty()) main.postDelayed(this, 20_000)
        }
    }

    private fun start() {
        val ctx = appContext ?: return
        if (!registered) {
            val f = IntentFilter().apply {
                addAction(ACTION_BATTERY)
                addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
                addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
                addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
                addAction("android.bluetooth.a2dp.profile.action.CONNECTION_STATE_CHANGED")
                addAction("android.bluetooth.headset.profile.action.CONNECTION_STATE_CHANGED")
            }
            runCatching {
                ContextCompat.registerReceiver(ctx, receiver, f, ContextCompat.RECEIVER_EXPORTED)
                registered = true
            }
        }
        openProxies(ctx)
        main.removeCallbacks(poll)
        main.post(poll)
    }

    private fun stop() {
        val ctx = appContext ?: return
        main.removeCallbacks(poll)
        if (registered) {
            runCatching { ctx.unregisterReceiver(receiver) }
            registered = false
        }
        stopProxies(ctx)
        _state.value = null
    }

    private fun openProxies(ctx: Context) {
        val ad = adapter(ctx) ?: return
        runCatching {
            ad.getProfileProxy(ctx, listener, BluetoothProfile.A2DP)
            ad.getProfileProxy(ctx, listener, BluetoothProfile.HEADSET)
        }
    }

    private fun stopProxies(ctx: Context) {
        val ad = adapter(ctx)
        runCatching { a2dp?.let { ad?.closeProfileProxy(BluetoothProfile.A2DP, it) } }
        runCatching { headset?.let { ad?.closeProfileProxy(BluetoothProfile.HEADSET, it) } }
        a2dp = null
        headset = null
    }

    private fun refresh() {
        val devices = try {
            ((a2dp?.connectedDevices ?: emptyList()) + (headset?.connectedDevices ?: emptyList()))
                .distinctBy { it.address }
        } catch (_: SecurityException) {
            emptyList()
        }
        if (devices.isEmpty()) {
            _state.value = null
            return
        }
        val device = devices.firstOrNull { nameOf(it).contains("AirPods", ignoreCase = true) }
            ?: devices.firstOrNull { nameOf(it).contains("Beats", ignoreCase = true) }
            ?: devices.first()
        val level = levels[device.address] ?: reflectBattery(device)
        _state.value = ConnectedHeadset(nameOf(device), device.address, level)
    }

    private fun nameOf(d: BluetoothDevice): String = try {
        val alias = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) d.alias else null
        alias ?: d.name ?: "Bluetooth kulaklık"
    } catch (_: Throwable) {
        "Bluetooth kulaklık"
    }

    /** Android'in sakladığı pil değeri (gizli API, çoğu cihazda erişilebilir). */
    private fun reflectBattery(d: BluetoothDevice): Int? = try {
        val v = BluetoothDevice::class.java.getMethod("getBatteryLevel").invoke(d) as Int
        if (v in 0..100) v else null
    } catch (_: Throwable) {
        null
    }
}
