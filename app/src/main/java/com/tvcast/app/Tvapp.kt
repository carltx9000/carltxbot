package com.tvcast.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException

/** Fala com o app "TV Cast" instalado na TV (Fire TV / Android TV) por UDP. */
object Tvapp {
    const val PORT = 45678

    suspend fun discover(onFound: (TvDevice) -> Unit) = withContext(Dispatchers.IO) {
        val seen = HashSet<String>()
        DatagramSocket().use { s ->
            s.broadcast = true
            s.soTimeout = 300
            val msg = "TVCAST_DISCOVER".toByteArray()
            val targets = buildList {
                add("255.255.255.255")
                MediaServer.localIp()?.let { add(it.substringBeforeLast('.') + ".255") }
            }
            repeat(4) {
                targets.forEach { t -> runCatching { s.send(DatagramPacket(msg, msg.size, InetAddress.getByName(t), PORT)) } }
                val end = System.currentTimeMillis() + 700
                val buf = ByteArray(512)
                while (System.currentTimeMillis() < end) {
                    val p = DatagramPacket(buf, buf.size)
                    try { s.receive(p) } catch (_: SocketTimeoutException) { continue }
                    val text = String(p.data, 0, p.length)
                    if (!text.startsWith("TVCAST_HERE")) continue
                    val ip = p.address.hostAddress ?: continue
                    if (seen.add(ip)) onFound(TvDevice(ip, "TV Cast • " + text.substringAfter('|', "TV"), ip, tvApp = true))
                }
            }
        }
    }

    /** Manda a TV abrir o receptor servido pelo celular. */
    suspend fun connect(tvIp: String, phoneUrl: String) = withContext(Dispatchers.IO) {
        val data = "TVCAST_CONNECT|$phoneUrl".toByteArray()
        DatagramSocket().use { s ->
            repeat(2) {
                s.send(DatagramPacket(data, data.size, InetAddress.getByName(tvIp), PORT))
                delay(150)
            }
        }
    }
}
