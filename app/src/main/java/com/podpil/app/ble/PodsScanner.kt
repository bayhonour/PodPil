package com.podpil.app.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Uygulama genelinde tek BLE tarayıcı. Ekran ve arka plan servisi "istemci" olarak
 * bağlanır; ekran açıkken düşük gecikmeli, yalnızca servis varken düşük güç modunda tarar.
 */
@SuppressLint("MissingPermission")
object PodsScanner {

    private const val TAG = "PodsScanner"
    private const val APPLE_ID = 0x004C
    private const val SELECT_WINDOW_MS = 4_000L
    private const val STALE_MS = 12_000L
    private const val MIN_RSSI = -88

    private val _state = MutableStateFlow<PodsStatus?>(null)
    val state: StateFlow<PodsStatus?> = _state.asStateFlow()

    /** Tanı: görülen Apple sinyali ve çözülebilen AirPods paketi sayısı. */
    private val _stats = MutableStateFlow(0 to 0)
    val stats: StateFlow<Pair<Int, Int>> = _stats.asStateFlow()

    /** Tanı: görülen Apple mesaj tipleri ve son 0x07 (yoksa son Apple) verisi. */
    private val _debug = MutableStateFlow("")
    val debug: StateFlow<String> = _debug.asStateFlow()
    private val seenTypes = sortedSetOf<Int>()
    private var lastProximityHex: String? = null

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    private val main = Handler(Looper.getMainLooper())
    private val clients = linkedMapOf<String, Boolean>()
    private var appContext: Context? = null
    private var scanner: BluetoothLeScanner? = null
    private var activeMode: Int? = null
    private var lastSeenAt = 0L
    private var startedAt = 0L
    private var lastSavedAt = 0L

    /** Son görülen ayrıntılı durum ve zamanı (duvar saati, ms) — kalıcı. */
    private val _lastKnown = MutableStateFlow<Pair<PodsStatus, Long>?>(null)
    val lastKnown: StateFlow<Pair<PodsStatus, Long>?> = _lastKnown.asStateFlow()

    /** Android uzun süren taramayı ~30 dk sonra pasife çeker; bundan önce tazeleriz. */
    private const val REFRESH_MS = 8 * 60_000L

    private class Seen(val at: Long, val status: PodsStatus)
    private val recent = ArrayDeque<Seen>()

    fun isBluetoothOn(context: Context): Boolean =
        try { adapter(context)?.isEnabled == true } catch (_: SecurityException) { false }

    /** [lowLatency] = ekran açıkken hızlı güncelleme. */
    fun acquire(context: Context, tag: String, lowLatency: Boolean) = onMain {
        appContext = context.applicationContext
        if (_lastKnown.value == null) _lastKnown.value = PodsCache.load(context.applicationContext)
        clients[tag] = lowLatency
        val age = SystemClock.elapsedRealtime() - startedAt
        // Ekran her açıldığında taze tarama (Android'in 30 sn'de 5 başlatma sınırına takılmadan).
        reconcile(force = !_scanning.value || (lowLatency && age > 30_000))
    }

    fun release(tag: String) = onMain {
        if (clients.remove(tag) != null) reconcile(force = false)
    }

    /** Bluetooth yeniden açıldığında vb. taramayı tazeler. */
    fun restart() = onMain { if (clients.isNotEmpty()) reconcile(force = true) }

    private fun reconcile(force: Boolean) {
        val desired = when {
            clients.isEmpty() -> null
            clients.values.any { it } -> ScanSettings.SCAN_MODE_LOW_LATENCY
            else -> ScanSettings.SCAN_MODE_LOW_POWER
        }
        if (!force && desired == activeMode) return
        stopScan()
        if (desired == null) {
            recent.clear()
            _state.value = null
        } else {
            startScan(desired)
        }
    }

