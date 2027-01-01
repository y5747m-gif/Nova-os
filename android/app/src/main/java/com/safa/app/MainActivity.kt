package com.safa.app

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.safa.app.data.SongRepository
import com.safa.app.ui.AppWallpaperLayer
import com.safa.app.ui.BrandMark
import com.safa.app.ui.CollectionScreen
import com.safa.app.ui.LocalSurfaceAlpha
import com.safa.app.ui.MiniPlayerBar
import com.safa.app.ui.MusicLibraryScreen
import com.safa.app.ui.NowPlayingScreen
import com.safa.app.ui.PlayerViewModel
import com.safa.app.ui.PlaylistDetailScreen
import com.safa.app.ui.PlaylistsScreen
import com.safa.app.ui.SafaGlyph
import com.safa.app.ui.SafaIconKind
import com.safa.app.ui.SafaTheme
import com.safa.app.ui.SelectionActionBar
import com.safa.app.ui.SettingsScreen
import com.safa.app.ui.StudioScreen
import com.safa.app.ui.WallpaperPickerContent
import com.safa.app.ui.accentVerticalBrush

private enum class Route {
    LIBRARY, NOW_PLAYING, PLAYLISTS, PLAYLIST_DETAIL, COLLECTION, STUDIO, SETTINGS
}

class MainActivity : ComponentActivity() {

    companion object {
        /** فتح استوديو الريمكس مباشرة (من الويدجت أو الإشعار). */
        const val EXTRA_OPEN_STUDIO = "extra_open_studio"
        /** فتح تبويب القوائم مباشرة (من ويدجت الاستوديو). */
        const val EXTRA_OPEN_PLAYLISTS = "extra_open_playlists"
    }

    // العداد يضمن فتح نفس الملف مرة تانية لو اتشارك مرتين أثناء بقاء التطبيق مفتوحاً.
    private var sharedAudio by mutableStateOf<Pair<Uri, Long>?>(null)
    private var shareNumber = 0L

