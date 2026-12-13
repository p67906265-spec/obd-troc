package it.paolo.obdtroc

fun hexToBytes(s: String): ByteArray? {
    if (s.length % 2 != 0 || !s.all { Character.digit(it, 16) >= 0 }) return null
    return ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}

fun ByteArray.toHex(): String = joinToString("") { "%02X".format(it) }

/** Estrae le righe utili da una risposta ELM327 (gestisce anche le risposte multi-frame "0:", "1:"). */
fun frameCandidates(resp: String): List<String> {
    val lines = resp.lines().map { it.replace(" ", "").trim() }.filter { it.isNotEmpty() }
    val framed = lines.filter { it.length > 2 && it[1] == ':' }
    if (framed.isNotEmpty()) return listOf(framed.joinToString("") { it.substring(2) })
    return lines.filter { it.length != 3 }
}

fun parsePayload(resp: String, prefix: String): ByteArray? {
    for (c in frameCandidates(resp)) {
        if (c.startsWith(prefix)) return hexToBytes(c.substring(prefix.length))
    }
    return null
}

fun prefixFor(cmd: String): String {
    val service = cmd.substring(0, 2).toInt(16) + 0x40
    return "%02X".format(service) + cmd.substring(2)
}

class ObdSession(private val conn: ObdConnection) {
    var info: String = ""
    var baro: Double = 101.3
    val supported = mutableSetOf<String>()
    private var header = "7DF"

    fun init(): Boolean {
        conn.send("ATZ", 5000)
        info = conn.send("ATI", 2000).lines().lastOrNull { it.isNotBlank() } ?: "ELM327"
        conn.send("ATE0")
        conn.send("ATL0")
        conn.send("ATS0")
        conn.send("ATH0")
        conn.send("ATSP6")
        var r = conn.send("0100", 8000).replace(" ", "")
        if (!r.contains("4100")) {
            conn.send("ATSP0")
            r = conn.send("0100", 15000).replace(" ", "")
        }
        header = "7DF"
        return r.contains("4100")
    }

    fun setHeader(h: String) {
        if (h != header) {
            conn.send("ATSH$h")
            header = h
        }
    }

    /** Comando libero (console). Tiene traccia dell'header impostato. */
    fun raw(cmd: String, timeout: Long = 3000): String {
        val c = cmd.trim().uppercase().replace(" ", "")
        val r = conn.send(c, timeout)
        if (c.startsWith("ATSH")) header = c.substring(4)
        if (c == "ATZ" || c == "ATD") header = "7DF"
        return r
    }

    fun request(cmd: String, timeout: Long = 2500): ByteArray? {
        val resp = conn.send(cmd, timeout)
        return parsePayload(resp, prefixFor(cmd))
    }

    fun query(d: PidDef): Double? {
        setHeader(d.header ?: "7DF")
        val data = request(d.cmd) ?: return null
        return d.decode(data)
    }

    fun loadSupported() {
        supported.clear()
        setHeader("7DF")
        var base = 0
        while (base <= 0xA0) {
            val data = request("01%02X".format(base), 4000) ?: break
            if (data.size < 4) break
            for (i in 0 until 4) {
                for (j in 0 until 8) {
                    if (((data.u(i) shr (7 - j)) and 1) == 1) {
                        supported.add("01%02X".format(base + i * 8 + j + 1))
                    }
                }
            }
            if (!supported.contains("01%02X".format(base + 32))) break
            base += 32
        }
    }

    fun readBaro() {
        setHeader("7DF")
        val d = request("0133")
        if (d != null && d.isNotEmpty()) baro = d.u(0).toDouble()
    }

    private fun decodeDtc(h: String): String? {
        if (h == "0000") return null
        val first = Character.digit(h[0], 16)
        if (first < 0) return null
        val letter = "PCBU"[first shr 2]
        val d1 = first and 3
        return "$letter$d1${h.substring(1)}"
    }

    /** Legge i codici errore memorizzati (modo 03). null = errore di comunicazione. */
    fun readDtcs(): List<String>? {
        val resp = conn.send("03", 6000)
        val flat = resp.replace(" ", "")
        if (flat.contains("UNABLETOCONNECT") || flat.contains("ERROR")) return null
        val out = mutableListOf<String>()
        for (c in frameCandidates(resp)) {
            if (!c.startsWith("43")) continue
            val rest = c.substring(2)
            if (rest.length < 2) continue
            val cnt = rest.substring(0, 2).toIntOrNull(16) ?: continue
            val body = if (rest.length >= 2 + cnt * 4) rest.substring(2, 2 + cnt * 4) else rest.substring(2)
            var i = 0
            while (i + 4 <= body.length) {
                val code = decodeDtc(body.substring(i, i + 4))
                if (code != null) out.add(code)
                i += 4
            }
        }
        return out.distinct()
    }

    fun clearDtcs(): Boolean {
        val resp = conn.send("04", 6000)
        return frameCandidates(resp).any { it.startsWith("44") }
    }
}
