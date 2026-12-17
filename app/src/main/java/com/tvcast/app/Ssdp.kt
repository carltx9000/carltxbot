package com.tvcast.app

import android.content.Context
import android.net.wifi.WifiManager
import kotlinx.coroutines.*
import java.net.*
import java.util.concurrent.ConcurrentHashMap

/** Descobre TVs na rede: DLNA MediaRenderer, DIAL (YouTube) e Roku. */
object Ssdp {
    private val targets = listOf(
        "urn:schemas-upnp-org:device:MediaRenderer:1",
        "urn:dial-multiscreen-org:service:dial:1",
        "roku:ecp",
    )

    suspend fun discover(ctx: Context, onFound: (TvDevice) -> Unit, timeoutMs: Long = 5000) =
        withContext(Dispatchers.IO) {
            val wifi = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val lock = wifi.createMulticastLock("tvcast").apply { setReferenceCounted(false); acquire() }
            val seen = ConcurrentHashMap<String, Boolean>()
            val byIp = ConcurrentHashMap<String, TvDevice>()
            try {
                DatagramSocket().use { sock ->
                    sock.soTimeout = 800
                    val group = InetAddress.getByName("239.255.255.250")
                    repeat(2) {
                        targets.forEach { st ->
                            val msg = ("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\n" +
                                "MAN: \"ssdp:discover\"\r\nMX: 2\r\nST: $st\r\n\r\n").toByteArray()
                            runCatching { sock.send(DatagramPacket(msg, msg.size, group, 1900)) }
                        }
                        delay(150)
                    }
                    val end = System.currentTimeMillis() + timeoutMs
                    val buf = ByteArray(4096)
                    while (System.currentTimeMillis() < end && isActive) {
                        val p = DatagramPacket(buf, buf.size)
                        try { sock.receive(p) } catch (_: SocketTimeoutException) { continue }
                        val text = String(p.data, 0, p.length)
                        val headers = text.lines().drop(1).mapNotNull {
                            val i = it.indexOf(':'); if (i > 0) it.substring(0, i).trim().uppercase() to it.substring(i + 1).trim() else null
                        }.toMap()
                        val loc = headers["LOCATION"] ?: continue
                        if (seen.put(loc, true) != null) continue
                        launch {
                            runCatching { describe(loc) }.getOrNull()?.let { d ->
                                val merged = merge(byIp[d.ip], d)
                                byIp[d.ip] = merged
                                onFound(merged)
                            }
                        }
                    }
                }
            } finally {
                runCatching { lock.release() }
            }
        }

    private fun merge(old: TvDevice?, n: TvDevice): TvDevice {
        if (old == null) return n
        return old.copy(
            name = if (n.name.isNotBlank() && old.name.length < n.name.length) n.name else old.name,
            avTransportUrl = old.avTransportUrl ?: n.avTransportUrl,
            renderingControlUrl = old.renderingControlUrl ?: n.renderingControlUrl,
            dialAppUrl = old.dialAppUrl ?: n.dialAppUrl,
            isRoku = old.isRoku || n.isRoku,
        )
    }

    private fun describe(location: String): TvDevice {
        val url = URL(location)
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 2500; readTimeout = 2500
        }
        val appUrl = conn.getHeaderField("Application-URL")?.trimEnd('/')
        val xml = conn.inputStream.bufferedReader().readText()
        conn.disconnect()
        val ip = url.host
        val name = tag(xml, "friendlyName") ?: ip
        val base = "${url.protocol}://${url.host}:${if (url.port == -1) url.defaultPort else url.port}"
        var avt: String? = null
        var rc: String? = null
        Regex("<service>(.*?)</service>", RegexOption.DOT_MATCHES_ALL).findAll(xml).forEach { m ->
            val s = m.groupValues[1]
            val type = tag(s, "serviceType") ?: return@forEach
            val ctl = tag(s, "controlURL") ?: return@forEach
            val full = if (ctl.startsWith("http")) ctl else base + (if (ctl.startsWith("/")) ctl else "/$ctl")
            if (type.contains("AVTransport")) avt = full
            if (type.contains("RenderingControl")) rc = full
        }
        val roku = url.port == 8060 || xml.contains("roku", ignoreCase = true)
        return TvDevice(ip, name, ip, avt, rc, appUrl, roku)
    }

    private fun tag(xml: String, t: String) =
        Regex("<$t>(.*?)</$t>", RegexOption.DOT_MATCHES_ALL).find(xml)?.groupValues?.get(1)?.trim()
}
