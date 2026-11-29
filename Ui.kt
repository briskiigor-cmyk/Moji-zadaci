package com.pametnidom

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.rtsp.RtspMediaSource
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

// ---------- osnovni elementi ----------

@Composable
fun T(
    text: String,
    modifier: Modifier = Modifier,
    size: TextUnit = 14.sp,
    color: Color = Color.Unspecified,
    weight: FontWeight = FontWeight.Normal,
    maxLines: Int = Int.MAX_VALUE,
    spacing: TextUnit = TextUnit.Unspecified,
) {
    val sk = LocalSkin.current
    Text(
        text = text,
        modifier = modifier,
        color = if (color == Color.Unspecified) sk.fg else color,
        fontSize = size,
        fontWeight = weight,
        fontFamily = sk.font,
        letterSpacing = spacing,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit, dot: Color? = null) {
    val sk = LocalSkin.current
    val bg = if (selected) sk.accent else sk.surface
    val fg = if (selected) sk.accentInk else sk.fg
    Row(
        Modifier
            .clip(sk.pill)
            .background(bg)
            .border(1.dp, if (selected) sk.accent else sk.line, sk.pill)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (dot != null) {
            Box(Modifier.size(12.dp).background(dot, sk.pill).border(1.dp, Color(0x88808080), sk.pill))
        }
        T(text, color = fg, size = 14.sp, maxLines = 1)
    }
}

// ---------- vremenske ikone ----------

@Composable
fun WeatherIcon(kind: WIcon, size: Dp, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val sw = w * 0.07f
        fun sun(cx: Float, cy: Float, r: Float) {
            drawCircle(color, r, Offset(cx, cy), style = Stroke(width = sw, cap = StrokeCap.Round))
            for (i in 0 until 8) {
                val a = Math.toRadians(i * 45.0)
                val c = cos(a).toFloat()
                val s = sin(a).toFloat()
                drawLine(
                    color, Offset(cx + c * r * 1.45f, cy + s * r * 1.45f),
                    Offset(cx + c * r * 1.9f, cy + s * r * 1.9f), strokeWidth = sw, cap = StrokeCap.Round,
                )
            }
        }
        fun cloud(ox: Float, oy: Float, k: Float) {
            drawCircle(color, w * 0.17f * k, Offset(ox + w * 0.35f * k, oy + w * 0.55f * k))
            drawCircle(color, w * 0.22f * k, Offset(ox + w * 0.55f * k, oy + w * 0.45f * k))
            drawCircle(color, w * 0.15f * k, Offset(ox + w * 0.72f * k, oy + w * 0.58f * k))
            drawRoundRect(
                color, Offset(ox + w * 0.2f * k, oy + w * 0.55f * k),
                Size(w * 0.67f * k, w * 0.2f * k), CornerRadius(w * 0.1f * k),
            )
        }
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            drawLine(color, Offset(x1, y1), Offset(x2, y2), strokeWidth = sw, cap = StrokeCap.Round)

        when (kind) {
            WIcon.SUN -> sun(w * 0.5f, w * 0.5f, w * 0.19f)
            WIcon.PART -> {
                sun(w * 0.36f, w * 0.34f, w * 0.14f)
                cloud(w * 0.12f, w * 0.12f, 0.82f)
            }
            WIcon.CLOUD -> cloud(0f, 0f, 1f)
            WIcon.FOG -> {
                line(w * 0.2f, w * 0.35f, w * 0.8f, w * 0.35f)
                line(w * 0.15f, w * 0.5f, w * 0.85f, w * 0.5f)
                line(w * 0.25f, w * 0.65f, w * 0.75f, w * 0.65f)
            }
            WIcon.RAIN -> {
                cloud(0f, -w * 0.12f, 1f)
                line(w * 0.35f, w * 0.72f, w * 0.3f, w * 0.85f)
                line(w * 0.52f, w * 0.72f, w * 0.47f, w * 0.85f)
                line(w * 0.69f, w * 0.72f, w * 0.64f, w * 0.85f)
            }
            WIcon.SNOW -> {
                cloud(0f, -w * 0.12f, 1f)
                drawCircle(color, sw * 0.8f, Offset(w * 0.35f, w * 0.8f))
                drawCircle(color, sw * 0.8f, Offset(w * 0.52f, w * 0.85f))
                drawCircle(color, sw * 0.8f, Offset(w * 0.69f, w * 0.8f))
            }
            WIcon.STORM -> {
                cloud(0f, -w * 0.12f, 1f)
                line(w * 0.55f, w * 0.68f, w * 0.45f, w * 0.8f)
                line(w * 0.45f, w * 0.8f, w * 0.58f, w * 0.8f)
                line(w * 0.58f, w * 0.8f, w * 0.48f, w * 0.93f)
            }
        }
    }
}

