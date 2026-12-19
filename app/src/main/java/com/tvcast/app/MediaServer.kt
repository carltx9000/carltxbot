package com.tvcast.app

import android.content.Context
import android.net.Uri
import java.io.BufferedOutputStream
import java.io.OutputStream
import java.net.*
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/**
 * Servidor HTTP local (sem internet): entrega arquivos do celular para a TV (com suporte a Range,
 * necessário para avançar/voltar) e a tela espelhada em MJPEG (/mirror).
 */
object MediaServer {
    @Volatile var PORT = 8080
    private var server: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool()
    private val items = ConcurrentHashMap<String, Pair<Uri, String>>()
    @Volatile private var appCtx: Context? = null

    @Volatile var latestFrame: ByteArray? = null
    private val frameSeq = AtomicLong(0)
    @Volatile var mirrorClients = 0

    fun pushFrame(jpeg: ByteArray) { latestFrame = jpeg; frameSeq.incrementAndGet() }

    fun start(ctx: Context) {
        appCtx = ctx.applicationContext
        if (server?.isClosed == false) return
        var s: ServerSocket? = null
        for (p in intArrayOf(8080, 8081, 8765, 8888, 0)) {
            try {
                val t = ServerSocket()
                t.reuseAddress = true
                t.bind(InetSocketAddress(p))
                s = t; PORT = t.localPort; break
            } catch (_: Exception) { }
        }
        val sock = s ?: return
        server = sock
        Thread {
            while (!sock.isClosed) {
                val c = try { sock.accept() } catch (_: Exception) { break }
                pool.execute { runCatching { handle(c) }; runCatching { c.close() } }
            }
        }.apply { isDaemon = true; start() }
    }

    fun register(uri: Uri, mime: String): String {
        val token = java.lang.Long.toString(System.nanoTime(), 36) + ".bin"
        items[token] = uri to mime
        return token
    }

    fun urlFor(ip: String, token: String) = "http://$ip:$PORT/m/$token"
    fun mirrorUrl(ip: String) = "http://$ip:$PORT/mirror"
    fun tvUrl(ip: String) = "http://$ip:$PORT"

    fun localIp(): String? {
        // prefere interface Wi-Fi (wlan*) ou ponto de acesso (ap*)
        val ifs = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
        val cand = ifs.filter { it.isUp && !it.isLoopback }.flatMap { ni ->
            ni.inetAddresses.toList().filterIsInstance<Inet4Address>().map { ni.name to it.hostAddress!! }
        }
        return (cand.firstOrNull { it.first.startsWith("wlan") || it.first.startsWith("ap") } ?: cand.firstOrNull())?.second
    }

