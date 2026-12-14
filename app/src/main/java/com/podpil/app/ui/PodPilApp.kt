package com.podpil.app.ui

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.podpil.app.Perms
import com.podpil.app.Prefs
import com.podpil.app.ble.ConnectedHeadset
import com.podpil.app.ble.ConnectedWatcher
import com.podpil.app.ble.Pod
import com.podpil.app.ble.PodKind
import com.podpil.app.ble.PodsScanner
import com.podpil.app.ble.PodsStatus
import com.podpil.app.service.PodsService

private enum class Screen { PERMISSION, BLUETOOTH_OFF, LOCATION_OFF, SEARCHING, CONNECTED, DEVICE }

private const val UI_TAG = "ui"

@Composable
fun PodPilApp() {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current

    var hasScan by remember { mutableStateOf(Perms.hasScan(ctx)) }
    var btOn by remember { mutableStateOf(PodsScanner.isBluetoothOn(ctx)) }
    var locOn by remember { mutableStateOf(Perms.locationEnabled(ctx)) }
    var notifyOn by remember { mutableStateOf(Prefs.notifyEnabled(ctx)) }
    var askedOnce by remember { mutableStateOf(false) }

    val status by PodsScanner.state.collectAsStateWithLifecycle()
    val connected by ConnectedWatcher.state.collectAsStateWithLifecycle()
    val lastKnown by PodsScanner.lastKnown.collectAsStateWithLifecycle()
    var lastConnected by remember { mutableStateOf<ConnectedHeadset?>(null) }
    LaunchedEffect(connected) { connected?.let { lastConnected = it } }
    var lastStatus by remember { mutableStateOf<PodsStatus?>(null) }
    LaunchedEffect(status) { status?.let { lastStatus = it } }

    // Ekran görünürken hızlı tarama
    DisposableEffect(owner, hasScan) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_START -> {
                    hasScan = Perms.hasScan(ctx)
                    btOn = PodsScanner.isBluetoothOn(ctx)
                    locOn = Perms.locationEnabled(ctx)
                    notifyOn = Prefs.notifyEnabled(ctx)
                    if (hasScan) {
                        PodsScanner.acquire(ctx, UI_TAG, lowLatency = true)
                        ConnectedWatcher.acquire(ctx, UI_TAG)
                    }
                }
                Lifecycle.Event.ON_STOP -> {
                    PodsScanner.release(UI_TAG)
                    ConnectedWatcher.release(UI_TAG)
                }
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose {
            owner.lifecycle.removeObserver(obs)
            PodsScanner.release(UI_TAG)
            ConnectedWatcher.release(UI_TAG)
        }
    }

    // Bluetooth aç/kapa takibi
    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                btOn = PodsScanner.isBluetoothOn(c)
                if (btOn) PodsScanner.restart()
            }
        }
        ContextCompat.registerReceiver(
            ctx, receiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        onDispose { runCatching { ctx.unregisterReceiver(receiver) } }
    }

    val scanLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        askedOnce = true
        hasScan = Perms.hasScan(ctx)
    }

    fun enableNotify() {
        Prefs.setNotifyEnabled(ctx, true)
        notifyOn = true
        PodsService.start(ctx)
    }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> if (granted) enableNotify() }

    LaunchedEffect(hasScan) {
        if (hasScan && Prefs.notifyEnabled(ctx)) runCatching { PodsService.start(ctx) }
    }

    val screen = when {
        !hasScan -> Screen.PERMISSION
        !btOn -> Screen.BLUETOOTH_OFF
        !locOn -> Screen.LOCATION_OFF
        status != null -> Screen.DEVICE
        connected != null -> Screen.CONNECTED
        else -> Screen.SEARCHING
    }

    val accent by animateColorAsState(
        when (screen) {
            Screen.DEVICE -> levelColor(status?.let { lowest(it) }, false)
            Screen.CONNECTED -> levelColor(connected?.level, false)
            Screen.BLUETOOTH_OFF, Screen.LOCATION_OFF -> Coral
            else -> Sky
        },
        tween(900), label = "accent",
    )

    Box(Modifier.fillMaxSize().background(Ink)) {
        AmbientGlow(accent)
        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Header(
                live = screen == Screen.DEVICE || screen == Screen.CONNECTED,
                active = screen == Screen.SEARCHING || screen == Screen.DEVICE || screen == Screen.CONNECTED,
            )

            AnimatedContent(
                targetState = screen,
                transitionSpec = {
                    (fadeIn(tween(450)) + scaleIn(tween(450), initialScale = 0.96f)) togetherWith fadeOut(tween(200))
                },
                label = "screen",
            ) { s ->
                when (s) {
                    Screen.PERMISSION -> InfoCard(
                        title = "Bluetooth ve konum izni",
                        body = "PodPil, AirPods'un yaydığı Bluetooth sinyallerini okuyarak pil seviyesini gösterir. " +
                            "Android bu tarama için konum izni ister; PodPil konumunu kullanmaz, hiçbir veri telefonundan çıkmaz.",
                        primary = "İzin ver",
                        onPrimary = { scanLauncher.launch(Perms.scan) },
                        secondary = if (askedOnce) "Uygulama ayarları" else null,
                        onSecondary = {
                            ctx.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        },
                    )
                    Screen.BLUETOOTH_OFF -> InfoCard(
                        title = "Bluetooth kapalı",
                        body = "Pil bilgisini alabilmek için Bluetooth'u açman gerekiyor.",
                        primary = "Bluetooth ayarları",
                        onPrimary = {
                            ctx.startActivity(
                                Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        },
                    )
                    Screen.LOCATION_OFF -> InfoCard(
                        title = "Konum kapalı",
                        body = "Android, Bluetooth cihazlarını görebilmek için konum servisinin açık olmasını istiyor. " +
                            "PodPil konumunu kullanmaz.",
                        primary = "Konumu aç",
                        onPrimary = {
                            ctx.startActivity(
                                Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        },
                    )
                    Screen.SEARCHING -> SearchingCard()
                    Screen.CONNECTED -> (connected ?: lastConnected)?.let { ConnectedSection(it, lastKnown) } ?: SearchingCard()
                    Screen.DEVICE -> (status ?: lastStatus)?.let { DeviceSection(it) } ?: SearchingCard()
                }
            }

            NotifyCard(
                checked = notifyOn,
                enabled = hasScan,
                onChange = { on ->
                    if (on) {
                        if (Perms.hasNotifications(ctx)) {
                            enableNotify()
                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    } else {
                        Prefs.setNotifyEnabled(ctx, false)
                        notifyOn = false
                        PodsService.stop(ctx)
                    }
                },
            )

            Text(
                "Apple pil seviyesini %10'luk adımlarla yayınlar. Değerler yaklaşık ±%5 sapabilir.",
                color = TextFaint,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

private fun lowest(s: PodsStatus): Int? =
    if (s.model.kind == PodKind.OVER_EAR) s.single.level
    else listOfNotNull(s.left.level, s.right.level).minOrNull() ?: s.case.level

/* ───────────── Arka plan ───────────── */

@Composable
private fun AmbientGlow(accent: Color) {
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        drawCircle(
            Brush.radialGradient(
                listOf(accent.copy(alpha = 0.20f), Color.Transparent),
                center = Offset(w * 0.15f, h * 0.06f),
                radius = w * 1.0f,
            ),
            radius = w * 1.0f,
            center = Offset(w * 0.15f, h * 0.06f),
        )
        drawCircle(
            Brush.radialGradient(
                listOf(Sky.copy(alpha = 0.07f), Color.Transparent),
                center = Offset(w * 0.95f, h * 0.85f),
                radius = w * 0.9f,
            ),
            radius = w * 0.9f,
            center = Offset(w * 0.95f, h * 0.85f),
        )
    }
}

/* ───────────── Başlık ───────────── */

@Composable
private fun Header(live: Boolean, active: Boolean) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("PodPil", color = TextHi, fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp)
            Text("AirPods pil durumu", color = TextDim, fontSize = 15.sp)
        }
        Row(
            Modifier
                .background(Color(0x14FFFFFF), RoundedCornerShape(50))
                .padding(start = 8.dp, end = 14.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PulseDot(if (live) Mint else if (active) Sky else TextFaint, active = active)
            Spacer(Modifier.width(6.dp))
            Text(
                when { live -> "Canlı"; active -> "Aranıyor"; else -> "Beklemede" },
                color = TextHi, fontSize = 13.sp, fontWeight = FontWeight.Medium,
            )
        }
    }
}

/* ───────────── Cihaz ───────────── */

@Composable
private fun DeviceSection(s: PodsStatus) {
    val pro = s.model.kind == PodKind.BUDS_PRO
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        GlassCard(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("YAKINDA", color = TextFaint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.6.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(s.model.name, color = TextHi, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp)
                }
                Column(horizontalAlignment = Alignment.End) {
                    SignalBars(s.signalBars)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        when (s.signalBars) { 4 -> "Çok yakın"; 3 -> "Yakın"; 2 -> "Orta"; else -> "Uzak" },
                        color = TextDim, fontSize = 12.sp,
                    )
                }
            }
        }

        if (s.model.kind == PodKind.OVER_EAR) {
            PodTile("Kulaklık", s.single, Art.OVER_EAR, pro = false, ringSize = 170, modifier = Modifier.fillMaxWidth())
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                PodTile("Sol", s.left, Art.BUD_LEFT, pro, modifier = Modifier.weight(1f))
                PodTile("Sağ", s.right, Art.BUD_RIGHT, pro, modifier = Modifier.weight(1f))
            }
            CaseTile(s.case, pro)
        }
    }
}

