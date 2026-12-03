package com.example.fujimonitor

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Best-effort Fujifilm PTP/IP client (reverse-engineered, untested on real X-S10). */
class FujiClient(
    private val log: (String) -> Unit,
    private val onFrame: (Bitmap) -> Unit,
) {
    companion object {
        const val HOST = "192.168.0.1"
        const val CMD_PORT = 55740
        const val EVT_PORT = 55741
        const val LIVE_PORT = 55742
    }

    @Volatile private var running = false
    private var cmd: Socket? = null
    private var evt: Socket? = null
    private var live: Socket? = null
    private var tid = 0

    private fun le(vararg parts: Any): ByteArray {
        val out = ByteArrayOutputStream()
        for (p in parts) {
            val b = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
            when (p) {
                is Int -> out.write(b.putInt(p).array(), 0, 4)
                is Short -> out.write(b.putShort(p).array(), 0, 2)
                is Long -> out.write(b.putLong(p).array(), 0, 8)
                is ByteArray -> out.write(p)
            }
        }
        return out.toByteArray()
    }

    private fun send(s: Socket, type: Int, payload: ByteArray) {
        s.getOutputStream().apply { write(le(payload.size + 8, type, payload)); flush() }
    }

    private fun read(s: Socket): Pair<Int, ByteArray> {
        val inp = DataInputStream(s.getInputStream())
        val hdr = ByteArray(8).also { inp.readFully(it) }
        val bb = ByteBuffer.wrap(hdr).order(ByteOrder.LITTLE_ENDIAN)
        val len = bb.int; val type = bb.int
        val body = ByteArray(len - 8).also { inp.readFully(it) }
        return type to body
    }

    private fun op(code: Int, params: IntArray = IntArray(0), data: ByteArray? = null): Pair<Int, ByteArray> {
        val s = cmd ?: error("not connected")
        tid++
        val p = ByteArrayOutputStream()
        p.write(le(if (data == null) 1 else 2, code.toShort(), tid))
        params.forEach { p.write(le(it)) }
        send(s, 6, p.toByteArray())
        if (data != null) {
            send(s, 9, le(tid, data.size.toLong()))
            send(s, 12, le(tid, data))
        }
        val got = ByteArrayOutputStream()
        while (true) {
            val (t, body) = read(s)
            when (t) {
                10, 12 -> got.write(body, 4, body.size - 4)
                7 -> {
                    val c = ByteBuffer.wrap(body).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
                    return c to got.toByteArray()
                }
            }
        }
    }

    private fun setProp(prop: Int, value: Int) {
        val (c, _) = op(0x1016, intArrayOf(prop), le(value))
        log("SetProp 0x%04X=%d -> 0x%04X".format(prop, value, c))
    }

    fun start() {
        running = true
        Thread {
            try {
                log("Connecting to $HOST:$CMD_PORT ...")
                val c = Socket().apply { connect(InetSocketAddress(HOST, CMD_PORT), 5000); tcpNoDelay = true }
                cmd = c
                val guid = ByteArray(16) { (it * 7 + 3).toByte() }
                val name = "Android".toByteArray(Charsets.UTF_16LE) + byteArrayOf(0, 0)
                send(c, 1, le(guid, name, 0x00010000))
                val (t, body) = read(c)
                if (t != 2) { log("Init failed, packet type $t"); return@Thread }
                val connNum = ByteBuffer.wrap(body).order(ByteOrder.LITTLE_ENDIAN).int
                log("Command channel OK (conn $connNum)")

                val e = Socket().apply { connect(InetSocketAddress(HOST, EVT_PORT), 5000) }
                evt = e
                send(e, 3, le(connNum))
                log("Event channel -> type ${read(e).first}")

                val (oc, _) = op(0x1002, intArrayOf(1))
                log("OpenSession -> 0x%04X".format(oc))

                // Guesses from community notes; check the log and adjust.
                try { setProp(0xDF01, 1) } catch (x: Exception) { log("prop fail: $x") }
                try { setProp(0xDF00, 1) } catch (x: Exception) { log("prop fail: $x") }

                startLive()
            } catch (x: Exception) {
                if (running) log("Error: $x")
            }
        }.start()
    }

    private fun startLive() {
        val s = Socket().apply { connect(InetSocketAddress(HOST, LIVE_PORT), 5000) }
        live = s
        log("Live view stream open")
        val inp = s.getInputStream()
        var buf = ByteArray(1 shl 20)
        var n = 0
        val chunk = ByteArray(65536)
        var frames = 0
        while (running) {
            val r = inp.read(chunk)
            if (r < 0) break
            if (n + r > buf.size) buf = buf.copyOf(maxOf(buf.size * 2, n + r))
            System.arraycopy(chunk, 0, buf, n, r); n += r
            // Extract JPEGs by scanning for SOI (FFD8) ... EOI (FFD9).
            while (true) {
                var a = -1
                for (i in 0 until n - 1) if (buf[i] == 0xFF.toByte() && buf[i + 1] == 0xD8.toByte()) { a = i; break }
                if (a < 0) { if (n > 4096) n = 0; break }
                var b = -1
                for (i in a + 2 until n - 1) if (buf[i] == 0xFF.toByte() && buf[i + 1] == 0xD9.toByte()) { b = i + 2; break }
                if (b < 0) break
                BitmapFactory.decodeByteArray(buf, a, b - a)?.let { onFrame(it); if (++frames == 1) log("First frame received") }
                System.arraycopy(buf, b, buf, 0, n - b); n -= b
            }
        }
        log("Live view ended")
    }

    fun shutter() = Thread {
        try { val (c, _) = op(0x100E, intArrayOf(0, 0)); log("Shutter -> 0x%04X".format(c)) }
        catch (x: Exception) { log("Shutter error: $x") }
    }.start()

    fun stop() {
        running = false
        listOf(live, evt, cmd).forEach { try { it?.close() } catch (_: Exception) {} }
    }
}
