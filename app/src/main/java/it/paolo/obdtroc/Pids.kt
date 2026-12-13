package it.paolo.obdtroc

fun ByteArray.u(i: Int): Int = this[i].toInt() and 0xFF

fun fmt(v: Double?, decimals: Int): String =
    if (v == null) "--" else String.format("%.${decimals}f", v)

/** Definizione di un valore da leggere dall'auto. */
data class PidDef(
    val key: String,
    val cmd: String,
    val name: String,
    val unit: String,
    val decimals: Int,
    val min: Double,
    val max: Double,
    val header: String? = null,
    val custom: Boolean = false,
    val decode: (ByteArray) -> Double?
)

/** PID definito dall'utente (es. dati VW trovati con lo scanner). */
data class CustomPid(
    val name: String,
    val cmd: String,
    val header: String,
    val start: Int,
    val len: Int,
    val factor: Double,
    val offset: Double,
    val unit: String
) {
    fun toDef(): PidDef = PidDef(
        key = "C:$name", cmd = cmd, name = name, unit = unit, decimals = 1,
        min = 0.0, max = 0.0, header = header.ifBlank { null }, custom = true
    ) { d ->
        if (len in 1..4 && start >= 0 && d.size >= start + len) {
            var v = 0L
            for (i in start until start + len) v = v * 256 + d.u(i)
            v * factor + offset
        } else {
            null
        }
    }

    fun serialize(): String =
        listOf(name, cmd, header, start, len, factor, offset, unit).joinToString("|")

    companion object {
        fun parse(line: String): CustomPid? {
            val p = line.split("|")
            if (p.size < 8) return null
            return try {
                CustomPid(p[0], p[1], p[2], p[3].toInt(), p[4].toInt(), p[5].toDouble(), p[6].toDouble(), p[7])
            } catch (e: Exception) {
                null
            }
        }
    }
}

object Pids {
    val standard: List<PidDef> = listOf(
        PidDef("RPM", "010C", "Giri motore", "giri/min", 0, 0.0, 5000.0) { d ->
            if (d.size >= 2) (d.u(0) * 256 + d.u(1)) / 4.0 else null
        },
        PidDef("SPEED", "010D", "Velocità", "km/h", 0, 0.0, 200.0) { d ->
            if (d.isNotEmpty()) d.u(0).toDouble() else null
        },
        PidDef("COOLANT", "0105", "Temp. liquido", "°C", 0, 0.0, 120.0) { d ->
            if (d.isNotEmpty()) d.u(0) - 40.0 else null
        },
        PidDef("OIL", "015C", "Temp. olio", "°C", 0, 0.0, 140.0) { d ->
            if (d.isNotEmpty()) d.u(0) - 40.0 else null
        },
        PidDef("LOAD", "0104", "Carico motore", "%", 0, 0.0, 100.0) { d ->
            if (d.isNotEmpty()) d.u(0) * 100.0 / 255.0 else null
        },
        PidDef("MAP", "010B", "Pressione collettore", "kPa", 0, 0.0, 300.0) { d ->
            if (d.isNotEmpty()) d.u(0).toDouble() else null
        },
        // Valore calcolato: MAP - pressione barometrica (gestito nel ViewModel)
        PidDef("BOOST", "VIRT", "Turbo (sovrappressione)", "bar", 2, -0.5, 2.0) { _ -> null },
        PidDef("IAT", "010F", "Temp. aria aspirata", "°C", 0, 0.0, 80.0) { d ->
            if (d.isNotEmpty()) d.u(0) - 40.0 else null
        },
        PidDef("MAF", "0110", "Flusso aria (MAF)", "g/s", 1, 0.0, 100.0) { d ->
            if (d.size >= 2) (d.u(0) * 256 + d.u(1)) / 100.0 else null
        },
        PidDef("THR", "0111", "Farfalla", "%", 0, 0.0, 100.0) { d ->
            if (d.isNotEmpty()) d.u(0) * 100.0 / 255.0 else null
        },
        PidDef("VOLT", "0142", "Tensione centralina", "V", 1, 8.0, 16.0) { d ->
            if (d.size >= 2) (d.u(0) * 256 + d.u(1)) / 1000.0 else null
        },
        PidDef("AMB", "0146", "Temp. esterna", "°C", 0, -20.0, 45.0) { d ->
            if (d.isNotEmpty()) d.u(0) - 40.0 else null
        },
        PidDef("FUELRATE", "015E", "Consumo carburante", "L/h", 1, 0.0, 30.0) { d ->
            if (d.size >= 2) (d.u(0) * 256 + d.u(1)) / 20.0 else null
        },
        PidDef("RAIL", "0123", "Pressione rail", "bar", 0, 0.0, 2000.0) { d ->
            if (d.size >= 2) (d.u(0) * 256 + d.u(1)) / 10.0 else null
        },
        PidDef("EGT1", "0178", "Temp. scarico (EGT1)", "°C", 0, 0.0, 900.0) { d ->
            if (d.size >= 3) (d.u(1) * 256 + d.u(2)) / 10.0 - 40.0 else null
        },
        PidDef("DPFIN", "017C", "Temp. DPF ingresso", "°C", 0, 0.0, 900.0) { d ->
            if (d.size >= 3) (d.u(1) * 256 + d.u(2)) / 10.0 - 40.0 else null
        },
        PidDef("FUEL", "012F", "Livello carburante", "%", 0, 0.0, 100.0) { d ->
            if (d.isNotEmpty()) d.u(0) * 100.0 / 255.0 else null
        },
        PidDef("DEF", "019B", "Livello AdBlue (sperim.)", "%", 0, 0.0, 100.0) { d ->
            if (d.size >= 4) d.u(3) * 100.0 / 255.0 else null
        }
    )

    val defaultDash = listOf("RPM", "SPEED", "COOLANT", "OIL", "BOOST", "LOAD", "VOLT")
}