private fun podStatusText(pod: Pod): String = when {
    pod.level == null -> "Algılanmadı"
    pod.charging -> "Şarj oluyor"
    pod.inEar -> "Kulakta"
    else -> "Hazır"
}

@Composable
private fun PodTile(
    label: String,
    pod: Pod,
    art: Art,
    pro: Boolean,
    modifier: Modifier = Modifier,
    ringSize: Int = 124,
) {
    GlassCard(modifier) {
        Column(Modifier.fillMaxWidth().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().heightIn(min = 26.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label.uppercase(), color = TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.4.sp)
                Spacer(Modifier.weight(1f))
                when {
                    pod.inEar -> Chip("Kulakta", Sky)
                    pod.charging -> Chip("Şarjda", Mint)
                }
            }
            Spacer(Modifier.height(10.dp))
            BatteryRing(pod.level, pod.charging, ringSize.dp) {
                PodArt(
                    art, pro,
                    Modifier
                        .size((ringSize * 0.48f).dp)
                        .alpha(if (pod.level == null) 0.35f else 1f),
                )
            }
            Spacer(Modifier.height(10.dp))
            Percent(pod.level, pod.charging)
            Text(podStatusText(pod), color = TextDim, fontSize = 13.sp)
        }
    }
}

@Composable
private fun CaseTile(pod: Pod, pro: Boolean) {
    val color = levelColor(pod.level, pod.charging)
    GlassCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            BatteryRing(pod.level, pod.charging, 104.dp, stroke = 7.dp) {
                PodArt(Art.CASE, pro, Modifier.size(50.dp), led = color)
            }
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("KUTU", color = TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.4.sp)
                    if (pod.charging) {
                        Spacer(Modifier.width(8.dp))
                        Chip("Şarjda", Mint)
                    }
                }
                Spacer(Modifier.height(2.dp))
                Percent(pod.level, pod.charging, big = 36.sp)
                Text(
                    if (pod.level == null) "Kapağı açınca görünür" else if (pod.charging) "Şarj oluyor" else "Hazır",
                    color = TextDim, fontSize = 13.sp,
                )
                Spacer(Modifier.height(10.dp))
                LevelBar(pod.level, color)
            }
        }
    }
}

