package com.tvcast.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** Controle remoto completo para Roku (ECP). */
object Roku {
    private fun post(d: TvDevice, path: String) {
        val c = URL("http://${d.ip}:8060/$path").openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.connectTimeout = 3000; c.readTimeout = 3000
        c.doOutput = true; c.outputStream.use { }
        val code = c.responseCode; c.disconnect()
        if (code !in 200..299) error("Roku respondeu $code")
    }

    suspend fun key(d: TvDevice, key: String) = withContext(Dispatchers.IO) { post(d, "keypress/$key") }

    suspend fun type(d: TvDevice, text: String) = withContext(Dispatchers.IO) {
        text.forEach { post(d, "keypress/Lit_" + java.net.URLEncoder.encode(it.toString(), "UTF-8")) }
    }

    /** Abre o YouTube no Roku (id 837) já com o vídeo. */
    suspend fun launchYoutube(d: TvDevice, videoId: String) = withContext(Dispatchers.IO) {
        post(d, "launch/837?contentId=$videoId&mediaType=live")
    }
}
