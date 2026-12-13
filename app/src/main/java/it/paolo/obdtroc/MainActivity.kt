@file:OptIn(ExperimentalMaterial3Api::class)

package it.paolo.obdtroc

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.cos
import kotlin.math.sin

class MainActivity : ComponentActivity() {
    private val vm: ObdViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            val bgp = BG_PRESETS[vm.bgIndex.coerceIn(0, BG_PRESETS.lastIndex)]
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = vm.accent,
                    onPrimary = Color.Black,
                    surface = bgp.second,
                    background = bgp.second,
                    secondaryContainer = vm.accent.copy(alpha = 0.25f)
                )
            ) {
                Box(
                    Modifier.fillMaxSize()
                        .background(Brush.verticalGradient(listOf(bgp.second, bgp.third)))
                ) {
                    App(vm)
                }
            }
        }
    }
}

@SuppressLint("MissingPermission")
@Composable
fun App(vm: ObdViewModel) {
    val ctx = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    var showDevices by remember { mutableStateOf(false) }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            vm.refreshDevices()
            showDevices = true
        }
        if (!granted) {
            vm.status = "Permesso Bluetooth negato"
        }
    }

    fun onConnectClick() {
        val needPerm = Build.VERSION.SDK_INT >= 31 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        if (needPerm) {
            permLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            vm.refreshDevices()
            showDevices = true
        }
    }

    Column(Modifier.fillMaxSize().padding(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(vm.status, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            if (vm.connected) {
                Button(onClick = { vm.disconnect() }) { Text("Scollega") }
            } else {
                Button(onClick = { onConnectClick() }, enabled = !vm.connecting) { Text("Connetti") }
            }
        }
        val titles = listOf("Cruscotto", "Errori", "Avanzate")
        TabRow(selectedTabIndex = tab, containerColor = Color.Transparent) {
            titles.forEachIndexed { i, t ->
                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) })
            }
        }
        when (tab) {
            0 -> DashboardTab(vm)
            1 -> ErrorsTab(vm)
            else -> AdvancedTab(vm)
        }
    }

    if (showDevices) {
        AlertDialog(
            onDismissRequest = { showDevices = false },
            confirmButton = { TextButton(onClick = { showDevices = false }) { Text("Chiudi") } },
            title = { Text("Scegli l'adattatore") },
            text = {
                if (vm.devices.isEmpty()) {
                    Text("Nessun dispositivo accoppiato. Accoppia prima l'OBD dalle impostazioni Bluetooth del telefono (PIN 1234 o 0000).")
                } else {
                    LazyColumn {
                        items(vm.devices) { d ->
                            TextButton(onClick = {
                                showDevices = false
                                vm.connect(d)
                            }) { Text(d.name ?: d.address) }
                        }
                    }
                }
            }
        )
    }
}

// ---------------- Cruscotto ----------------

val BG_PRESETS = listOf(
    Triple("Nero", Color(0xFF05070A), Color(0xFF000000)),
    Triple("Blu notte", Color(0xFF0B1426), Color(0xFF030712)),
    Triple("Carbone", Color(0xFF181A1F), Color(0xFF0A0B0D))
)

private val ACCENTS = listOf(
    Color(0xFF00E5FF), Color(0xFFFF2BD6), Color(0xFF39FF88), Color(0xFFFF9100),
    Color(0xFFFF3D5A), Color(0xFFB388FF), Color(0xFFFFE600), Color(0xFFE0F2FF)
)

private val WARN_KEYS = setOf("RPM", "COOLANT", "OIL", "EGT1", "DPFIN")
private val TEXT_MAIN = Color(0xFFE8F6FF)
private val WARN_COLOR = Color(0xFFFF3D5A)