// ---------- sat i vrijeme ----------

private val MONTHS = arrayOf(
    "januar", "februar", "mart", "april", "maj", "juni",
    "juli", "august", "septembar", "oktobar", "novembar", "decembar",
)
private val WEEKDAYS = arrayOf("Ponedjeljak", "Utorak", "Srijeda", "Četvrtak", "Petak", "Subota", "Nedjelja")

private fun dateText(n: LocalDateTime) =
    "${WEEKDAYS[n.dayOfWeek.value - 1]}, ${n.dayOfMonth}. ${MONTHS[n.monthValue - 1]} ${n.year}."

private fun greeting(h: Int) = when {
    h < 5 -> "Laku noć"
    h < 11 -> "Dobro jutro"
    h < 18 -> "Dobar dan"
    else -> "Dobro veče"
}

@Composable
fun ClockCard(modifier: Modifier = Modifier) {
    val sk = LocalSkin.current
    val now by produceState(LocalDateTime.now()) {
        while (true) {
            value = LocalDateTime.now()
            delay(1000)
        }
    }
    Column(modifier.card().padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            T("%02d:%02d".format(now.hour, now.minute), size = 76.sp, color = sk.time, weight = FontWeight.SemiBold)
            T(
                "%02d".format(now.second), size = 26.sp, color = sk.muted,
                modifier = Modifier.padding(start = 8.dp, bottom = 12.dp),
            )
        }
        T(dateText(now), size = 16.sp, color = sk.muted)
    }
}

@Composable
fun WeatherCard(w: Weather?, note: String, modifier: Modifier = Modifier) {
    val sk = LocalSkin.current
    Column(modifier.card().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (w == null) {
            T(if (note.isBlank()) "Učitavam vrijeme..." else note, color = sk.muted)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                WeatherIcon(wIcon(w.code), 56.dp, sk.accent)
                Column {
                    T("${w.temp.roundToInt()}°", size = 42.sp, weight = FontWeight.SemiBold)
                    T(wText(w.code), color = sk.muted)
                }
                Spacer(Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End) {
                    T("Osjet ${w.feels.roundToInt()}°", size = 13.sp, color = sk.muted)
                    T("Vjetar ${w.wind.roundToInt()} km/h", size = 13.sp, color = sk.muted)
                    T("Vlaga ${w.humidity} %", size = 13.sp, color = sk.muted)
                }
            }
            Row(Modifier.fillMaxWidth()) {
                w.days.forEach { d ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        T(d.label, size = 12.sp, color = sk.muted)
                        WeatherIcon(wIcon(d.code), 24.dp, sk.fg)
                        T("${d.max.roundToInt()}°", size = 13.sp, weight = FontWeight.SemiBold)
                        T("${d.min.roundToInt()}°", size = 12.sp, color = sk.muted)
                    }
                }
            }
        }
    }
}

// ---------- uređaji ----------

