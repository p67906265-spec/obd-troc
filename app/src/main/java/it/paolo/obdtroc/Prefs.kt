package it.paolo.obdtroc

import android.content.Context

class Prefs(ctx: Context) {
    private val p = ctx.getSharedPreferences("obd", Context.MODE_PRIVATE)

    var deviceAddress: String?
        get() = p.getString("dev", null)
        set(v) { p.edit().putString("dev", v).apply() }

    var dash: List<String>
        get() = p.getString("dash", null)?.split(",")?.filter { it.isNotBlank() } ?: Pids.defaultDash
        set(v) { p.edit().putString("dash", v.joinToString(",")).apply() }

    var columns: Int
        get() = p.getInt("cols", 2)
        set(v) { p.edit().putInt("cols", v).apply() }

    var custom: List<CustomPid>
        get() = (p.getString("custom", "") ?: "").lines().mapNotNull { CustomPid.parse(it) }
        set(v) { p.edit().putString("custom", v.joinToString("\n") { it.serialize() }).apply() }

    var gauges: List<String>
        get() = p.getString("gauges", null)?.split(",")?.filter { it.isNotBlank() } ?: listOf("RPM", "SPEED")
        set(v) { p.edit().putString("gauges", v.joinToString(",")).apply() }

    var accent: Int
        get() = p.getInt("accent", 0xFF00E5FF.toInt())
        set(v) { p.edit().putInt("accent", v).apply() }

    var bgIndex: Int
        get() = p.getInt("bg", 1)
        set(v) { p.edit().putInt("bg", v).apply() }
}