@Composable
fun DashboardTab(vm: ObdViewModel) {
    var showEdit by remember { mutableStateOf(false) }
    var showTheme by remember { mutableStateOf(false) }
    val accent = vm.accent
    val defs = vm.dashDefs()
    val gauges = defs.filter { it.key in vm.gaugeKeys }
    val tiles = defs.filter { it.key !in vm.gaugeKeys }
    val cols = vm.columns
    Column(Modifier.fillMaxSize().padding(top = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("LIVE", Modifier.weight(1f), color = accent, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
            TextButton(onClick = { showTheme = true }) { Text("Tema") }
            TextButton(onClick = { showEdit = true }) { Text("Valori") }
        }
        if (defs.isEmpty()) {
            Text("Nessun valore selezionato: tocca Valori.")
        }
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(gauges.chunked(2)) { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (d in row) {
                        Gauge(d, vm.values[d.key], accent, Modifier.weight(1f))
                    }
                    if (row.size < 2) Spacer(Modifier.weight(1f))
                }
            }
            items(tiles.chunked(cols)) { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (d in row) {
                        Tile(d, vm.values[d.key], cols, accent, Modifier.weight(1f))
                    }
                    repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
    if (showEdit) {
        EditDashDialog(vm) { showEdit = false }
    }
    if (showTheme) {
        ThemeDialog(vm) { showTheme = false }
    }
}

@Composable
fun Gauge(d: PidDef, v: Double?, accent: Color, modifier: Modifier = Modifier) {
    val frac = if (v != null && d.max > d.min) {
        ((v - d.min) / (d.max - d.min)).coerceIn(0.0, 1.0).toFloat()
    } else {
        0f
    }
    val anim by animateFloatAsState(targetValue = frac, animationSpec = tween(300), label = "gauge")
    val warn = anim > 0.85f && d.key in WARN_KEYS
    val col = if (warn) WARN_COLOR else accent
    Box(modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(6.dp)) {
            val stroke = size.minDimension * 0.07f
            val diam = size.minDimension - stroke * 2f
            val tl = Offset((size.width - diam) / 2f, (size.height - diam) / 2f)
            val arcSize = Size(diam, diam)
            val sweep = 270f * anim
            // traccia di fondo
            drawArc(accent.copy(alpha = 0.15f), 135f, 270f, false, tl, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            // bagliore + arco valore
            drawArc(col.copy(alpha = 0.22f), 135f, sweep, false, tl, arcSize, style = Stroke(stroke * 2.0f, cap = StrokeCap.Round))
            drawArc(col, 135f, sweep, false, tl, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            // tacche interne
            val c = center
            val rOut = diam / 2f - stroke * 1.3f
            val rIn = rOut - stroke * 0.5f
            for (i in 0..20) {
                val ang = Math.toRadians(135.0 + 270.0 * i / 20.0)
                val isLong = i % 5 == 0
                val r1 = if (isLong) rIn - stroke * 0.5f else rIn
                drawLine(
                    accent.copy(alpha = if (isLong) 0.85f else 0.35f),
                    Offset(c.x + (r1 * cos(ang)).toFloat(), c.y + (r1 * sin(ang)).toFloat()),
                    Offset(c.x + (rOut * cos(ang)).toFloat(), c.y + (rOut * sin(ang)).toFloat()),
                    strokeWidth = if (isLong) 3f else 1.5f
                )
            }
            // punto luminoso in cima all'arco
            val endAng = Math.toRadians(135.0 + sweep.toDouble())
            val rr = diam / 2f
            val dot = Offset(c.x + (rr * cos(endAng)).toFloat(), c.y + (rr * sin(endAng)).toFloat())
            drawCircle(col.copy(alpha = 0.35f), radius = stroke * 1.3f, center = dot)
            drawCircle(Color.White, radius = stroke * 0.45f, center = dot)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(d.name.uppercase(), color = accent, fontSize = 10.sp, letterSpacing = 1.5.sp)
            Text(
                fmt(v, d.decimals),
                color = if (warn) WARN_COLOR else TEXT_MAIN,
                fontSize = 32.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
            Text(d.unit, color = accent.copy(alpha = 0.8f), fontSize = 12.sp)
        }
    }
}

@Composable
fun Tile(d: PidDef, v: Double?, columns: Int, accent: Color, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(14.dp)
    val frac = if (v != null && d.max > d.min) {
        ((v - d.min) / (d.max - d.min)).coerceIn(0.0, 1.0).toFloat()
    } else {
        0f
    }
    val anim by animateFloatAsState(targetValue = frac, animationSpec = tween(300), label = "tile")
    val warn = anim > 0.85f && d.key in WARN_KEYS
    val col = if (warn) WARN_COLOR else accent
    Column(
        modifier
            .border(1.dp, col.copy(alpha = 0.55f), shape)
            .background(Brush.verticalGradient(listOf(col.copy(alpha = 0.14f), Color.Transparent)), shape)
            .padding(12.dp)
    ) {
        Text(d.name.uppercase(), color = accent, fontSize = 11.sp, letterSpacing = 1.5.sp)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                fmt(v, d.decimals),
                color = if (warn) WARN_COLOR else TEXT_MAIN,
                fontSize = when (columns) {
                    1 -> 48.sp
                    2 -> 30.sp
                    else -> 21.sp
                },
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.width(6.dp))
            Text(d.unit, color = accent.copy(alpha = 0.8f), fontSize = 12.sp, modifier = Modifier.padding(bottom = 4.dp))
        }
        if (v != null && d.max > d.min) {
            Canvas(Modifier.fillMaxWidth().padding(top = 6.dp).height(8.dp)) {
                val y = size.height / 2f
                drawLine(col.copy(alpha = 0.18f), Offset(0f, y), Offset(size.width, y), strokeWidth = size.height, cap = StrokeCap.Round)
                drawLine(col, Offset(0f, y), Offset(size.width * anim, y), strokeWidth = size.height, cap = StrokeCap.Round)
            }
        }
    }
}

@Composable
fun ThemeDialog(vm: ObdViewModel, onDone: () -> Unit) {
    var color by remember { mutableStateOf(vm.accent) }
    var bg by remember { mutableIntStateOf(vm.bgIndex) }
    AlertDialog(
        onDismissRequest = onDone,
        confirmButton = {
            TextButton(onClick = {
                vm.setTheme(color, bg)
                onDone()
            }) { Text("Salva") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Annulla") } },
        title = { Text("Tema") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Colore principale")
                Spacer(Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    for (c in ACCENTS) {
                        Box(
                            Modifier.size(34.dp)
                                .background(c, CircleShape)
                                .border(if (c == color) 3.dp else 1.dp, Color.White.copy(alpha = if (c == color) 1f else 0.3f), CircleShape)
                                .clickable { color = c }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Personalizzato")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("R", Modifier.width(18.dp))
                    Slider(value = color.red, onValueChange = { color = color.copy(red = it) })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("G", Modifier.width(18.dp))
                    Slider(value = color.green, onValueChange = { color = color.copy(green = it) })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("B", Modifier.width(18.dp))
                    Slider(value = color.blue, onValueChange = { color = color.copy(blue = it) })
                }
                Box(Modifier.fillMaxWidth().height(10.dp).background(color, RoundedCornerShape(5.dp)))
                Spacer(Modifier.height(10.dp))
                Text("Sfondo")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BG_PRESETS.forEachIndexed { i, b ->
                        FilterChip(selected = bg == i, onClick = { bg = i }, label = { Text(b.first) })
                    }
                }
            }
        }
    )
}

@Composable
fun EditDashDialog(vm: ObdViewModel, onDone: () -> Unit) {
    val sel = remember { mutableStateListOf<String>().apply { addAll(vm.dashKeys) } }
    val gsel = remember { mutableStateListOf<String>().apply { addAll(vm.gaugeKeys) } }
    var cols by remember { mutableIntStateOf(vm.columns) }
    AlertDialog(
        onDismissRequest = onDone,
        confirmButton = {
            TextButton(onClick = {
                vm.setDash(sel.toList(), cols, gsel.toList())
                onDone()
            }) { Text("Salva") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Annulla") } },
        title = { Text("Valori del cruscotto") },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Colonne riquadri:  ")
                    for (n in 1..3) {
                        FilterChip(
                            selected = cols == n,
                            onClick = { cols = n },
                            label = { Text("$n") },
                            modifier = Modifier.padding(end = 4.dp)
                        )
                    }
                }
                Text("Spunta i valori; \"tondo\" li mostra come strumento circolare.", style = MaterialTheme.typography.bodySmall)
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(vm.availableDefs(), key = { it.key }) { d ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f).clickable {
                                    if (d.key in sel) sel.remove(d.key) else sel.add(d.key)
                                }
                            ) {
                                Checkbox(checked = d.key in sel, onCheckedChange = null)
                                Spacer(Modifier.width(8.dp))
                                Text(d.name)
                            }
                            if (d.key in sel && d.max > d.min) {
                                FilterChip(
                                    selected = d.key in gsel,
                                    onClick = { if (d.key in gsel) gsel.remove(d.key) else gsel.add(d.key) },
                                    label = { Text("tondo") }
                                )
                            }
                        }
                    }
                }
            }
        }
    )
}

