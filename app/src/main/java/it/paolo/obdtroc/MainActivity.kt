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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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

class MainActivity : ComponentActivity() {
    private val vm: ObdViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(Modifier.fillMaxSize()) {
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
        TabRow(selectedTabIndex = tab) {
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

@Composable
fun DashboardTab(vm: ObdViewModel) {
    var showEdit by remember { mutableStateOf(false) }
    val defs = vm.dashDefs()
    Column(Modifier.fillMaxSize().padding(top = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Valori live", Modifier.weight(1f), fontWeight = FontWeight.Bold)
            TextButton(onClick = { showEdit = true }) { Text("Personalizza") }
        }
        if (defs.isEmpty()) {
            Text("Nessun valore selezionato: tocca Personalizza.")
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(vm.columns),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(defs, key = { it.key }) { d ->
                Tile(d, vm.values[d.key], vm.columns)
            }
        }
    }
    if (showEdit) {
        EditDashDialog(vm) { showEdit = false }
    }
}

@Composable
fun Tile(d: PidDef, v: Double?, columns: Int) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text(d.name, style = MaterialTheme.typography.labelMedium)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    fmt(v, d.decimals),
                    fontSize = when (columns) {
                        1 -> 56.sp
                        2 -> 38.sp
                        else -> 26.sp
                    },
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(6.dp))
                Text(d.unit, Modifier.padding(bottom = 6.dp))
            }
            if (v != null && d.max > d.min) {
                val f = ((v - d.min) / (d.max - d.min)).coerceIn(0.0, 1.0).toFloat()
                LinearProgressIndicator(progress = { f }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
fun EditDashDialog(vm: ObdViewModel, onDone: () -> Unit) {
    val sel = remember { mutableStateListOf<String>().apply { addAll(vm.dashKeys) } }
    var cols by remember { mutableIntStateOf(vm.columns) }
    AlertDialog(
        onDismissRequest = onDone,
        confirmButton = {
            TextButton(onClick = {
                vm.setDash(sel.toList(), cols)
                onDone()
            }) { Text("Salva") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Annulla") } },
        title = { Text("Personalizza cruscotto") },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Colonne:  ")
                    for (n in 1..3) {
                        FilterChip(
                            selected = cols == n,
                            onClick = { cols = n },
                            label = { Text("$n") },
                            modifier = Modifier.padding(end = 4.dp)
                        )
                    }
                }
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(vm.availableDefs(), key = { it.key }) { d ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clickable {
                                if (d.key in sel) sel.remove(d.key) else sel.add(d.key)
                            }
                        ) {
                            Checkbox(checked = d.key in sel, onCheckedChange = null)
                            Spacer(Modifier.width(8.dp))
                            Text(d.name)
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
