package com.tvcast.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** Controle DLNA/UPnP: enviar mídia, play/pause/stop, seek, volume, mudo. */
object Dlna {
    private const val AVT = "urn:schemas-upnp-org:service:AVTransport:1"
    private const val RC = "urn:schemas-upnp-org:service:RenderingControl:1"

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun soap(controlUrl: String, service: String, action: String, args: String): String {
        val body = """<?xml version="1.0" encoding="utf-8"?>
<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body><u:$action xmlns:u="$service">$args</u:$action></s:Body></s:Envelope>"""
        val c = URL(controlUrl).openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true
        c.connectTimeout = 4000; c.readTimeout = 6000
        c.setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"")
        c.setRequestProperty("SOAPACTION", "\"$service#$action\"")
        c.outputStream.use { it.write(body.toByteArray()) }
        val code = c.responseCode
        val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText().orEmpty()
        c.disconnect()
        if (code !in 200..299) error("TV respondeu $code ${Regex("<errorDescription>(.*?)</").find(text)?.groupValues?.get(1) ?: ""}")
        return text
    }

    private fun didl(title: String, url: String, mime: String): String {
        val cls = when {
            mime.startsWith("audio") -> "object.item.audioItem.musicTrack"
            mime.startsWith("image") -> "object.item.imageItem.photo"
            else -> "object.item.videoItem"
        }
        val proto = "http-get:*:$mime:*"
        return """<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/"><item id="0" parentID="0" restricted="1"><dc:title>${esc(title)}</dc:title><upnp:class>$cls</upnp:class><res protocolInfo="$proto">${esc(url)}</res></item></DIDL-Lite>"""
    }

    suspend fun play(d: TvDevice, title: String, url: String, mime: String) = withContext(Dispatchers.IO) {
        val ctl = d.avTransportUrl ?: error("TV sem suporte DLNA")
        runCatching { soap(ctl, AVT, "Stop", "<InstanceID>0</InstanceID>") }
        soap(ctl, AVT, "SetAVTransportURI",
            "<InstanceID>0</InstanceID><CurrentURI>${esc(url)}</CurrentURI><CurrentURIMetaData>${esc(didl(title, url, mime))}</CurrentURIMetaData>")
        soap(ctl, AVT, "Play", "<InstanceID>0</InstanceID><Speed>1</Speed>")
    }

    suspend fun resume(d: TvDevice) = withContext(Dispatchers.IO) {
        soap(d.avTransportUrl!!, AVT, "Play", "<InstanceID>0</InstanceID><Speed>1</Speed>")
    }
    suspend fun pause(d: TvDevice) = withContext(Dispatchers.IO) {
        soap(d.avTransportUrl!!, AVT, "Pause", "<InstanceID>0</InstanceID>")
    }
    suspend fun stop(d: TvDevice) = withContext(Dispatchers.IO) {
        soap(d.avTransportUrl!!, AVT, "Stop", "<InstanceID>0</InstanceID>")
    }

    suspend fun seek(d: TvDevice, seconds: Int) = withContext(Dispatchers.IO) {
        soap(d.avTransportUrl!!, AVT, "Seek",
            "<InstanceID>0</InstanceID><Unit>REL_TIME</Unit><Target>${fmt(seconds)}</Target>")
    }

    /** Posição atual e duração em segundos (ou null). */
    suspend fun position(d: TvDevice): Pair<Int, Int>? = withContext(Dispatchers.IO) {
        runCatching {
            val r = soap(d.avTransportUrl!!, AVT, "GetPositionInfo", "<InstanceID>0</InstanceID>")
            val pos = parse(Regex("<RelTime>(.*?)</RelTime>").find(r)?.groupValues?.get(1))
            val dur = parse(Regex("<TrackDuration>(.*?)</TrackDuration>").find(r)?.groupValues?.get(1))
            pos to dur
        }.getOrNull()
    }

    suspend fun getVolume(d: TvDevice): Int? = withContext(Dispatchers.IO) {
        val rc = d.renderingControlUrl ?: return@withContext null
        runCatching {
            val r = soap(rc, RC, "GetVolume", "<InstanceID>0</InstanceID><Channel>Master</Channel>")
            Regex("<CurrentVolume>(\\d+)</CurrentVolume>").find(r)?.groupValues?.get(1)?.toInt()
        }.getOrNull()
    }

    suspend fun setVolume(d: TvDevice, v: Int) = withContext(Dispatchers.IO) {
        val rc = d.renderingControlUrl ?: error("TV sem controle de volume DLNA")
        soap(rc, RC, "SetVolume", "<InstanceID>0</InstanceID><Channel>Master</Channel><DesiredVolume>${v.coerceIn(0, 100)}</DesiredVolume>")
    }

    suspend fun setMute(d: TvDevice, mute: Boolean) = withContext(Dispatchers.IO) {
        val rc = d.renderingControlUrl ?: error("TV sem controle de volume DLNA")
        soap(rc, RC, "SetMute", "<InstanceID>0</InstanceID><Channel>Master</Channel><DesiredMute>${if (mute) 1 else 0}</DesiredMute>")
    }

    private fun fmt(s: Int): String {
        val a = s.coerceAtLeast(0)
        return "%02d:%02d:%02d".format(a / 3600, a % 3600 / 60, a % 60)
    }

    private fun parse(t: String?): Int {
        val p = t?.split(":")?.mapNotNull { it.substringBefore('.').toIntOrNull() } ?: return 0
        return if (p.size == 3) p[0] * 3600 + p[1] * 60 + p[2] else 0
    }
}