// ---------------- Errori ----------------

@Composable
fun ErrorsTab(vm: ObdViewModel) {
    val ctx = LocalContext.current
    var confirm by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(top = 8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { vm.readDtcs() }, enabled = vm.connected && !vm.busy) { Text("Leggi errori") }
            OutlinedButton(onClick = { confirm = true }, enabled = vm.connected && !vm.busy) { Text("Cancella errori") }
        }
        Spacer(Modifier.height(8.dp))
        Text(vm.dtcInfo)
        LazyColumn {
            items(vm.dtcs) { code ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(code, Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    TextButton(onClick = {
                        val q = Uri.encode("$code VW T-Roc 2.0 TDI")
                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$q")))
                    }) { Text("Cerca online") }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "Nota: legge gli errori del motore (OBD standard). Altre centraline (ABS, airbag...) richiedono comandi dedicati.",
            style = MaterialTheme.typography.bodySmall
        )
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Cancellare gli errori?") },
            text = { Text("Verranno azzerati i codici e i dati salvati. Se il problema c'è ancora, gli errori torneranno.") },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    vm.clearDtcs()
                }) { Text("Cancella") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Annulla") } }
        )
    }
}

// ---------------- Avanzate ----------------

@Composable
fun AdvancedTab(vm: ObdViewModel) {
    var mode by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 6.dp)) {
            listOf("Console", "Scanner DID", "PID custom").forEachIndexed { i, t ->
                FilterChip(selected = mode == i, onClick = { mode = i }, label = { Text(t) })
            }
        }
        when (mode) {
            0 -> ConsoleSection(vm)
            1 -> ScannerSection(vm)
            else -> CustomSection(vm)
        }
    }
}