@Composable
fun DeviceCard(
    d: Device,
    onToggle: () -> Unit,
    onLevel: (Int) -> Unit,
    onCamera: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sk = LocalSkin.current
    val isOn = d.on == true && d.online
    val clickable = if (d.kind == Kind.CAMERA && d.rtsp != null) Modifier.clickable(onClick = onCamera) else Modifier
    Column(
        modifier.card(on = isOn, alert = d.alert).then(clickable).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            T(d.kind.label.uppercase(), size = 11.sp, color = sk.muted, spacing = 1.sp)
            val on = d.on
            if (on != null) {
                Switch(
                    checked = on, onCheckedChange = { onToggle() }, enabled = d.online,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = sk.accentInk, checkedTrackColor = sk.accent,
                        uncheckedThumbColor = sk.muted, uncheckedTrackColor = sk.surface2,
                        uncheckedBorderColor = sk.line,
                    ),
                )
            } else if (d.alert) {
                Box(Modifier.background(Warn, sk.pill).padding(horizontal = 9.dp, vertical = 3.dp)) {
                    T("Pažnja", size = 12.sp, color = Color(0xFF1A1200), weight = FontWeight.SemiBold)
                }
            } else {
                Spacer(Modifier.size(48.dp))
            }
        }
        T(d.name, size = 16.sp, weight = FontWeight.SemiBold)
        T(d.brand, size = 12.sp, color = sk.muted)
        T(d.status, size = 14.sp)
        val lv = d.level
        if (d.kind == Kind.LIGHT && lv != null && d.on == true && d.online) {
            var v by remember(lv) { mutableFloatStateOf(lv.toFloat()) }
            Slider(
                value = v, onValueChange = { v = it }, onValueChangeFinished = { onLevel(v.roundToInt()) },
                valueRange = 1f..100f,
                colors = SliderDefaults.colors(
                    thumbColor = sk.accent, activeTrackColor = sk.accent, inactiveTrackColor = sk.surface2,
                ),
            )
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
fun RtspPlayer(url: String, modifier: Modifier = Modifier) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var err by remember { mutableStateOf<String?>(null) }
    val player = remember(url) {
        ExoPlayer.Builder(ctx).build().apply {
            val src = RtspMediaSource.Factory().setForceUseRtpTcp(true).createMediaSource(MediaItem.fromUri(url))
            setMediaSource(src)
            addListener(object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    err = "Nema slike. Provjeri IP kamere i Camera Account."
                }
            })
            prepare()
            playWhenReady = true
        }
    }
    androidx.compose.runtime.DisposableEffect(player) { onDispose { player.release() } }
    Box(modifier) {
        AndroidView(
            factory = { c -> PlayerView(c).apply { this.player = player; useController = false } },
            modifier = Modifier.fillMaxSize(),
        )
        err?.let { T(it, color = Color.White, modifier = Modifier.align(Alignment.Center).padding(16.dp)) }
    }
}

@Composable
fun CameraDialog(d: Device, onClose: () -> Unit) {
    val sk = LocalSkin.current
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxWidth(0.92f).background(sk.bg, sk.shape).card().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                T(d.name, size = 18.sp, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, "Zatvori", tint = sk.fg) }
            }
            Box(Modifier.fillMaxWidth().aspectRatio(16 / 9f).background(Color.Black)) {
                RtspPlayer(d.rtsp ?: "", Modifier.fillMaxSize())
            }
        }
    }
}

// ---------- glavni ekran ----------