@Composable
private fun LevelBar(level: Int?, color: Color) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(6.dp)
            .background(Track, RoundedCornerShape(50)),
    ) {
        if (level != null && level > 0) {
            Box(
                Modifier
                    .fillMaxWidth(level / 100f)
                    .height(6.dp)
                    .background(Brush.horizontalGradient(listOf(color.copy(alpha = 0.6f), color)), RoundedCornerShape(50)),
            )
        }
    }
}

/* ───────────── Bluetooth ile bağlı ───────────── */

@Composable
private fun ConnectedSection(h: ConnectedHeadset, lastKnown: Pair<PodsStatus, Long>?) {
    val overEar = h.name.contains("Max", ignoreCase = true) ||
        h.name.contains("Solo", ignoreCase = true) || h.name.contains("Studio Pro", ignoreCase = true)
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        GlassCard(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("BLUETOOTH İLE BAĞLI", color = TextFaint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.6.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(h.name, color = TextHi, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.4).sp)
                }
                Chip("Bağlı", Mint)
            }
        }
        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                BatteryRing(h.level, false, 190.dp, stroke = 10.dp) {
                    if (overEar) {
                        PodArt(Art.OVER_EAR, false, Modifier.size(86.dp).alpha(if (h.level == null) 0.35f else 1f))
                    } else {
                        Box(Modifier.size(width = 110.dp, height = 64.dp).alpha(if (h.level == null) 0.35f else 1f)) {
                            PodArt(Art.BUD_LEFT, true, Modifier.size(64.dp).align(Alignment.CenterStart))
                            PodArt(Art.BUD_RIGHT, true, Modifier.size(64.dp).align(Alignment.CenterEnd))
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Percent(h.level, false, big = 52.sp)
                Text(
                    if (h.level == null) "Pil bilgisi bekleniyor" else "Kulaklık pili",
                    color = TextDim, fontSize = 14.sp,
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    "Kulaklıklar takılıyken pil sinyali yaymaz. Güncel sol, sağ ve kutu değerleri için " +
                        "AirPods'u kutuya koyup kapağı telefonun yanında aç.",
                    color = TextFaint, fontSize = 12.sp, lineHeight = 17.sp, textAlign = TextAlign.Center,
                )
            }
        }
        if (lastKnown != null) LastKnownCard(lastKnown.first, lastKnown.second)
    }
}