@Composable
fun ConsoleSection(vm: ObdViewModel) {
    var text by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    LaunchedEffect(vm.consoleLog.size) {
        if (vm.consoleLog.isNotEmpty()) listState.animateScrollToItem(vm.consoleLog.size - 1)
    }
    Column(Modifier.fillMaxSize()) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(listOf("ATI", "ATRV", "ATDP", "0100", "0902", "ATSH7E0", "ATSH7DF")) { c ->
                AssistChip(onClick = { vm.sendConsole(c) }, label = { Text(c) })
            }
        }
        LazyColumn(Modifier.weight(1f), state = listState) {
            items(vm.consoleLog.toList()) { line ->
                Text(line, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = { Text("Comando (es. 22F40D)") }
            )
            Spacer(Modifier.width(6.dp))
            Button(onClick = {
                vm.sendConsole(text)
                text = ""
            }) { Text("Invia") }
        }
    }
}

@Composable
fun ScannerSection(vm: ObdViewModel) {
    var header by remember { mutableStateOf("7E0") }
    var from by remember { mutableStateOf("F400") }
    var to by remember { mutableStateOf("F4FF") }
    Column(Modifier.fillMaxSize()) {
        Text(
            "Scansione di sola lettura (servizio 22): prova una serie di DID e mostra quelli a cui la centralina risponde. Non scrive nulla sull'auto.",
            style = MaterialTheme.typography.bodySmall
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(header, { header = it }, Modifier.weight(1f), singleLine = true, label = { Text("ECU") })
            OutlinedTextField(from, { from = it }, Modifier.weight(1f), singleLine = true, label = { Text("Da (hex)") })
            OutlinedTextField(to, { to = it }, Modifier.weight(1f), singleLine = true, label = { Text("A (hex)") })
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { vm.startScan(header, from, to) }, enabled = vm.connected && !vm.scanning) { Text("Avvia") }
            OutlinedButton(onClick = { vm.stopScan() }, enabled = vm.scanning) { Text("Stop") }
            Text(vm.scanProgress, style = MaterialTheme.typography.bodySmall)
        }
        LazyColumn {
            items(vm.scanResults.toList()) { line ->
                Text(line, fontFamily = FontFamily.Monospace, fontSize = 14.sp)
            }
        }
    }
}