    private fun handle(sock: Socket) {
        sock.soTimeout = 30000
        val input = sock.getInputStream().bufferedReader(Charsets.ISO_8859_1)
        val first = input.readLine() ?: return
        val parts = first.split(" ")
        if (parts.size < 2) return
        val method = parts[0]; val path = parts[1].substringBefore('?')
        val query = parts[1].substringAfter('?', "").split('&').filter { it.contains('=') }
            .associate { it.substringBefore('=') to java.net.URLDecoder.decode(it.substringAfter('='), "UTF-8") }
        var ua = ""
        var range: String? = null
        while (true) {
            val l = input.readLine() ?: break
            if (l.isEmpty()) break
            if (l.startsWith("Range:", true)) range = l.substringAfter(':').trim()
            if (l.startsWith("User-Agent:", true)) ua = l.substringAfter(':').trim()
        }
        val out = BufferedOutputStream(sock.getOutputStream(), 64 * 1024)
        when {
            path.startsWith("/m/") -> serveFile(out, method, path.removePrefix("/m/"), range)
            path == "/" || path == "/tv" -> serveText(out, RECEIVER_HTML, "text/html; charset=utf-8")
            path == "/api/poll" -> serveText(out, Receiver.poll(query["since"]?.toLongOrNull() ?: -1L, ua), "application/json")
            path == "/api/state" -> { Receiver.state(query); serveText(out, "ok", "text/plain") }
            path == "/mirror" -> serveHtml(out)
            path == "/mirror.mjpg" -> serveMjpeg(out)
            else -> { out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n".toByteArray()); out.flush() }
        }
    }

    private fun serveText(out: OutputStream, body: String, type: String) {
        val b = body.toByteArray()
        out.write("HTTP/1.1 200 OK\r\nContent-Type: $type\r\nCache-Control: no-store\r\nContent-Length: ${b.size}\r\nConnection: close\r\n\r\n".toByteArray())
        out.write(b); out.flush()
    }

    private fun serveHtml(out: OutputStream) {
        val html = "<!doctype html><meta name=viewport content='width=device-width'><body style='margin:0;background:#000'>" +
            "<img src='/mirror.mjpg' style='width:100vw;height:100vh;object-fit:contain'></body>"
        val b = html.toByteArray()
        out.write("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${b.size}\r\nConnection: close\r\n\r\n".toByteArray())
        out.write(b); out.flush()
    }

    private fun serveMjpeg(out: OutputStream) {
        out.write(("HTTP/1.1 200 OK\r\nContent-Type: multipart/x-mixed-replace; boundary=frame\r\n" +
            "Cache-Control: no-cache\r\nConnection: close\r\n\r\n").toByteArray())
        out.flush()
        mirrorClients++
        try {
            var last = -1L
            while (true) {
                val seq = frameSeq.get()
                val f = latestFrame
                if (f == null || seq == last) { Thread.sleep(20); if (!MirrorService.running) break; continue }
                last = seq
                out.write("--frame\r\nContent-Type: image/jpeg\r\nContent-Length: ${f.size}\r\n\r\n".toByteArray())
                out.write(f); out.write("\r\n".toByteArray()); out.flush()
            }
        } finally { mirrorClients-- }
    }

    private fun serveFile(out: OutputStream, method: String, token: String, range: String?) {
        val (uri, mime) = items[token] ?: run {
            out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n".toByteArray()); out.flush(); return
        }
        val cr = appCtx!!.contentResolver
        val afd = cr.openAssetFileDescriptor(uri, "r") ?: return
        val total = afd.length.takeIf { it >= 0 } ?: afd.parcelFileDescriptor.statSize
        var start = 0L; var end = total - 1
        var partial = false
        range?.let { r ->
            Regex("bytes=(\\d*)-(\\d*)").find(r)?.let { m ->
                val a = m.groupValues[1]; val b = m.groupValues[2]
                if (a.isNotEmpty()) { start = a.toLong(); if (b.isNotEmpty()) end = minOf(b.toLong(), total - 1) }
                else if (b.isNotEmpty()) { start = maxOf(0, total - b.toLong()) }
                partial = true
            }
        }
        if (start > end) { out.write("HTTP/1.1 416 Range Not Satisfiable\r\nContent-Length: 0\r\n\r\n".toByteArray()); out.flush(); afd.close(); return }
        val len = end - start + 1
        val head = StringBuilder()
        head.append(if (partial) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
        head.append("Content-Type: $mime\r\nAccept-Ranges: bytes\r\nContent-Length: $len\r\n")
        if (partial) head.append("Content-Range: bytes $start-$end/$total\r\n")
        head.append("transferMode.dlna.org: Streaming\r\ncontentFeatures.dlna.org: DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000\r\n")
        head.append("Connection: close\r\n\r\n")
        out.write(head.toString().toByteArray())
        if (method != "HEAD") {
            afd.createInputStream().use { ins ->
                var skipped = 0L
                while (skipped < start) { val s = ins.skip(start - skipped); if (s <= 0) break; skipped += s }
                val buf = ByteArray(64 * 1024)
                var left = len
                while (left > 0) {
                    val n = ins.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                    if (n < 0) break
                    out.write(buf, 0, n); left -= n
                }
            }
        }
        out.flush(); afd.close()
    }
}
