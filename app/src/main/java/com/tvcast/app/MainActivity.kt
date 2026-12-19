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
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.background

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

@Composable
fun AppRoot(vm: TvViewModel) {
    var tab by remember { mutableIntStateOf(0) }
    val snack = remember { SnackbarHostState() }
    val ctx = androidx.compose.ui.platform.LocalContext.current

    LaunchedEffect(vm.message) { vm.message?.let { snack.showSnackbar(it); vm.message = null } }

    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val projLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == android.app.Activity.RESULT_OK && r.data != null) {
            MediaServer.start(ctx)
            ctx.startForegroundService(Intent(ctx, MirrorService::class.java)
                .putExtra(MirrorService.EXTRA_CODE, r.resultCode)
                .putExtra(MirrorService.EXTRA_DATA, r.data)
                .putExtra(MirrorService.EXTRA_QUALITY, 60))
            vm.mirroring = true
            vm.showMirrorOnTv()
        } else vm.message = "Permissão de captura negada"
    }
    val startMirror = {
        if (Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        val mpm = ctx.getSystemService(android.content.Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projLauncher.launch(mpm.createScreenCaptureIntent())
    }
    val stopMirror = { MirrorService.stop(ctx); vm.mirrorStopped() }

    val tabs = listOf(
        "TV" to Icons.Default.Tv, "Mídia" to Icons.Default.VideoLibrary,
        "Espelhar" to Icons.Default.ScreenShare, "Salvos" to Icons.Default.Star,
    )
    Scaffold(
        containerColor = Color.Transparent,
        modifier = Modifier.background(Brush.verticalGradient(listOf(Color(0xFF0E0B22), Color(0xFF07080F)))),
        snackbarHost = { SnackbarHost(snack) },
        topBar = { TopHeader(vm) },
        bottomBar = {
            NavigationBar(containerColor = Color(0xFF10101C)) {
                tabs.forEachIndexed { i, (label, icon) ->
                    NavigationBarItem(selected = tab == i, onClick = { tab = i },
                        icon = { Icon(icon, label) }, label = { Text(label, maxLines = 1) },
                        colors = NavigationBarItemDefaults.colors(indicatorColor = Color(0xFF2A2250)))
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                0 -> TvScreen(vm)
                1 -> MediaScreen(vm)
                2 -> MirrorScreen(vm, startMirror, stopMirror)
                else -> SavedScreen(vm)
            }
        }
    }
}
