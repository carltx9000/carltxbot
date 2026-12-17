package com.tvcast.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** Abre vídeos do YouTube direto no app YouTube da TV via protocolo DIAL. */
object Dial {
    fun youtubeId(link: String): String? {
        val s = link.trim()
        val patterns = listOf(
            Regex("""youtu\.be/([A-Za-z0-9_-]{11})"""),
            Regex("""[?&]v=([A-Za-z0-9_-]{11})"""),
            Regex("""youtube\.com/(?:shorts|embed|live|v)/([A-Za-z0-9_-]{11})"""),
        )
        patterns.forEach { r -> r.find(s)?.let { return it.groupValues[1] } }
        return if (Regex("^[A-Za-z0-9_-]{11}$").matches(s)) s else null
    }

    fun youtubeListId(link: String) = Regex("""[?&]list=([A-Za-z0-9_-]+)""").find(link)?.groupValues?.get(1)

    suspend fun launchYoutube(d: TvDevice, videoId: String, listId: String? = null) = withContext(Dispatchers.IO) {
        val base = d.dialAppUrl ?: error("Esta TV não suporta abrir o YouTube por rede (DIAL)")
        val c = URL("$base/YouTube").openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true
        c.connectTimeout = 4000; c.readTimeout = 8000
        c.setRequestProperty("Content-Type", "text/plain; charset=utf-8")
        val body = "v=$videoId" + (if (listId != null) "&list=$listId" else "")
        c.outputStream.use { it.write(body.toByteArray()) }
        val code = c.responseCode
        c.disconnect()
        if (code !in 200..299) error("A TV recusou o comando do YouTube (código $code). Abra o app YouTube na TV uma vez e tente de novo.")
    }

    suspend fun stopYoutube(d: TvDevice) = withContext(Dispatchers.IO) {
        val base = d.dialAppUrl ?: return@withContext
        runCatching {
            val c = URL("$base/YouTube/run").openConnection() as HttpURLConnection
            c.requestMethod = "DELETE"; c.connectTimeout = 3000; c.readTimeout = 3000
            c.responseCode; c.disconnect()
        }
    }
}