@Composable
fun DashboardScreen(vm: DashboardViewModel) {
    val s by vm.state.collectAsStateWithLifecycle()
    val sk = SKINS.firstOrNull { it.id == s.skinId } ?: SKINS[0]
    val scheme = if (sk.dark) {
        darkColorScheme(primary = sk.accent, onPrimary = sk.accentInk, surface = sk.surface, onSurface = sk.fg, background = sk.bg, onBackground = sk.fg)
    } else {
        lightColorScheme(primary = sk.accent, onPrimary = sk.accentInk, surface = sk.surface, onSurface = sk.fg, background = sk.bg, onBackground = sk.fg)
    }
    CompositionLocalProvider(LocalSkin provides sk) {
        MaterialTheme(colorScheme = scheme) {
            Box(Modifier.fillMaxSize().skinBackground(sk)) {
                BoxWithConstraints(Modifier.fillMaxSize().padding(16.dp)) {
                    val wide = maxWidth >= 840.dp
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        TopBar(
                            count = s.devices.size,
                            onRefresh = { vm.refreshAll() },
                            onSettings = { vm.openSettings(true) },
                        )
                        if (wide) {
                            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                Column(
                                    Modifier.weight(0.4f).verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    ClockCard(Modifier.fillMaxWidth())
                                    WeatherCard(s.weather, s.weatherNote, Modifier.fillMaxWidth())
                                    SkinPicker(sk.id) { vm.setSkin(it) }
                                }
                                DeviceGrid(vm, s, Modifier.weight(0.6f), header = null)
                            }
                        } else {
                            DeviceGrid(vm, s, Modifier.fillMaxSize()) {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    ClockCard(Modifier.fillMaxWidth())
                                    WeatherCard(s.weather, s.weatherNote, Modifier.fillMaxWidth())
                                    SkinPicker(sk.id) { vm.setSkin(it) }
                                }
                            }
                        }
                    }
                }
                if (s.showSettings) {
                    SettingsDialog(vm.prefs, onClose = { vm.openSettings(false) }, onSaved = { vm.settingsSaved() })
                }
                s.camera?.let { CameraDialog(it) { vm.openCamera(null) } }
            }
        }
    }
}

@Composable
fun TopBar(count: Int, onRefresh: () -> Unit, onSettings: () -> Unit) {
    val sk = LocalSkin.current
    val h = remember { LocalDateTime.now().hour }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            T(greeting(h), size = 20.sp, weight = FontWeight.SemiBold)
            T("$count uređaja", size = 13.sp, color = sk.muted)
        }
        IconButton(onClick = onRefresh) { Icon(Icons.Default.Refresh, "Osvježi", tint = sk.fg) }
        IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "Postavke", tint = sk.fg) }
    }
}

@Composable
fun SkinPicker(current: String, onPick: (String) -> Unit) {
    val sk = LocalSkin.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        T("TEMA", size = 11.sp, color = sk.muted, spacing = 1.sp)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(SKINS) { k -> Chip(k.name, k.id == current, { onPick(k.id) }, dot = k.swatch) }
        }
    }
}

@Composable
fun DeviceGrid(
    vm: DashboardViewModel,
    s: DashboardViewModel.UiState,
    modifier: Modifier = Modifier,
    header: (@Composable () -> Unit)?,
) {
    val sk = LocalSkin.current
    val list = s.devices.filter { s.filter.matches(it) }
    val onCount = s.devices.count { it.on == true }
    val controllable = s.devices.count { it.on != null }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(170.dp),
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        if (header != null) {
            item(span = { GridItemSpan(maxLineSpan) }) { header() }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                    T("Uređaji", size = 18.sp, weight = FontWeight.SemiBold)
                    T("$onCount od $controllable uključeno", size = 13.sp, color = sk.muted)
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(Filter.values().toList()) { f -> Chip(f.label, f == s.filter, { vm.setFilter(f) }) }
                }
                s.errors.forEach { (k, v) ->
                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Warning, null, tint = Warn, modifier = Modifier.size(18.dp))
                        T("$k: $v", size = 13.sp, color = Warn)
                    }
                }
            }
        }
        if (list.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                T("Nema uređaja. Otvori postavke (zupčanik) i upiši Tuya i Tapo podatke.", color = sk.muted)
            }
        }
        items(list, key = { it.id }) { d ->
            DeviceCard(
                d,
                onToggle = { vm.toggle(d) },
                onLevel = { vm.setLevel(d, it) },
                onCamera = { vm.openCamera(d) },
            )
        }
    }
}
