package com.tvcast.app

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

const val TV_APK_URL = "https://raw.githubusercontent.com/carltx9000/carltxbot/tv-cast/apk/TvCastTV.apk"
private val Panel = Color(0xFF17172B)
private val Panel2 = Color(0xFF1F1F3A)
private val Accent = Color(0xFF9C7CFF)
private val Cyan = Color(0xFF26C6DA)
private val Good = Color(0xFF4CD08B)
private val Muted = Color(0xFF9A9AB5)

@Composable
private fun Section(title: String, icon: ImageVector? = null, content: @Composable ColumnScope.() -> Unit) =
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Panel)
            .border(BorderStroke(1.dp, Color(0xFF2B2B4A)), RoundedCornerShape(22.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) { Icon(icon, null, tint = Accent, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
        }
        content()
    }

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) =
    FilterChip(selected, onClick, label = { Text(label) },
        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFF3A2F7A), selectedLabelColor = Color.White))

@Composable
fun TopHeader(vm: TvViewModel) {
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(listOf(Accent, Cyan))), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Cast, null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text("TV Cast", fontWeight = FontWeight.Bold, fontSize = 20.sp)
            val ok = vm.browserActive || vm.selected != null
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(if (ok) Good else Color(0xFF666680)))
                Spacer(Modifier.width(6.dp))
                Text(when { vm.browserActive -> "TV conectada"; vm.selected != null -> vm.selected!!.name; else -> "Sem TV conectada" },
                    color = Muted, fontSize = 12.sp, maxLines = 1)
            }
        }
        IconButton({ vm.scan() }) { Icon(Icons.Default.Refresh, "Procurar de novo", tint = Muted) }
    }
}

// ================= TV (conectar + controle) =================
@Composable
fun TvScreen(vm: TvViewModel) {
    var manualIp by remember { mutableStateOf("") }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { ConnectCard(vm) }
        item { PlayerCard(vm) }
        item { RemoteCard(vm) }
        item { DisplayCard(vm) }
        item {
            Section("Outras TVs na rede", Icons.Default.Wifi) {
                Text("Para TVs com DLNA (Samsung, LG, Sony, Fire TV…) ou Roku. Se nada aparecer, use o endereço do navegador acima.",
                    color = Muted, fontSize = 12.sp)
                if (vm.scanning) LinearProgressIndicator(Modifier.fillMaxWidth())
                vm.devices.forEach { d ->
                    val sel = vm.selected?.ip == d.ip && !vm.useBrowser
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (sel) Color(0xFF30286A) else Panel2)
                        .clickable { vm.select(d) }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Tv, null, tint = Cyan)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(d.name, maxLines = 1)
                            Text("${d.ip}  •  ${d.label.ifBlank { "sem recursos" }}", color = Muted, fontSize = 12.sp)
                        }
                        if (sel) Icon(Icons.Default.CheckCircle, null, tint = Good)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(manualIp, { manualIp = it }, Modifier.weight(1f), singleLine = true, label = { Text("IP da TV (ex.: 192.168.0.20)") })
                    FilledTonalIconButton({ if (manualIp.isNotBlank()) vm.connectManual(manualIp.trim()) }) { Icon(Icons.Default.Add, "Adicionar") }
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun ConnectCard(vm: TvViewModel) {
    Section("Conectar à TV", if (vm.browserConnected) Icons.Default.CastConnected else Icons.Default.Cast) {
        if (vm.browserConnected) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.CheckCircle, null, tint = Good); Spacer(Modifier.width(8.dp))
                Text("TV conectada. Tela cheia, rotação e controle completos.")
            }
        } else {
            val app = vm.devices.firstOrNull { it.tvApp }
            if (app != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Tv, null, tint = Cyan); Spacer(Modifier.width(8.dp))
                    Text("${app.name} encontrada", Modifier.weight(1f))
                    Button({ vm.connectTvApp(app) }) { Text("Conectar") }
                }
            } else {
                Text("Instale o app TV Cast na TV (uma vez só):", color = Muted, fontSize = 13.sp)
                Text("1. Na Fire TV, instale o app Downloader e permita instalar apps desconhecidos\n" +
                    "2. No Downloader, digite o endereço abaixo e instale\n3. Abra o TV Cast na TV. O celular conecta sozinho.", fontSize = 14.sp)
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF0D0D1C)).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(TV_APK_URL.removePrefix("https://"), Modifier.weight(1f), color = Cyan, fontSize = 12.sp)
                    IconButton({ vm.copy(TV_APK_URL, "Endereço do app") }) { Icon(Icons.Default.ContentCopy, "Copiar endereço do app") }
                }
                Text("Se a TV tiver navegador, é só abrir este endereço nela:", color = Muted, fontSize = 12.sp)
            }
        }
        val addr = vm.tvAddress
        if (addr != null) {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF0D0D1C)).padding(start = 14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(addr.removePrefix("http://"), Modifier.weight(1f), color = Cyan, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                IconButton({ vm.copy(addr, "Endereço") }) { Icon(Icons.Default.ContentCopy, "Copiar endereço") }
            }
        } else Text("Conecte o celular ao Wi-Fi para ver o endereço.", color = Color(0xFFFF8A80))
        if (!vm.browserConnected) Text("Celular e TV precisam estar no mesmo Wi-Fi.", color = Muted, fontSize = 12.sp)
    }
}

