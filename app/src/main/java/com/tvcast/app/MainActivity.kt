package com.tvcast.app

import android.Manifest
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

class MainActivity : ComponentActivity() {
    private val vm: TvViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleShare(intent)
        setContent {
            val scheme = darkColorScheme(
                primary = Color(0xFF9C7CFF), secondary = Color(0xFF26C6DA),
                background = Color(0xFF0B0B14), surface = Color(0xFF14142A),
                surfaceVariant = Color(0xFF1E1E3A), onSurface = Color(0xFFEAEAF5),
            )
            MaterialTheme(colorScheme = scheme) { AppRoot(vm) }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handleShare(intent) }

    private fun handleShare(i: Intent?) {
        if (i?.action == Intent.ACTION_SEND) vm.sharedText = i.getStringExtra(Intent.EXTRA_TEXT)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot(vm: TvViewModel) {
    var tab by remember { mutableIntStateOf(0) }
    val snack = remember { SnackbarHostState() }
    val ctx = androidx.compose.ui.platform.LocalContext.current

    LaunchedEffect(vm.message) { vm.message?.let { snack.showSnackbar(it); vm.message = null } }

    // Permissões / projeção de tela
    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val projLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == android.app.Activity.RESULT_OK && r.data != null) {
            MediaServer.start(ctx)
            ctx.startForegroundService(Intent(ctx, MirrorService::class.java)
                .putExtra(MirrorService.EXTRA_CODE, r.resultCode)
                .putExtra(MirrorService.EXTRA_DATA, r.data)
                .putExtra(MirrorService.EXTRA_QUALITY, 60))
            vm.mirroring = true
        } else vm.message = "Permissão de captura negada"
    }
    val startMirror = {
        if (Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        val mpm = ctx.getSystemService(android.content.Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projLauncher.launch(mpm.createScreenCaptureIntent())
    }
    val stopMirror = { MirrorService.stop(ctx); vm.mirroring = false }

    val tabs = listOf(
        Triple("Início", Icons.Default.Tv, 0), Triple("Mídia", Icons.Default.VideoLibrary, 1),
        Triple("Espelhar", Icons.Default.ScreenShare, 2), Triple("Controle", Icons.Default.Gamepad, 3),
        Triple("Salvos", Icons.Default.Star, 4),
    )
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            TopAppBar(
                title = { Column {
                    Text("TV Cast", style = MaterialTheme.typography.titleLarge)
                    Text(vm.selected?.let { "● ${it.name}" } ?: "Nenhuma TV conectada",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (vm.selected != null) MaterialTheme.colorScheme.secondary else Color.Gray)
                } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                actions = { IconButton(onClick = { vm.scan() }) { Icon(Icons.Default.Refresh, "Procurar TVs") } },
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                tabs.forEach { (label, icon, i) ->
                    NavigationBarItem(selected = tab == i, onClick = { tab = i },
                        icon = { Icon(icon, label) }, label = { Text(label, maxLines = 1) })
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                0 -> HomeScreen(vm)
                1 -> MediaScreen(vm)
                2 -> MirrorScreen(vm, startMirror, stopMirror)
                3 -> RemoteScreen(vm)
                else -> SavedScreen(vm)
            }
        }
    }
}