@Composable
private fun LastKnownCard(s: PodsStatus, time: Long) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(30_000)
            now = System.currentTimeMillis()
        }
    }
    val mins = ((now - time) / 60_000).coerceAtLeast(0)
    val ago = when {
        mins < 1 -> "az önce"
        mins < 60 -> "$mins dk önce"
        mins < 60 * 24 -> "${mins / 60} sa önce"
        else -> "${mins / (60 * 24)} gün önce"
    }
    val pro = s.model.kind == PodKind.BUDS_PRO
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("SON BİLİNEN DURUM", color = TextFaint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.6.sp)
                Spacer(Modifier.weight(1f))
                Text(ago, color = TextDim, fontSize = 12.sp)
            }
            Spacer(Modifier.height(16.dp))
            if (s.model.kind == PodKind.OVER_EAR) {
                MiniStat("Kulaklık", s.single, Art.OVER_EAR, false, Modifier.fillMaxWidth())
            } else {
                Row(Modifier.fillMaxWidth()) {
                    MiniStat("Sol", s.left, Art.BUD_LEFT, pro, Modifier.weight(1f))
                    MiniStat("Sağ", s.right, Art.BUD_RIGHT, pro, Modifier.weight(1f))
                    MiniStat("Kutu", s.case, Art.CASE, pro, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun MiniStat(label: String, pod: Pod, art: Art, pro: Boolean, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        BatteryRing(pod.level, false, 72.dp, stroke = 5.dp) {
            PodArt(
                art, pro, Modifier.size(32.dp).alpha(if (pod.level == null) 0.35f else 1f),
                led = levelColor(pod.level, false),
            )
        }
        Spacer(Modifier.height(6.dp))
        Percent(pod.level, false, big = 22.sp)
        Text(label, color = TextDim, fontSize = 12.sp)
    }
}

/* ───────────── Arama ───────────── */

@Composable
private fun SearchingCard() {
    val t = rememberInfiniteTransition(label = "radar")
    val p by t.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart),
        label = "r",
    )
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(220.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val maxR = size.minDimension / 2
                    for (k in 0 until 3) {
                        val f = (p + k / 3f) % 1f
                        drawCircle(
                            Sky.copy(alpha = (1f - f) * 0.45f),
                            radius = maxR * (0.28f + f * 0.72f),
                            style = Stroke(width = 1.5.dp.toPx()),
                        )
                    }
                    drawCircle(Sky.copy(alpha = 0.06f), radius = maxR * 0.34f)
                }
                PodArt(Art.CASE, pro = true, modifier = Modifier.size(78.dp), led = Sky)
            }
            Spacer(Modifier.height(8.dp))
            Text("AirPods aranıyor", color = TextHi, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text(
                "Kutunun kapağını telefonun yanında aç ya da kulaklıkları tak.",
                color = TextDim, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center,
            )
            val stats by PodsScanner.stats.collectAsStateWithLifecycle()
            Spacer(Modifier.height(14.dp))
            val debug by PodsScanner.debug.collectAsStateWithLifecycle()
            Text(
                "Apple sinyali: ${stats.first}  ·  AirPods paketi: ${stats.second}",
                color = TextFaint, fontSize = 12.sp, textAlign = TextAlign.Center,
            )
            if (debug.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                androidx.compose.foundation.text.selection.SelectionContainer {
                    Text(
                        debug,
                        color = TextFaint, fontSize = 11.sp, lineHeight = 15.sp, textAlign = TextAlign.Center,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    )
                }
            }
        }
    }
}

