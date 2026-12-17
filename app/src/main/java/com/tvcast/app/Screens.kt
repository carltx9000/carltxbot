package com.tvcast.app

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
private fun Card2(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Card(modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }

// ============ INÍCIO ============
@Composable
fun HomeScreen(vm: TvViewModel) {
    var link by remember { mutableStateOf("") }
    var manualIp by remember { mutableStateOf("") }
    val clip = LocalClipboardManager.current
    LaunchedEffect(vm.sharedText) { vm.sharedText?.let { link = it; vm.sharedText = null } }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Card2 {
                Text("Reproduzir link na TV", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(link, { link = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Link do YouTube ou vídeo (mp4, m3u8…)") },
                    trailingIcon = { IconButton({ clip.getText()?.text?.let { link = it } }) { Icon(Icons.Default.ContentPaste, "Colar") } })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button({ vm.castLink(link) }, Modifier.weight(1f)) {
                        Icon(Icons.Default.Cast, null); Spacer(Modifier.width(6.dp)); Text("Enviar para a TV")
                    }
                    FilledTonalIconButton({ if (link.isNotBlank()) vm.addFavorite(SavedLink(link.substringAfter("//").take(40), link.trim())) }) {
                        Icon(Icons.Default.StarBorder, "Salvar")
                    }
                }
                Text("Dica: no app do YouTube, toque em Compartilhar › TV Cast.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .6f))
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("TVs na rede", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (vm.scanning) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            }
        }
        items(vm.devices, key = { it.ip }) { d ->
            val sel = vm.selected?.ip == d.ip
            Card(Modifier.fillMaxWidth().clickable { vm.select(d) }, shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor =
                    if (sel) MaterialTheme.colorScheme.primary.copy(alpha = .25f) else MaterialTheme.colorScheme.surface)) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Tv, null, tint = MaterialTheme.colorScheme.secondary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(d.name, style = MaterialTheme.typography.bodyLarge)
                        Text("${d.ip}  •  ${d.label.ifBlank { "sem recursos de rede" }}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (sel) Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        item {
            if (vm.devices.isEmpty() && !vm.scanning)
                Text("Nenhuma TV encontrada. Ligue a TV, conecte celular e TV no mesmo Wi-Fi e toque em ⟳.",
                    style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
        item {
            Card2 {
                Text("Adicionar por IP", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(manualIp, { manualIp = it }, Modifier.weight(1f), singleLine = true, label = { Text("Ex.: 192.168.0.20") })
                    Button({ if (manualIp.isNotBlank()) vm.connectManual(manualIp.trim()) }) { Text("OK") }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

// ============ MÍDIA ============
@Composable
fun MediaScreen(vm: TvViewModel) {
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { it?.let(vm::castLocal) }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Enviar do celular para a TV", style = MaterialTheme.typography.titleMedium)
        Text("O arquivo é servido pelo seu Wi-Fi; nada passa pela internet.", style = MaterialTheme.typography.bodySmall)
        listOf(
            Triple("Vídeos", Icons.Default.Movie, "video/*"),
            Triple("Fotos", Icons.Default.Photo, "image/*"),
            Triple("Músicas", Icons.Default.MusicNote, "audio/*"),
        ).forEach { (t, ic, mime) ->
            Card2(Modifier.clickable { pick.launch(mime) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(ic, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                    Spacer(Modifier.width(14.dp)); Text(t, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        Text("Requer TV com DLNA/Smart View (maioria das Samsung, LG, Sony, Philips, TCL, Xiaomi). Mantenha o app aberto durante a reprodução.",
            style = MaterialTheme.typography.bodySmall)
    }
}

// ============ ESPELHAR ============
@Composable
fun MirrorScreen(vm: TvViewModel, start: () -> Unit, stop: () -> Unit) {
    val ctx = LocalContext.current
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Card2 {
                Text("Espelhar tela inteira (melhor qualidade)", style = MaterialTheme.typography.titleMedium)
                Text("Abre o espelhamento do próprio Android (Smart View / Transmitir / Miracast / Chromecast), que tem áudio e baixa latência.",
                    style = MaterialTheme.typography.bodyMedium)
                Button({
                    val tries = listOf(Settings.ACTION_CAST_SETTINGS, "com.samsung.smartview.action.SMARTVIEW", Settings.ACTION_WIFI_SETTINGS)
                    for (a in tries) { if (runCatching { ctx.startActivity(Intent(a).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) break }
                }, Modifier.fillMaxWidth()) { Icon(Icons.Default.ScreenShare, null); Spacer(Modifier.width(8.dp)); Text("Abrir espelhamento do Android") }
            }
        }
        item {
            Card2 {
                Text("Espelhar pelo navegador da TV", style = MaterialTheme.typography.titleMedium)
                Text("Funciona em qualquer TV com navegador, sem Smart View. Mostra só imagem (sem som) e tem um pequeno atraso.",
                    style = MaterialTheme.typography.bodyMedium)
                val addr = if (vm.mirroring) vm.mirrorAddress() else null
                if (addr != null) {
                    Text("No navegador da TV, abra:", style = MaterialTheme.typography.bodySmall)
                    Text(addr, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.secondary)
                    OutlinedButton({ vm.pushMirrorToTv() }, Modifier.fillMaxWidth()) { Text("Tentar enviar para a TV automaticamente") }
                    Button(stop, Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) {
                        Icon(Icons.Default.Stop, null); Spacer(Modifier.width(8.dp)); Text("Parar espelhamento")
                    }
                } else {
                    Button(start, Modifier.fillMaxWidth()) { Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(8.dp)); Text("Iniciar espelhamento") }
                }
            }
        }
    }
}

// ============ CONTROLE ============
@Composable
fun RemoteScreen(vm: TvViewModel) {
    val d = vm.selected
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card2 {
            Text(vm.nowPlaying ?: "Nada tocando", style = MaterialTheme.typography.titleMedium, maxLines = 2)
            if (vm.durSec > 0) {
                Slider(vm.posSec.toFloat().coerceAtMost(vm.durSec.toFloat()), { vm.seekTo(it.toInt()) }, valueRange = 0f..vm.durSec.toFloat())
                Row { Text(fmt(vm.posSec)); Spacer(Modifier.weight(1f)); Text(fmt(vm.durSec)) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                IconButton({ vm.skip(-10) }) { Icon(Icons.Default.Replay10, "-10s") }
                FilledIconButton({ vm.pauseOrPlay(false) }) { Icon(Icons.Default.Pause, "Pausar") }
                FilledIconButton({ vm.pauseOrPlay(true) }) { Icon(Icons.Default.PlayArrow, "Tocar") }
                FilledIconButton({ vm.stop() }, colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.error)) { Icon(Icons.Default.Stop, "Parar") }
                IconButton({ vm.skip(10) }) { Icon(Icons.Default.Forward10, "+10s") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton({ vm.toggleMute() }) { Icon(if (vm.muted) Icons.Default.VolumeOff else Icons.Default.VolumeUp, "Mudo") }
                Slider(vm.volume, { vm.volume = it }, Modifier.weight(1f), valueRange = 0f..100f, onValueChangeFinished = { vm.applyVolume(vm.volume) })
            }
        }
        if (d?.isRoku == true) {
            Card2 {
                Text("Controle remoto (Roku)", style = MaterialTheme.typography.titleSmall)
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    RBtn(Icons.Default.KeyboardArrowUp) { vm.rokuKey("Up") }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        RBtn(Icons.Default.KeyboardArrowLeft) { vm.rokuKey("Left") }
                        Button({ vm.rokuKey("Select") }, shape = CircleShape, modifier = Modifier.size(64.dp), contentPadding = PaddingValues(0.dp)) { Text("OK") }
                        RBtn(Icons.Default.KeyboardArrowRight) { vm.rokuKey("Right") }
                    }
                    RBtn(Icons.Default.KeyboardArrowDown) { vm.rokuKey("Down") }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        RBtn(Icons.Default.ArrowBack) { vm.rokuKey("Back") }
                        RBtn(Icons.Default.Home) { vm.rokuKey("Home") }
                        RBtn(Icons.Default.PowerSettingsNew) { vm.rokuKey("Power") }
                        RBtn(Icons.Default.VolumeDown) { vm.rokuKey("VolumeDown") }
                        RBtn(Icons.Default.VolumeUp) { vm.rokuKey("VolumeUp") }
                    }
                }
            }
        } else {
            Text("O controle direcional (setas/OK) está disponível para TVs Roku. Nas demais, use os controles de mídia acima.",
                style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable private fun RBtn(icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) =
    FilledTonalIconButton(onClick, Modifier.size(52.dp)) { Icon(icon, null) }

private fun fmt(s: Int) = "%d:%02d".format(s / 60, s % 60)

// ============ SALVOS ============
@Composable
fun SavedScreen(vm: TvViewModel) {
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text("Favoritos", style = MaterialTheme.typography.titleMedium) }
        if (vm.favorites.isEmpty()) item { Text("Salve links na aba Início com a ⭐.", style = MaterialTheme.typography.bodySmall) }
        items(vm.favorites, key = { "f" + it.url }) { l ->
            LinkRow(l, Icons.Default.Delete, { vm.removeFavorite(l) }) { vm.castLink(l.url) }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Histórico", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (vm.history.isNotEmpty()) TextButton({ vm.clearHistory() }) { Text("Limpar") }
            }
        }
        items(vm.history, key = { "h" + it.url }) { l ->
            LinkRow(l, Icons.Default.StarBorder, { vm.addFavorite(l) }) { vm.castLink(l.url) }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun LinkRow(l: SavedLink, actionIcon: androidx.compose.ui.graphics.vector.ImageVector, onAction: () -> Unit, onPlay: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onPlay), shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(Modifier.padding(start = 14.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(l.title, maxLines = 1, style = MaterialTheme.typography.bodyLarge)
                Text(l.url, maxLines = 1, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .6f))
            }
            IconButton(onAction) { Icon(actionIcon, null) }
        }
    }
}
