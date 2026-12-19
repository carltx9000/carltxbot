package com.tvcast.app

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import org.json.JSONObject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class QItem(val title: String, val ref: String, val local: Boolean, val mime: String)

enum class Fit(val label: String, val css: String) {
    CONTAIN("Ajustar", "contain"), COVER("Tela cheia", "cover"), FILL("Esticar", "fill")
}

class TvViewModel(app: Application) : AndroidViewModel(app) {
    private val store = Store(app)
    val devices = mutableStateListOf<TvDevice>()
    val favorites = mutableStateListOf<SavedLink>()
    val history = mutableStateListOf<SavedLink>()
    val queue = mutableStateListOf<QItem>()

    var selected by mutableStateOf<TvDevice?>(null); private set
    var scanning by mutableStateOf(false); private set
    var message by mutableStateOf<String?>(null)
    var nowPlaying by mutableStateOf<String?>(null); private set
    var qIndex by mutableStateOf(-1); private set
    var posSec by mutableStateOf(0); private set
    var durSec by mutableStateOf(0); private set
    var paused by mutableStateOf(false); private set
    var volume by mutableStateOf(60f)
    var muted by mutableStateOf(false); private set
    var mirroring by mutableStateOf(false)
    var sharedText by mutableStateOf<String?>(null)

    // modo navegador (receptor próprio)
    var browserConnected by mutableStateOf(false); private set
    var useBrowser by mutableStateOf(true)
    var rotation by mutableStateOf(0); private set
    var fit by mutableStateOf(Fit.CONTAIN); private set
    var flipped by mutableStateOf(false); private set
    var speed by mutableStateOf(1f); private set
    var loop by mutableStateOf(false); private set
    var sleepLeftMin by mutableStateOf(0); private set
    var tvAddress by mutableStateOf<String?>(null); private set

    val browserActive get() = useBrowser && browserConnected

    private var scanJob: Job? = null
    private var pollJob: Job? = null
    private var slideJob: Job? = null
    private var sleepJob: Job? = null
    private val ctx get() = getApplication<Application>()

    init {
        favorites.addAll(store.load("fav")); history.addAll(store.load("hist"))
        runCatching { MediaServer.start(ctx) }
        refreshAddress()
        Receiver.onEnded = { viewModelScope.launch { next(auto = true) } }
        viewModelScope.launch {
            var was = false
            while (isActive) {
                val c = Receiver.connected
                if (c && !was) { useBrowser = true; message = "TV conectada" }
                was = c; browserConnected = c
                if (browserActive && Receiver.dur >= 0) {
                    posSec = Receiver.pos.toInt(); durSec = Receiver.dur.toInt().coerceAtLeast(0); paused = Receiver.paused
                }
                delay(700)
            }
        }
        scan()
    }

    fun refreshAddress() { tvAddress = MediaServer.localIp()?.let { MediaServer.tvUrl(it) } }