/* ───────────── Bilgi / izin ───────────── */

@Composable
private fun InfoCard(
    title: String,
    body: String,
    primary: String,
    onPrimary: () -> Unit,
    secondary: String? = null,
    onSecondary: () -> Unit = {},
) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(120.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    drawCircle(
                        Brush.radialGradient(listOf(Sky.copy(alpha = 0.22f), Color.Transparent)),
                        radius = size.minDimension / 2,
                    )
                }
                PodArt(Art.CASE, pro = true, modifier = Modifier.size(64.dp), led = Sky)
            }
            Spacer(Modifier.height(10.dp))
            Text(title, color = TextHi, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(body, color = TextDim, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = onPrimary,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Ink),
            ) {
                Text(primary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
            if (secondary != null) {
                TextButton(onClick = onSecondary) {
                    Text(secondary, color = TextDim)
                }
            }
        }
    }
}

/* ───────────── Bildirim ayarı ───────────── */

@Composable
private fun NotifyCard(checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    GlassCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Bildirimde göster", color = TextHi, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(2.dp))
                Text(
                    "Pil durumunu bildirim panelinden arka planda takip et",
                    color = TextDim, fontSize = 13.sp, lineHeight = 18.sp,
                )
            }
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = checked,
                onCheckedChange = onChange,
                enabled = enabled,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Ink,
                    checkedTrackColor = Mint,
                    checkedBorderColor = Mint,
                    uncheckedThumbColor = TextDim,
                    uncheckedTrackColor = Color(0x14FFFFFF),
                    uncheckedBorderColor = Color(0x22FFFFFF),
                ),
            )
        }
    }
}