    private fun startScan(mode: Int) {
        val ctx = appContext ?: return
        val adapter = adapter(ctx)
        if (adapter == null || !isBluetoothOn(ctx)) {
            _scanning.value = false
            return
        }
        val leScanner = adapter.bluetoothLeScanner ?: run { _scanning.value = false; return }

        val filter = ScanFilter.Builder()
            .setManufacturerData(APPLE_ID, byteArrayOf(0x07), byteArrayOf(0xFF.toByte()))
            .build()
        val settings = ScanSettings.Builder()
            .setScanMode(mode)
            .setReportDelay(0)
            .build()

        // Ekran açıkken filtresiz tarama (bazı cihazlarda donanım filtresi Apple verisini kaçırıyor),
        // arka planda ise ekran kapalıyken de çalışması için filtreli tarama.
        val filters = if (mode == ScanSettings.SCAN_MODE_LOW_LATENCY) emptyList<ScanFilter>() else listOf(filter)

        try {
            leScanner.startScan(filters, settings, callback)
            scanner = leScanner
            activeMode = mode
            _scanning.value = true
            startedAt = SystemClock.elapsedRealtime()
            main.removeCallbacks(tick)
            main.postDelayed(tick, 1_000)
        } catch (e: SecurityException) {
            Log.w(TAG, "İzin yok", e)
            _scanning.value = false
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Bluetooth hazır değil", e)
            _scanning.value = false
        }
    }

    private fun stopScan() {
        main.removeCallbacks(tick)
        try {
            val ctx = appContext
            if (ctx != null && isBluetoothOn(ctx)) scanner?.stopScan(callback)
        } catch (e: Exception) {
            Log.w(TAG, "Tarama durdurulamadı", e)
        }
        scanner = null
        activeMode = null
        _scanning.value = false
    }

    private val callback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) = handle(result)

        override fun onBatchScanResults(results: MutableList<ScanResult>) {
            results.forEach { handle(it) }
        }

        override fun onScanFailed(errorCode: Int) {
            Log.w(TAG, "Tarama hatası: $errorCode")
            main.post {
                activeMode = null
                _scanning.value = false
                main.postDelayed({ if (clients.isNotEmpty() && !_scanning.value) reconcile(true) }, 5_000)
            }
        }
    }

    private fun handle(result: ScanResult) {
                val data = result.scanRecord?.getManufacturerSpecificData(APPLE_ID) ?: return
        val parsed = if (result.rssi >= MIN_RSSI) PodsParser.parse(data, result.rssi) else null
        val types = PodsParser.types(data)
        val prox = PodsParser.findProximity(data)
        val hex = PodsParser.hex(prox ?: data)
        main.post {
            seenTypes.addAll(types)
            if (prox != null) lastProximityHex = hex
            _debug.value = "Tipler: " + seenTypes.joinToString(", ") { "%02X".format(it) } +
                "\nSon: " + (lastProximityHex ?: hex) + "  (${result.rssi} dBm)"
            val (apple, pods) = _stats.value
            _stats.value = (apple + 1) to (pods + if (parsed != null) 1 else 0)
        }
        if (parsed == null) return
        val now = SystemClock.elapsedRealtime()
        main.post {
            recent.addLast(Seen(now, parsed))
            lastSeenAt = now
            publish(now)
        }
    }

    /** Yakındaki birden çok kulaklık arasından en güçlü sinyali seçer. */
    private fun publish(now: Long) {
        while (recent.isNotEmpty() && now - recent.first().at > SELECT_WINDOW_MS) recent.removeFirst()
        val best = recent.maxByOrNull { it.status.rssi }?.status
        if (best != null) {
            _state.value = best
            val wall = System.currentTimeMillis()
            _lastKnown.value = best to wall
            if (now - lastSavedAt > 5_000) {
                lastSavedAt = now
                appContext?.let { PodsCache.save(it, best, wall) }
            }
        } else if (now - lastSeenAt > STALE_MS) {
            _state.value = null
        }
    }

    private val tick: Runnable = object : Runnable {
        override fun run() {
            val now = SystemClock.elapsedRealtime()
            val mode = activeMode
            if (_scanning.value && mode != null && now - startedAt > REFRESH_MS) {
                stopScan()
                startScan(mode)
                return
            }
            publish(now)
            if (_scanning.value) main.postDelayed(this, 1_000)
        }
    }

    private fun adapter(context: Context): BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    private inline fun onMain(crossinline block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post { block() }
    }
}