    fun copy(text: String, what: String = "Link") {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("TV Cast", text)); message = "$what copiado"
    }

    // ---------- Descoberta ----------
    fun scan() {
        refreshAddress()
        scanJob?.cancel()
        scanning = true
        scanJob = viewModelScope.launch {
            try {
                Ssdp.discover(ctx, onFound = { d ->
                    viewModelScope.launch {
                        val i = devices.indexOfFirst { it.ip == d.ip }
                        val m = if (i >= 0) d.copy(tvApp = devices[i].tvApp) else d
                        if (i >= 0) devices[i] = m else devices.add(m)
                        if (selected?.ip == d.ip) selected = m
                        if (selected == null && store.lastDeviceIp() == d.ip) selected = d
                    }
                })
            } catch (e: Exception) { message = "Falha ao procurar TVs: ${e.message}" }
            scanning = false
        }
        viewModelScope.launch {
            runCatching {
                Tvapp.discover { d ->
                    viewModelScope.launch {
                        val i = devices.indexOfFirst { it.ip == d.ip }
                        val m = if (i >= 0) devices[i].copy(tvApp = true, name = d.name) else d
                        if (i >= 0) devices[i] = m else devices.add(m)
                        if (!browserConnected) connectTvApp(m)
                    }
                }
            }
        }
    }

    fun connectTvApp(d: TvDevice) {
        val ip = MediaServer.localIp() ?: run { message = "Sem Wi-Fi"; return }
        useBrowser = true
        go { Tvapp.connect(d.ip, MediaServer.tvUrl(ip)); message = "Conectando à ${d.name}…" }
    }

    fun select(d: TvDevice) {
        if (d.tvApp) { connectTvApp(d); return }
        selected = d; store.setLastDeviceIp(d.ip); useBrowser = false; message = "Conectado a ${d.name}"
        startPolling()
    }

    fun connectManual(ip: String) {
        val d = TvDevice(ip, "TV $ip", ip)
        if (devices.none { it.ip == ip }) devices.add(d)
        select(d)
    }

    private inline fun go(crossinline block: suspend () -> Unit) {
        viewModelScope.launch {
            try { block() } catch (e: Exception) { message = e.message ?: "Erro desconhecido" }
        }
    }

    private fun needTarget(): Boolean {
        if (browserActive || selected != null) return true
        message = "Conecte uma TV primeiro (aba TV)"; return false
    }

    private fun browserOnly(): Boolean {
        if (browserActive) return true
        message = "Esta função precisa do modo navegador (tela cheia). Abra o endereço na TV."; return false
    }

    // ---------- Reprodução ----------
    private fun kindOf(mime: String) = when {
        mime.startsWith("audio") -> "audio"; mime.startsWith("image") -> "image"; else -> "video"
    }

    private suspend fun playNow(it: QItem) {
        slideJob?.cancel()
        val kind = kindOf(it.mime)
        if (browserActive) {
            val u = if (it.local) "/m/${it.ref}" else it.ref
            Receiver.send("play", "kind" to kind, "url" to u, "title" to it.title)
        } else {
            val d = selected ?: error("Conecte uma TV primeiro")
            if (!d.supportsDlna) error("Esta TV não tem DLNA. Abra o endereço no navegador da TV (aba TV).")
            val url = if (it.local) {
                MediaServer.start(ctx)
                val ip = MediaServer.localIp() ?: error("Sem Wi-Fi")
                MediaServer.urlFor(ip, it.ref)
            } else it.ref
            Dlna.play(d, it.title, url, it.mime)
            startPolling()
        }
        nowPlaying = it.title; paused = false; posSec = 0; durSec = 0
        if (kind == "image" && queue.size > 1) slideJob = viewModelScope.launch { delay(6000); next(auto = true) }
    }

    fun playIndex(i: Int) {
        if (!needTarget() || i !in queue.indices) return
        qIndex = i
        go { playNow(queue[i]) }
    }

    fun next(auto: Boolean = false) {
        if (qIndex + 1 < queue.size) playIndex(qIndex + 1)
        else if (!auto) message = "Fim da fila"
    }
    fun prev() { if (qIndex > 0) playIndex(qIndex - 1) }

    fun castLink(raw: String) {
        if (!needTarget()) return
        val link = raw.trim()
        if (link.isEmpty()) { message = "Cole um link"; return }
        val yt = Dial.youtubeId(link)
        go {
            if (yt != null) {
                val d = selected
                when {
                    browserActive -> Receiver.send(JSONObject().put("type", "yt").put("id", yt).apply { Dial.youtubeListId(link)?.let { put("list", it) } })
                    d?.supportsDial == true -> Dial.launchYoutube(d, yt, Dial.youtubeListId(link))
                    d?.isRoku == true -> Roku.launchYoutube(d, yt)
                    else -> error("Esta TV não abre YouTube pela rede. Use o endereço no navegador da TV.")
                }
                nowPlaying = "YouTube • $yt"; paused = false
                message = "Enviado para a TV"
            } else {
                val name = link.substringAfterLast('/').substringBefore('?').ifBlank { "Vídeo" }
                queue.clear(); queue.add(QItem(name, link, false, guessMime(link))); qIndex = 0
                playNow(queue[0])
            }
            addHistory(SavedLink(nowPlaying ?: link, link))
        }
    }

    fun castLocal(uris: List<Uri>) {
        if (!needTarget() || uris.isEmpty()) return
        MediaServer.start(ctx)
        queue.clear()
        uris.forEach { u ->
            val mime = ctx.contentResolver.getType(u) ?: "video/mp4"
            queue.add(QItem(displayName(ctx, u), MediaServer.register(u, mime), true, mime))
        }
        playIndex(0)
        if (uris.size > 1) message = "${uris.size} arquivos na fila"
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

    // ---------- Espelhar tela ----------
    fun mirrorAddress(): String? = MediaServer.localIp()?.let { MediaServer.mirrorUrl(it) }

    fun showMirrorOnTv() {
        if (browserActive) { Receiver.send("mirror"); message = "Tela do celular enviada para a TV"; return }
        val d = selected ?: run { message = "Abra o endereço da aba TV no navegador da TV"; return }
        val url = mirrorAddress() ?: run { message = "Sem Wi-Fi"; return }
        go {
            if (!d.supportsDlna) error("Abra o endereço da aba TV no navegador da TV")
            Dlna.play(d, "Tela do celular", url, "image/jpeg")
        }
    }

    fun mirrorStopped() { mirroring = false; if (browserActive) Receiver.send("stop") }

    // ---------- Controles ----------
    fun togglePlay() {
        if (!needTarget()) return
        val d = selected
        go {
            if (browserActive) Receiver.send(if (paused) "resume" else "pause")
            else if (d?.supportsDlna == true) { if (paused) Dlna.resume(d) else Dlna.pause(d) }
            else if (d?.isRoku == true) Roku.key(d, "Play")
            paused = !paused
        }
    }

    fun stop() {
        if (!needTarget()) return
        val d = selected
        slideJob?.cancel()
        go {
            if (browserActive) Receiver.send("stop")
            else if (d != null) { if (d.supportsDlna) runCatching { Dlna.stop(d) }; Dial.stopYoutube(d) }
            nowPlaying = null; posSec = 0; durSec = 0; paused = false
        }
    }

    fun seekTo(sec: Int) {
        if (!needTarget()) return
        val d = selected
        go { if (browserActive) Receiver.send("seek", "abs" to sec) else Dlna.seek(d!!, sec); posSec = sec }
    }

    fun skip(delta: Int) {
        if (browserActive) { Receiver.send("seek", "rel" to delta); return }
        seekTo((posSec + delta).coerceIn(0, if (durSec > 0) durSec else Int.MAX_VALUE))
    }

    fun applyVolume(v: Float) {
        volume = v
        if (browserActive) { Receiver.send("vol", "v" to (v / 100.0)); return }
        val d = selected ?: return
        if (d.renderingControlUrl != null) go { Dlna.setVolume(d, v.toInt()) }
    }

    fun volumeStep(delta: Int) = applyVolume((volume + delta).coerceIn(0f, 100f))

    fun toggleMute() {
        if (!needTarget()) return
        val d = selected
        go {
            if (browserActive) Receiver.send("mute", "m" to !muted)
            else if (d?.renderingControlUrl != null) Dlna.setMute(d, !muted)
            else if (d?.isRoku == true) Roku.key(d, "VolumeMute")
            muted = !muted
        }
    }

    fun rotate(delta: Int) { if (browserOnly()) { rotation = ((rotation + delta) % 360 + 360) % 360; Receiver.send("rot", "deg" to rotation) } }
    fun changeRotation(deg: Int) { if (browserOnly()) { rotation = deg; Receiver.send("rot", "deg" to deg) } }
    fun flip() { if (browserOnly()) { flipped = !flipped; Receiver.send("flip") } }
    fun changeFit(f: Fit) { if (browserOnly()) { fit = f; Receiver.send("fit", "v" to f.css) } }
    fun changeSpeed(s: Float) { if (browserOnly()) { speed = s; Receiver.send("speed", "v" to s.toDouble()) } }
    fun toggleLoop() { if (browserOnly()) { loop = !loop; Receiver.send("loop", "v" to loop) } }

    fun sleepTimer(min: Int) {
        sleepJob?.cancel()
        if (min <= 0) { sleepLeftMin = 0; message = "Timer desligado"; return }
        sleepLeftMin = min
        sleepJob = viewModelScope.launch {
            while (sleepLeftMin > 0) { delay(60_000); sleepLeftMin-- }
            stop()
        }
        message = "A TV para em $min min"
    }

    /** Botões do controle remoto. */
    fun key(k: String) {
        val d = selected
        if (!browserActive && d?.isRoku == true) {
            val map = mapOf("Mute" to "VolumeMute", "VolUp" to "VolumeUp", "VolDown" to "VolumeDown")
            go { Roku.key(d, map[k] ?: k) }; return
        }
        if (!needTarget()) return
        when (k) {
            "Up" -> volumeStep(+10)
            "Down" -> volumeStep(-10)
            "Left" -> skip(-10)
            "Right" -> skip(+10)
            "Select" -> togglePlay()
            "Back" -> stop()
            "Home" -> { if (browserActive) Receiver.send("stop"); nowPlaying = null }
            "Menu" -> if (browserOnly()) changeFit(Fit.entries[(fit.ordinal + 1) % Fit.entries.size])
            "Rev" -> skip(-30)
            "Fwd" -> skip(+30)
            "Mute" -> toggleMute()
            "VolUp" -> volumeStep(+10)
            "VolDown" -> volumeStep(-10)
        }
    }

    private fun startPolling() {
        pollJob?.cancel()
        val d = selected ?: return
        if (!d.supportsDlna) return
        pollJob = viewModelScope.launch {
            Dlna.getVolume(d)?.let { volume = it.toFloat() }
            while (isActive) {
                if (!browserActive) Dlna.position(d)?.let { (p, t) -> posSec = p; durSec = t }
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
    fun addFavorite(l: SavedLink) { if (favorites.none { it.url == l.url }) { favorites.add(0, l); store.save("fav", favorites); message = "Salvo nos favoritos" } }
    fun removeFavorite(l: SavedLink) { favorites.remove(l); store.save("fav", favorites) }
    fun clearHistory() { history.clear(); store.save("hist", history) }
}