    /** طلب تنقّل جاي من ويدجت: الاسم + عداد يضمن التنفيذ كل مرة. */
    private var navRequest by mutableStateOf<Pair<String, Long>?>(null)
    private var navNumber = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleShareIntent(intent)
        handleNavigationIntent(intent)
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                SoundAsoRoot(sharedAudio, navRequest)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShareIntent(intent)
        handleNavigationIntent(intent)
    }

    /** اختصارات الويدجت: استوديو الريمكس أو القوائم. */
    private fun handleNavigationIntent(intent: Intent?) {
        if (intent == null) return
        when {
            intent.getBooleanExtra(EXTRA_OPEN_STUDIO, false) ->
                navRequest = "studio" to ++navNumber
            intent.getBooleanExtra(EXTRA_OPEN_PLAYLISTS, false) ->
                navRequest = "playlists" to ++navNumber
        }
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }
        if (uri != null) sharedAudio = uri to ++shareNumber
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SoundAsoRoot(
    sharedAudio: Pair<Uri, Long>?,
    navRequest: Pair<String, Long>?
) {
    val context = LocalContext.current
    val vm: PlayerViewModel = viewModel()
    val ui by vm.uiState.collectAsState()
    var route by remember { mutableStateOf(Route.LIBRARY) }
    var bottomTab by remember { mutableStateOf(Route.LIBRARY) }
    var collectionKind by remember { mutableStateOf("favorites") }
    var playlistId by remember { mutableStateOf("") }
    var showAppearance by remember { mutableStateOf(false) }
    var hasPermission by remember { mutableStateOf(SongRepository.hasAudioPermission(context)) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasPermission = granted }
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* تشغيل الموسيقى يظل متاحاً لو رفض المستخدم الإشعارات. */ }

    // مسح واحد فقط للمكتبة بعد الإذن؛ لا مسح موازٍ ثانٍ لميزة الفصل القديمة.
    LaunchedEffect(hasPermission) {
        if (hasPermission) vm.scanTracks()
    }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    LaunchedEffect(sharedAudio?.second) {
        sharedAudio?.first?.let { uri ->
            vm.playSharedUri(uri)
            bottomTab = Route.NOW_PLAYING
            route = Route.NOW_PLAYING
        }
    }
    // اختصار الويدجت: استوديو الريمكس أو القوائم.
    LaunchedEffect(navRequest?.second) {
        when (navRequest?.first) {
            "studio" -> {
                bottomTab = Route.STUDIO
                route = Route.STUDIO
            }
            "playlists" -> {
                bottomTab = Route.PLAYLISTS
                route = Route.PLAYLISTS
            }
        }
    }

    SafaTheme(themeId = ui.themeId, surfaceAlpha = ui.surfaceAlpha) {
        Box(Modifier.fillMaxSize()) {
            AppWallpaperLayer(vm = vm, modifier = Modifier.fillMaxSize())
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                BrandMark(size = 36.dp)
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text("SOUND ASO", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                                    Text(
                                        "مشغّل موسيقى على جهازك",
                                        fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                            }
                        },
                        actions = {
                            IconButton(onClick = { showAppearance = true }) {
                                SafaGlyph(SafaIconKind.Image, Modifier.size(22.dp), brush = accentVerticalBrush())
                            }
                            IconButton(onClick = { route = Route.SETTINGS }) {
                                SafaGlyph(SafaIconKind.Sliders, Modifier.size(22.dp), brush = accentVerticalBrush())
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = LocalSurfaceAlpha.current)
                        )
                    )
                },
                bottomBar = {
                    if (ui.selectedIds.isNotEmpty()) {
                        SelectionActionBar(vm)
                    } else {
                        Column {
                            MiniPlayerHost(vm, route != Route.NOW_PLAYING) {
                                bottomTab = Route.NOW_PLAYING
                                route = Route.NOW_PLAYING
                            }
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = LocalSurfaceAlpha.current)
                            ) {
                                listOf(
                                    Triple(Route.LIBRARY, "الأغاني", SafaIconKind.MusicNote),
                                    Triple(Route.NOW_PLAYING, "المشغّل", SafaIconKind.Play),
                                    Triple(Route.PLAYLISTS, "القوائم", SafaIconKind.Queue),
                                    Triple(Route.STUDIO, "الاستوديو", SafaIconKind.Remix)
                                ).forEach { (tab, label, icon) ->
                                    val selected = when (tab) {
                                        Route.PLAYLISTS -> route in listOf(Route.PLAYLISTS, Route.PLAYLIST_DETAIL, Route.COLLECTION)
                                        else -> route == tab
                                    }
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { bottomTab = tab; route = tab; vm.clearSelection() },
                                        icon = {
                                            SafaGlyph(
                                                icon, Modifier.size(23.dp),
                                                tint = if (selected) MaterialTheme.colorScheme.primary
                                                else Color.White.copy(alpha = 0.6f)
                                            )
                                        },
                                        label = { Text(label, fontWeight = FontWeight.Bold) },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.primary,
                                            selectedTextColor = MaterialTheme.colorScheme.tertiary,
                                            indicatorColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LocalSurfaceAlpha.current),
                                            unselectedIconColor = Color.White.copy(alpha = 0.6f),
                                            unselectedTextColor = Color.White.copy(alpha = 0.6f)
                                        )
                                    )
                                }
                            }
                        }
                    }
                },
                containerColor = Color.Transparent
            ) { padding ->
                Box(Modifier.fillMaxSize().padding(padding)) {
                    when (route) {
                        Route.LIBRARY -> MusicLibraryScreen(
                            vm = vm,
                            hasPermission = hasPermission,
                            onRequestPermission = { permissionLauncher.launch(SongRepository.audioPermission()) },
                            onOpenCollection = { kind -> collectionKind = kind; route = Route.COLLECTION },
                            onGoNowPlaying = { bottomTab = Route.NOW_PLAYING; route = Route.NOW_PLAYING }
                        )
                        Route.NOW_PLAYING -> NowPlayingScreen(
                            vm = vm,
                            onGoLibrary = { bottomTab = Route.LIBRARY; route = Route.LIBRARY },
                            onOpenStudio = { bottomTab = Route.STUDIO; route = Route.STUDIO }
                        )
                        Route.PLAYLISTS -> PlaylistsScreen(
                            vm = vm,
                            onOpenPlaylist = { id -> playlistId = id; route = Route.PLAYLIST_DETAIL },
                            onOpenCollection = { kind -> collectionKind = kind; route = Route.COLLECTION }
                        )
                        Route.PLAYLIST_DETAIL -> PlaylistDetailScreen(
                            vm = vm, playlistId = playlistId,
                            onBack = { route = Route.PLAYLISTS },
                            onGoNowPlaying = { bottomTab = Route.NOW_PLAYING; route = Route.NOW_PLAYING }
                        )
                        Route.COLLECTION -> CollectionScreen(
                            vm = vm, kind = collectionKind,
                            onBack = { route = Route.PLAYLISTS },
                            onGoNowPlaying = { bottomTab = Route.NOW_PLAYING; route = Route.NOW_PLAYING }
                        )
                        Route.STUDIO -> StudioScreen(vm = vm)
                        Route.SETTINGS -> SettingsScreen(playerVm = vm, onBack = { route = bottomTab })
                    }
                }
            }

            if (showAppearance) {
                ModalBottomSheet(
                    onDismissRequest = { showAppearance = false },
                    containerColor = MaterialTheme.colorScheme.surface,
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                ) { WallpaperPickerContent(vm) }
            }
        }
    }
}

/** المشغّل المصغّر يراقب تقدّم الأغنية هنا فقط، دون إعادة تركيب جذر التطبيق كله كل 250ms. */
@Composable
private fun MiniPlayerHost(vm: PlayerViewModel, visible: Boolean, onOpen: () -> Unit) {
    if (!visible) return
    val state by vm.playerState.collectAsState()
    val track = vm.trackById(state.currentTrackId) ?: return
    MiniPlayerBar(
        playerVm = vm,
        track = track,
        isPlaying = state.isPlaying,
        positionMs = state.positionMs,
        durationMs = state.durationMs,
        onOpen = onOpen
    )
}