@Composable
private fun PlayerCard(vm: TvViewModel) {
    Section("Tocando agora", Icons.Default.PlayCircle) {
        Text(vm.nowPlaying ?: "Nada tocando", fontWeight = FontWeight.Medium, maxLines = 2)
        if (vm.durSec > 0) {
            var drag by remember { mutableStateOf<Float?>(null) }
            Slider(drag ?: vm.posSec.toFloat().coerceAtMost(vm.durSec.toFloat()), { drag = it },
                valueRange = 0f..vm.durSec.toFloat(), onValueChangeFinished = { drag?.let { vm.seekTo(it.toInt()) }; drag = null })
            Row { Text(fmt((drag ?: vm.posSec.toFloat()).toInt()), color = Muted, fontSize = 12.sp); Spacer(Modifier.weight(1f)); Text(fmt(vm.durSec), color = Muted, fontSize = 12.sp) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            IconButton({ vm.prev() }) { Icon(Icons.Default.SkipPrevious, "Anterior") }
            IconButton({ vm.skip(-10) }) { Icon(Icons.Default.Replay10, "-10 s") }
            FilledIconButton({ vm.togglePlay() }, Modifier.size(56.dp)) { Icon(if (vm.paused) Icons.Default.PlayArrow else Icons.Default.Pause, "Play/Pause", modifier = Modifier.size(30.dp)) }
            IconButton({ vm.skip(10) }) { Icon(Icons.Default.Forward10, "+10 s") }
            IconButton({ vm.next() }) { Icon(Icons.Default.SkipNext, "Próximo") }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton({ vm.toggleMute() }) { Icon(if (vm.muted) Icons.Default.VolumeOff else Icons.Default.VolumeUp, "Mudo") }
            Slider(vm.volume, { vm.volume = it }, Modifier.weight(1f), valueRange = 0f..100f, onValueChangeFinished = { vm.applyVolume(vm.volume) })
            IconButton({ vm.stop() }) { Icon(Icons.Default.Stop, "Parar", tint = Color(0xFFFF6B6B)) }
        }
    }
}

// ----- Controle remoto estilo Fire TV -----
@Composable
private fun RBtn(icon: ImageVector, desc: String, size: Int = 58, onClick: () -> Unit) =
    Box(Modifier.size(size.dp).clip(CircleShape).background(Color(0xFF0F0F14)).border(1.dp, Color(0xFF2E2E3E), CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center) { Icon(icon, desc, tint = Color(0xFFEDEDF5), modifier = Modifier.size((size * 0.42f).dp)) }

@Composable
private fun RemoteCard(vm: TvViewModel) {
    val k = vm::key
    Section("Controle remoto", Icons.Default.SettingsRemote) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(36.dp)).background(Color(0xFF111118)).padding(vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.size(236.dp).clip(CircleShape).background(Color(0xFF1A1A24)), contentAlignment = Alignment.Center) {
                Box(Modifier.size(104.dp).clip(CircleShape).background(Color(0xFF0B0B10)).border(1.dp, Color(0xFF2E2E3E), CircleShape).clickable { k("Select") },
                    contentAlignment = Alignment.Center) { Text("OK", fontWeight = FontWeight.Bold, color = Muted) }
                IconButton({ k("Up") }, Modifier.align(Alignment.TopCenter).padding(top = 8.dp)) { Icon(Icons.Default.KeyboardArrowUp, "Cima", modifier = Modifier.size(34.dp)) }
                IconButton({ k("Down") }, Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp)) { Icon(Icons.Default.KeyboardArrowDown, "Baixo", modifier = Modifier.size(34.dp)) }
                IconButton({ k("Left") }, Modifier.align(Alignment.CenterStart).padding(start = 8.dp)) { Icon(Icons.Default.KeyboardArrowLeft, "Esquerda", modifier = Modifier.size(34.dp)) }
                IconButton({ k("Right") }, Modifier.align(Alignment.CenterEnd).padding(end = 8.dp)) { Icon(Icons.Default.KeyboardArrowRight, "Direita", modifier = Modifier.size(34.dp)) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                RBtn(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") { k("Back") }
                RBtn(Icons.Default.Home, "Início") { k("Home") }
                RBtn(Icons.Default.Menu, "Menu") { k("Menu") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                RBtn(Icons.Default.FastRewind, "Voltar 30 s") { k("Rev") }
                RBtn(Icons.Default.PlayArrow, "Play/Pause") { k("Select") }
                RBtn(Icons.Default.FastForward, "Avançar 30 s") { k("Fwd") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
                RBtn(Icons.Default.VolumeOff, "Mudo") { k("Mute") }
                Column(Modifier.width(58.dp).clip(RoundedCornerShape(29.dp)).background(Color(0xFF0F0F14)).border(1.dp, Color(0xFF2E2E3E), RoundedCornerShape(29.dp))) {
                    IconButton({ k("VolUp") }, Modifier.size(58.dp)) { Icon(Icons.Default.Add, "Volume +") }
                    IconButton({ k("VolDown") }, Modifier.size(58.dp)) { Icon(Icons.Default.Remove, "Volume -") }
                }
                RBtn(if (vm.fit == Fit.COVER) Icons.Default.FullscreenExit else Icons.Default.Fullscreen, "Tela cheia") {
                    vm.changeFit(if (vm.fit == Fit.COVER) Fit.CONTAIN else Fit.COVER)
                }
            }
        }
        Text("No modo navegador: as setas de cima e de baixo mudam o volume, e as laterais avançam ou voltam 10 s. Em TV Roku todos os botões controlam a TV.",
            color = Muted, fontSize = 12.sp)
    }
}

@Composable
private fun DisplayCard(vm: TvViewModel) {
    Section("Imagem na TV", Icons.Default.AspectRatio) {
        Text("Modo de exibição", color = Muted, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Fit.entries.forEach { Chip(it.label, vm.fit == it) { vm.changeFit(it) } } }
        Text("Rotação", color = Muted, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledTonalIconButton({ vm.rotate(-90) }) { Icon(Icons.Default.RotateLeft, "Girar à esquerda") }
            FilledTonalIconButton({ vm.rotate(90) }) { Icon(Icons.Default.RotateRight, "Girar à direita") }
            Chip("180°", vm.rotation == 180) { vm.changeRotation(if (vm.rotation == 180) 0 else 180) }
            Chip("Espelhar", vm.flipped) { vm.flip() }
            Chip("${vm.rotation}°", false) { vm.changeRotation(0) }
        }
        Text("Velocidade", color = Muted, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0.5f, 1f, 1.5f, 2f).forEach { Chip("${it}x".replace(".0x", "x"), vm.speed == it) { vm.changeSpeed(it) } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Chip("Repetir", vm.loop) { vm.toggleLoop() }
            Icon(Icons.Default.Timer, null, tint = Muted, modifier = Modifier.size(18.dp))
            var sel by remember { mutableIntStateOf(0) }
            listOf(0, 15, 30, 60).forEach { m -> Chip(if (m == 0) "Sem timer" else "$m min", sel == m) { sel = m; vm.sleepTimer(m) } }
        }
        if (vm.sleepLeftMin > 0) Text("A TV para em ${vm.sleepLeftMin} min", color = Cyan, fontSize = 12.sp)
    }
}

// ================= MÍDIA =================
@Composable
fun MediaScreen(vm: TvViewModel) {
    var link by remember { mutableStateOf("") }
    val clip = LocalClipboardManager.current
    LaunchedEffect(vm.sharedText) { vm.sharedText?.let { link = it; vm.sharedText = null } }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { vm.castLocal(it) }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Section("Reproduzir link", Icons.Default.Link) {
                OutlinedTextField(link, { link = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("YouTube, mp4, m3u8, mp3, imagem…") },
                    trailingIcon = { IconButton({ clip.getText()?.text?.let { link = it } }) { Icon(Icons.Default.ContentPaste, "Colar") } })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button({ vm.castLink(link) }, Modifier.weight(1f).height(48.dp)) {
                        Icon(Icons.Default.Cast, null); Spacer(Modifier.width(8.dp)); Text("Enviar para a TV")
                    }
                    FilledTonalIconButton({ if (link.isNotBlank()) vm.addFavorite(SavedLink(link.substringAfter("//").take(40), link.trim())) }, Modifier.size(48.dp)) {
                        Icon(Icons.Default.StarBorder, "Salvar")
                    }
                }
                Text("Dica: no YouTube, toque em Compartilhar e escolha TV Cast.", color = Muted, fontSize = 12.sp)
            }
        }
        item {
            Section("Do celular para a TV", Icons.Default.PermMedia) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(Triple("Vídeos", Icons.Default.Movie, "video/*"), Triple("Fotos", Icons.Default.Photo, "image/*"), Triple("Músicas", Icons.Default.MusicNote, "audio/*"))
                        .forEach { (t, ic, mime) ->
                            Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(Panel2).clickable { pick.launch(mime) }.padding(vertical = 16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(ic, null, tint = Accent, modifier = Modifier.size(30.dp)); Text(t, fontSize = 13.sp)
                            }
                        }
                }
                Text("Escolha vários de uma vez para criar uma fila. Mantenha o app aberto durante a reprodução.", color = Muted, fontSize = 12.sp)
            }
        }
        if (vm.queue.size > 1) {
            item { Text("Fila (${vm.queue.size})", fontWeight = FontWeight.SemiBold) }
            itemsIndexed(vm.queue) { i, q ->
                val cur = i == vm.qIndex
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (cur) Color(0xFF30286A) else Panel).clickable { vm.playIndex(i) }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (cur) Icons.Default.GraphicEq else Icons.Default.PlayArrow, null, tint = if (cur) Cyan else Muted)
                    Spacer(Modifier.width(10.dp)); Text(q.title, maxLines = 1)
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