@Composable
fun CustomSection(vm: ObdViewModel) {
    var show by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Button(onClick = { show = true }) { Text("Aggiungi PID personalizzato") }
        Text(
            "Dopo averlo aggiunto lo trovi in Cruscotto → Personalizza.",
            style = MaterialTheme.typography.bodySmall
        )
        LazyColumn {
            items(vm.customPids) { c ->
                val hdr = if (c.header.isBlank()) "auto" else c.header
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(c.name, fontWeight = FontWeight.Bold)
                        Text(
                            "${c.cmd} · ECU $hdr · byte ${c.start}+${c.len} · x${c.factor} +${c.offset} ${c.unit}",
                            fontSize = 12.sp
                        )
                    }
                    TextButton(onClick = { vm.removeCustom(c) }) { Text("Elimina") }
                }
            }
        }
    }
    if (show) {
        AddCustomDialog(vm) { show = false }
    }
}

@Composable
fun AddCustomDialog(vm: ObdViewModel, onDone: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var cmd by remember { mutableStateOf("") }
    var header by remember { mutableStateOf("7E0") }
    var start by remember { mutableStateOf("0") }
    var len by remember { mutableStateOf("1") }
    var factor by remember { mutableStateOf("1") }
    var offset by remember { mutableStateOf("0") }
    var unit by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Nuovo PID") },
        confirmButton = {
            TextButton(onClick = {
                if (name.isNotBlank() && cmd.isNotBlank()) {
                    vm.addCustom(
                        CustomPid(
                            name = name.trim().replace("|", " "),
                            cmd = cmd.trim().uppercase().replace(" ", ""),
                            header = header.trim().uppercase(),
                            start = start.toIntOrNull() ?: 0,
                            len = len.toIntOrNull() ?: 1,
                            factor = factor.replace(',', '.').toDoubleOrNull() ?: 1.0,
                            offset = offset.replace(',', '.').toDoubleOrNull() ?: 0.0,
                            unit = unit.trim().replace("|", " ")
                        )
                    )
                    onDone()
                }
            }) { Text("Aggiungi") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Annulla") } },
        text = {
            LazyColumn {
                item { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Nome") }) }
                item { OutlinedTextField(cmd, { cmd = it }, singleLine = true, label = { Text("Comando (es. 22F40D o 015C)") }) }
                item { OutlinedTextField(header, { header = it }, singleLine = true, label = { Text("ECU (7E0, vuoto = auto)") }) }
                item { OutlinedTextField(start, { start = it }, singleLine = true, label = { Text("Byte iniziale (dopo la risposta)") }) }
                item { OutlinedTextField(len, { len = it }, singleLine = true, label = { Text("Lunghezza byte (1-4)") }) }
                item { OutlinedTextField(factor, { factor = it }, singleLine = true, label = { Text("Moltiplicatore") }) }
                item { OutlinedTextField(offset, { offset = it }, singleLine = true, label = { Text("Offset (somma)") }) }
                item { OutlinedTextField(unit, { unit = it }, singleLine = true, label = { Text("Unità") }) }
            }
        }
    )
}
