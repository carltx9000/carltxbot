package com.tvcast.app

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class TvViewModel(app: Application) : AndroidViewModel(app) {
    private val store = Store(app)
    val devices = mutableStateListOf<TvDevice>()
    val favorites = mutableStateListOf<SavedLink>()
    val history = mutableStateListOf<SavedLink>()

    var selected by mutableStateOf<TvDevice?>(null); private set
    var scanning by mutableStateOf(false); private set
    var message by mutableStateOf<String?>(null)
    var nowPlaying by mutableStateOf<String?>(null); private set
    var posSec by mutableStateOf(0); private set
    var durSec by mutableStateOf(0); private set
    var volume by mutableStateOf(30f)
    var muted by mutableStateOf(false); private set
    var mirroring by mutableStateOf(false)
    var sharedText by mutableStateOf<String?>(null)

    private var scanJob: Job? = null
    private var pollJob: Job? = null
    private val ctx get() = getApplication<Application>()

    init {
        favorites.addAll(store.load("fav")); history.addAll(store.load("hist"))
        scan()
    }

    fun scan() {
        scanJob?.cancel()
        scanning = true
        scanJob = viewModelScope.launch {
            try {
                Ssdp.discover(ctx, onFound = { d ->
                    viewModelScope.launch {
                        val i = devices.indexOfFirst { it.ip == d.ip }
                        if (i >= 0) devices[i] = d else devices.add(d)
                        if (selected?.ip == d.ip) selected = d
                        if (selected == null && store.lastDeviceIp() == d.ip) selected = d
                    }
                })
            } catch (e: Exception) { message = "Falha ao procurar TVs: ${e.message}" }
            scanning = false
            if (devices.isEmpty()) message = "Nenhuma TV encontrada. Confirme que celular e TV estão no mesmo Wi-Fi."
        }
    }

    fun select(d: TvDevice) {
        selected = d; store.setLastDeviceIp(d.ip); message = "Conectado a ${d.name}"
        startPolling()
    }

    fun connectManual(ip: String) {
        val d = TvDevice(ip, "TV $ip", ip)
        if (devices.none { it.ip == ip }) devices.add(d)
        message = "Adicionada. Se for Roku, o controle remoto já funciona; para DLNA/YouTube a TV precisa aparecer na busca."
        select(d)
    }

    private inline fun go(crossinline block: suspend () -> Unit) {
        viewModelScope.launch {
            try { block() } catch (e: Exception) { message = e.message ?: "Erro desconhecido" }
        }
    }

    private fun needTv(): TvDevice? = selected ?: run { message = "Escolha uma TV primeiro (aba Início)"; null }

    // ---------- Links ----------
    fun castLink(raw: String) {
        val d = needTv() ?: return
        val link = raw.trim()
        if (link.isEmpty()) { message = "Cole um link"; return }
        go {
            val yt = Dial.youtubeId(link)
            if (yt != null) {
                when {
                    d.supportsDial -> Dial.launchYoutube(d, yt, Dial.youtubeListId(link))
                    d.isRoku -> Roku.launchYoutube(d, yt)
                    else -> error("Esta TV não aceita abrir o YouTube pela rede. Use o espelhamento de tela.")
                }
                nowPlaying = "YouTube • $yt"
                message = "Enviado para ${d.name}. Se não abrir, abra o app YouTube na TV uma vez."
            } else {
                if (!d.supportsDlna) error("Esta TV não tem DLNA. Só links do YouTube funcionam nela.")
                Dlna.play(d, link.substringAfterLast('/').substringBefore('?').ifBlank { "Vídeo" }, link, guessMime(link))
                nowPlaying = link.substringAfterLast('/').substringBefore('?')
                message = "Reproduzindo na ${d.name}"
            }
            addHistory(SavedLink(nowPlaying ?: link, link))
            startPolling()
        }
    }

    // ---------- Arquivos do celular ----------
    fun castLocal(uri: Uri) {
        val d = needTv() ?: return
        go {
            if (!d.supportsDlna) error("Esta TV não tem DLNA, então não recebe arquivos do celular.")
            val mime = ctx.contentResolver.getType(uri) ?: "video/mp4"
            MediaServer.start(ctx)
            val ip = MediaServer.localIp() ?: error("Sem Wi-Fi: não achei o IP do celular")
            val name = displayName(ctx, uri)
            val url = MediaServer.urlFor(ip, MediaServer.register(uri, mime))
            Dlna.play(d, name, url, mime)
            nowPlaying = name; message = "Reproduzindo $name na ${d.name}"
            startPolling()
        }
    }

    private fun displayName(c: Context, u: Uri): String =
        c.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: "Arquivo"

    private fun guessMime(u: String): String {
        val l = u.lowercase().substringBefore('?')
        return when {
            l.endsWith(".m3u8") -> "application/vnd.apple.mpegurl"
            l.endsWith(".mkv") -> "video/x-matroska"
            l.endsWith(".webm") -> "video/webm"
            l.endsWith(".mp3") -> "audio/mpeg"
            l.endsWith(".m4a") || l.endsWith(".aac") -> "audio/mp4"
            l.endsWith(".jpg") || l.endsWith(".jpeg") -> "image/jpeg"
            l.endsWith(".png") -> "image/png"
            else -> "video/mp4"
        }
    }

    // ---------- Espelhamento no navegador da TV ----------
    fun mirrorAddress(): String? = MediaServer.localIp()?.let { MediaServer.mirrorUrl(it) }

    /** Tenta abrir o endereço do espelho direto na TV (só funciona em algumas TVs via DLNA; senão digite no navegador da TV). */
    fun pushMirrorToTv() {
        val d = needTv() ?: return
        val url = mirrorAddress() ?: run { message = "Sem Wi-Fi"; return }
        go {
            if (!d.supportsDlna) error("Digite o endereço no navegador da TV: $url")
            Dlna.play(d, "Tela do celular", url, "image/jpeg")
            message = "Enviado. Se a TV não mostrar, digite o endereço no navegador dela."
        }
    }

    // ---------- Controles ----------
    fun pauseOrPlay(play: Boolean) { val d = needTv() ?: return; go { if (d.supportsDlna) { if (play) Dlna.resume(d) else Dlna.pause(d) } else Roku.key(d, "Play") } }
    fun stop() {
        val d = needTv() ?: return
        go { if (d.supportsDlna) runCatching { Dlna.stop(d) }; Dial.stopYoutube(d); nowPlaying = null; posSec = 0; durSec = 0 }
    }
    fun seekTo(sec: Int) { val d = needTv() ?: return; go { Dlna.seek(d, sec) ; posSec = sec } }
    fun skip(delta: Int) = seekTo((posSec + delta).coerceIn(0, if (durSec > 0) durSec else Int.MAX_VALUE))
    fun applyVolume(v: Float) { volume = v; val d = selected ?: return; if (d.renderingControlUrl != null) go { Dlna.setVolume(d, v.toInt()) } }
    fun toggleMute() { val d = needTv() ?: return; go { if (d.renderingControlUrl != null) { Dlna.setMute(d, !muted); muted = !muted } else Roku.key(d, "VolumeMute") } }
    fun rokuKey(k: String) { val d = needTv() ?: return; if (!d.isRoku) { message = "O controle direcional só funciona em TVs Roku"; return }; go { Roku.key(d, k) } }

    private fun startPolling() {
        pollJob?.cancel()
        val d = selected ?: return
        if (!d.supportsDlna) return
        pollJob = viewModelScope.launch {
            Dlna.getVolume(d)?.let { volume = it.toFloat() }
            while (isActive) {
                Dlna.position(d)?.let { (p, t) -> posSec = p; durSec = t }
                delay(1500)
            }
        }
    }

    // ---------- Favoritos / histórico ----------
    private fun addHistory(l: SavedLink) {
        history.removeAll { it.url == l.url }; history.add(0, l)
        while (history.size > 30) history.removeAt(history.lastIndex)
        store.save("hist", history)
    }
    fun addFavorite(l: SavedLink) { if (favorites.none { it.url == l.url }) { favorites.add(0, l); store.save("fav", favorites) } }
    fun removeFavorite(l: SavedLink) { favorites.remove(l); store.save("fav", favorites) }
    fun clearHistory() { history.clear(); store.save("hist", history) }
}
