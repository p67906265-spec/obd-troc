package it.paolo.obdtroc

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/** Connessione Bluetooth classica (SPP) verso l'adattatore ELM327. */
class ObdConnection {
    private var socket: BluetoothSocket? = null
    private var input: InputStream? = null
    private var output: OutputStream? = null

    private val spp: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    @SuppressLint("MissingPermission")
    private fun open(device: BluetoothDevice, secure: Boolean): BluetoothSocket {
        val s = if (secure) device.createRfcommSocketToServiceRecord(spp)
        else device.createInsecureRfcommSocketToServiceRecord(spp)
        try {
            s.connect()
        } catch (e: Exception) {
            try { s.close() } catch (_: Exception) {}
            throw e
        }
        return s
    }

    fun connect(device: BluetoothDevice) {
        close()
        val s = try {
            open(device, true)
        } catch (e: Exception) {
            open(device, false)
        }
        socket = s
        input = s.inputStream
        output = s.outputStream
    }

    fun close() {
        try { socket?.close() } catch (_: Exception) {}
        socket = null
        input = null
        output = null
    }

    /** Invia un comando e legge la risposta fino al prompt '>' (o al timeout). */
    @Synchronized
    fun send(cmd: String, timeoutMs: Long = 3000): String {
        val inp = input ?: throw IOException("Non connesso")
        val out = output ?: throw IOException("Non connesso")
        while (inp.available() > 0) inp.read()
        out.write((cmd + "\r").toByteArray())
        out.flush()
        val sb = StringBuilder()
        val end = System.currentTimeMillis() + timeoutMs
        var done = false
        while (!done && System.currentTimeMillis() < end) {
            if (inp.available() > 0) {
                val c = inp.read()
                if (c < 0) throw IOException("Connessione chiusa")
                if (c == '>'.code) {
                    done = true
                } else {
                    sb.append(c.toChar())
                }
            } else {
                Thread.sleep(4)
            }
        }
        return sb.toString()
            .replace('\r', '\n')
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
            .uppercase()
    }
}
