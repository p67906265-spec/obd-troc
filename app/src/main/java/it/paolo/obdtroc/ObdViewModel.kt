package it.paolo.obdtroc

import android.annotation.SuppressLint
import android.app.Application
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class ObdViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = Prefs(app)
    private val conn = ObdConnection()
    private var session: ObdSession? = null
    private val io = Mutex()
    private var pollJob: Job? = null
    private var scanJob: Job? = null

    // Connessione
    var status by mutableStateOf("Non connesso")
    var connected by mutableStateOf(false)
    var connecting by mutableStateOf(false)
    var devices by mutableStateOf<List<BluetoothDevice>>(emptyList())
    var supported by mutableStateOf<Set<String>>(emptySet())

    // Cruscotto
    val values = mutableStateMapOf<String, Double?>()
    var dashKeys by mutableStateOf(prefs.dash)
    var columns by mutableStateOf(prefs.columns)
    var customPids by mutableStateOf(prefs.custom)
    var gaugeKeys by mutableStateOf(prefs.gauges)
    var accent by mutableStateOf(Color(prefs.accent))
    var bgIndex by mutableStateOf(prefs.bgIndex)

    // Errori
    var dtcs by mutableStateOf<List<String>>(emptyList())
    var dtcInfo by mutableStateOf("")
    var busy by mutableStateOf(false)

    // Avanzate
    val consoleLog = mutableStateListOf<String>()
    val scanResults = mutableStateListOf<String>()
    var scanning by mutableStateOf(false)
    var scanProgress by mutableStateOf("")

    fun allDefs(): List<PidDef> = Pids.standard + customPids.map { it.toDef() }

    fun availableDefs(): List<PidDef> = allDefs().filter { d ->
        d.custom || supported.isEmpty() || d.cmd in supported ||
            (d.key == "BOOST" && "010B" in supported)
    }

    fun dashDefs(): List<PidDef> {
        val all = allDefs()
        return dashKeys.mapNotNull { k -> all.firstOrNull { it.key == k } }
    }

    @SuppressLint("MissingPermission")
    fun refreshDevices() {
        val bm = getApplication<Application>().getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        val list = try {
            bm.adapter?.bondedDevices?.toList() ?: emptyList()
        } catch (e: SecurityException) {
            emptyList()
        }
        val last = prefs.deviceAddress
        devices = list.sortedWith(
            compareByDescending<BluetoothDevice> { it.address == last }.thenBy { it.name ?: "" }
        )
    }

    @SuppressLint("MissingPermission")
    fun connect(device: BluetoothDevice) {
        if (connecting) return
        viewModelScope.launch {
            connecting = true
            pollJob?.cancel()
            scanJob?.cancel()
            scanning = false
            connected = false
            status = "Connessione a ${device.name ?: device.address}..."
            val err: String? = withContext(Dispatchers.IO) {
                try {
                    io.withLock {
                        conn.connect(device)
                        val s = ObdSession(conn)
                        if (!s.init()) {
                            conn.close()
                            "Adattatore collegato, ma l'auto non risponde (quadro su ON?)"
                        } else {
                            s.loadSupported()
                            s.readBaro()
                            session = s
                            null
                        }
                    }
                } catch (e: Exception) {
                    conn.close()
                    "Errore: ${e.message ?: e.javaClass.simpleName}"
                }
            }
            connecting = false
            if (err != null) {
                status = err
            } else {
                val s = session
                if (s != null) {
                    prefs.deviceAddress = device.address
                    supported = s.supported.toSet()
                    connected = true
                    status = "Connesso · ${s.info}"
                    startPolling()
                }
            }
        }
    }

    fun disconnect() {
        pollJob?.cancel()
        scanJob?.cancel()
        scanning = false
        viewModelScope.launch(Dispatchers.IO) {
            io.withLock { conn.close() }
        }
        session = null
        connected = false
        status = "Non connesso"
    }

    private fun startPolling() {
        pollJob?.cancel()
        val s = session ?: return
        pollJob = viewModelScope.launch(Dispatchers.IO) {
            while (isActive) {
                if (scanning) {
                    delay(300)
                    continue
                }
                val all = allDefs()
                val keys = dashKeys
                val defs = LinkedHashMap<String, PidDef>()
                for (k in keys) {
                    val d = all.firstOrNull { it.key == k } ?: continue
                    if (d.cmd == "VIRT") {
                        val m = all.firstOrNull { it.key == "MAP" }
                        if (m != null) defs["MAP"] = m
                    } else {
                        defs[d.key] = d
                    }
                }
                if (defs.isEmpty()) {
                    delay(500)
                    continue
                }
                for (d in defs.values) {
                    if (!isActive || scanning) break
                    try {
                        val v = io.withLock { s.query(d) }
                        values[d.key] = v
                    } catch (e: Exception) {
                        connected = false
                        status = "Connessione persa: ${e.message ?: ""}"
                        return@launch
                    }
                }
                if ("BOOST" in keys) {
                    val m = values["MAP"]
                    values["BOOST"] = if (m != null) (m - s.baro) / 100.0 else null
                }
            }
        }
    }

    // ---------- Cruscotto ----------

    fun setDash(keys: List<String>, cols: Int, gauges: List<String>) {
        dashKeys = keys
        columns = cols
        gaugeKeys = gauges
        prefs.dash = keys
        prefs.columns = cols
        prefs.gauges = gauges
    }

    fun setTheme(color: Color, bg: Int) {
        accent = color
        bgIndex = bg
        prefs.accent = color.toArgb()
        prefs.bgIndex = bg
    }

    fun addCustom(c: CustomPid) {
        customPids = customPids.filter { it.name != c.name } + c
        prefs.custom = customPids
    }

    fun removeCustom(c: CustomPid) {
        customPids = customPids.filter { it != c }
        prefs.custom = customPids
        dashKeys = dashKeys.filter { it != "C:${c.name}" }
        prefs.dash = dashKeys
    }

    // ---------- Errori ----------

    fun readDtcs() {
        val s = session ?: return
        if (busy) return
        viewModelScope.launch {
            busy = true
            dtcInfo = "Lettura in corso..."
            val res = withContext(Dispatchers.IO) {
                try {
                    io.withLock {
                        s.setHeader("7DF")
                        val mil = s.request("0101")
                        val list = s.readDtcs()
                        Pair(mil, list)
                    }
                } catch (e: Exception) {
                    null
                }
            }
            busy = false
            if (res == null) {
                dtcInfo = "Errore di comunicazione"
                return@launch
            }
            val mil = res.first
            val list = res.second
            if (list == null) {
                dtcInfo = "L'auto non ha risposto alla richiesta"
                return@launch
            }
            dtcs = list
            val milTxt = if (mil != null && mil.isNotEmpty()) {
                if ((mil.u(0) and 0x80) != 0) "Spia motore ACCESA. " else "Spia motore spenta. "
            } else {
                ""
            }
            dtcInfo = milTxt + if (list.isEmpty()) "Nessun errore memorizzato." else "Errori trovati: ${list.size}"
        }
    }

    fun clearDtcs() {
        val s = session ?: return
        if (busy) return
        viewModelScope.launch {
            busy = true
            val ok = withContext(Dispatchers.IO) {
                try {
                    io.withLock {
                        s.setHeader("7DF")
                        s.clearDtcs()
                    }
                } catch (e: Exception) {
                    false
                }
            }
            busy = false
            if (ok) {
                dtcs = emptyList()
                dtcInfo = "Errori cancellati."
            } else {
                dtcInfo = "Cancellazione non confermata (prova a quadro ON e motore spento)."
            }
        }
    }

    // ---------- Avanzate ----------

    fun sendConsole(cmd: String) {
        val s = session
        if (s == null) {
            consoleLog.add("Non connesso")
            return
        }
        val c = cmd.trim()
        if (c.isEmpty()) return
        viewModelScope.launch {
            consoleLog.add("> $c")
            val r = withContext(Dispatchers.IO) {
                try {
                    io.withLock { s.raw(c, 5000) }
                } catch (e: Exception) {
                    "Errore: ${e.message}"
                }
            }
            consoleLog.addAll(r.lines())
        }
    }

    fun startScan(header: String, fromHex: String, toHex: String) {
        val s = session ?: return
        val from = fromHex.trim().toIntOrNull(16)
        val to = toHex.trim().toIntOrNull(16)
        if (from == null || to == null || from < 0 || to > 0xFFFF || from > to) {
            scanProgress = "Intervallo non valido (esadecimale, 0000-FFFF)"
            return
        }
        val hdr = header.trim().uppercase()
        if (hdr.isEmpty()) {
            scanProgress = "Indirizzo ECU mancante (es. 7E0)"
            return
        }
        scanJob?.cancel()
        scanResults.clear()
        scanning = true
        scanJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                for (did in from..to) {
                    ensureActive()
                    scanProgress = "%04X / %04X".format(did, to)
                    val resp = io.withLock {
                        s.setHeader(hdr)
                        s.raw("22%04X".format(did), 1500)
                    }
                    val data = parsePayload(resp, "62%04X".format(did))
                    if (data != null) {
                        var line = "%04X: %s".format(did, data.toHex())
                        if (data.size in 1..2) {
                            var n = 0
                            for (i in data.indices) n = n * 256 + data.u(i)
                            line += "  (= $n)"
                        }
                        scanResults.add(line)
                    } else {
                        val neg = frameCandidates(resp).firstOrNull { it.startsWith("7F22") }
                        if (neg != null && neg.length >= 6) {
                            val nrc = neg.substring(4, 6)
                            if (nrc != "31") scanResults.add("%04X: rifiutato (NRC %s)".format(did, nrc))
                        }
                    }
                }
                scanProgress = "Scansione completata"
            } catch (e: Exception) {
                scanProgress = "Interrotta"
            } finally {
                scanning = false
            }
        }
    }

    fun stopScan() {
        scanJob?.cancel()
    }

    override fun onCleared() {
        pollJob?.cancel()
        scanJob?.cancel()
        conn.close()
        super.onCleared()
    }
}