// ================= ESPELHAR =================
@Composable
fun MirrorScreen(vm: TvViewModel, start: () -> Unit, stop: () -> Unit) {
    val ctx = LocalContext.current
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Section("Espelhar a tela do celular", Icons.Default.ScreenShare) {
                Text("Mostra a tela do celular na TV pelo navegador, sem precisar de Smart View ou Chromecast. Só imagem (sem som).", color = Muted, fontSize = 13.sp)
                if (vm.mirroring) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.FiberManualRecord, null, tint = Color(0xFFFF5252), modifier = Modifier.size(14.dp)); Spacer(Modifier.width(6.dp)); Text("Espelhando agora")
                    }
                    if (vm.browserActive) Button({ vm.showMirrorOnTv() }, Modifier.fillMaxWidth().height(48.dp)) { Icon(Icons.Default.Tv, null); Spacer(Modifier.width(8.dp)); Text("Mostrar na TV") }
                    val addr = vm.mirrorAddress()
                    if (addr != null) {
                        Text("Ou abra este link no navegador da TV:", color = Muted, fontSize = 12.sp)
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF0D0D1C)).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(addr.removePrefix("http://"), Modifier.weight(1f), color = Cyan, fontWeight = FontWeight.Bold)
                            IconButton({ vm.copy(addr, "Link do espelhamento") }) { Icon(Icons.Default.ContentCopy, "Copiar link") }
                        }
                    }
                    Button(stop, Modifier.fillMaxWidth().height(48.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD94A4A))) {
                        Icon(Icons.Default.Stop, null); Spacer(Modifier.width(8.dp)); Text("Parar espelhamento")
                    }
                } else {
                    Button(start, Modifier.fillMaxWidth().height(52.dp)) { Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(8.dp)); Text("Iniciar espelhamento") }
                    if (!vm.browserActive) Text("Conecte a TV pelo navegador (aba TV) para enviar automaticamente.", color = Muted, fontSize = 12.sp)
                }
            }
        }
        item {
            OutlinedButton({
                val tries = listOf(Settings.ACTION_CAST_SETTINGS, Settings.ACTION_WIFI_SETTINGS)
                for (a in tries) { if (runCatching { ctx.startActivity(Intent(a).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) break }
            }, Modifier.fillMaxWidth()) { Icon(Icons.Default.Settings, null); Spacer(Modifier.width(8.dp)); Text("Espelhamento nativo do Android (celulares novos)") }
        }
    }
}

// ================= SALVOS =================
@Composable
fun SavedScreen(vm: TvViewModel) {
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text("Favoritos", fontWeight = FontWeight.SemiBold, fontSize = 16.sp) }
        if (vm.favorites.isEmpty()) item { Text("Salve links com a estrela na aba Mídia.", color = Muted, fontSize = 12.sp) }
        items(vm.favorites, key = { "f" + it.url }) { l -> LinkRow(l, Icons.Default.Delete, { vm.removeFavorite(l) }) { vm.castLink(l.url) } }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Histórico", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                if (vm.history.isNotEmpty()) TextButton({ vm.clearHistory() }) { Text("Limpar") }
            }
        }
        items(vm.history, key = { "h" + it.url }) { l -> LinkRow(l, Icons.Default.StarBorder, { vm.addFavorite(l) }) { vm.castLink(l.url) } }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun LinkRow(l: SavedLink, actionIcon: ImageVector, onAction: () -> Unit, onPlay: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Panel).clickable(onClick = onPlay).padding(start = 14.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(l.title, maxLines = 1)
            Text(l.url, maxLines = 1, color = Muted, fontSize = 12.sp)
        }
        IconButton(onAction) { Icon(actionIcon, null) }
    }
}

private fun fmt(s: Int) = if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
