package com.safa.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.safa.app.api.ServerConfig
import com.safa.app.data.DeviceSong
import com.safa.app.data.HistoryEntry
import com.safa.app.data.SongRepository
import com.safa.app.lite.LiteSeparator
import com.safa.app.ui.Abyss850
import com.safa.app.ui.Abyss950
import com.safa.app.ui.Gold300
import com.safa.app.ui.Gold400
import com.safa.app.ui.Gold500
import com.safa.app.ui.JobPhase
import com.safa.app.ui.PlayerMode
import com.safa.app.ui.SafaPlayer
import com.safa.app.ui.SafaTheme
import com.safa.app.ui.SafaViewModel
import com.safa.app.ui.Sea300
import com.safa.app.ui.SelectedSong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

/** مسارات التنقل داخل التطبيق. */
private enum class Route { LIBRARY, DETAIL, PROCESSING, PLAYER, HISTORY }

class MainActivity : ComponentActivity() {

    private var sharedUriState: MutableState<Uri?> = mutableStateOf(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleShareIntent(intent)
        setContent {
            SafaTheme {
                // واجهة عربية RTL دايماً
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    SafaRoot(sharedUri = sharedUriState.value)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShareIntent(intent)
    }

    /** استقبال أغنية مشاركة من تطبيقات تانية. */
    private fun handleShareIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND) {
            val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            if (uri != null) sharedUriState.value = uri
        }
    }
}

// ===========================================================================
// الجذر
// ===========================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SafaRoot(sharedUri: Uri?) {
    val context = LocalContext.current
    val vm: SafaViewModel = viewModel()
    val state by vm.state.collectAsState()

    var route by remember { mutableStateOf(Route.LIBRARY) }
    var bottomTab by remember { mutableStateOf(Route.LIBRARY) }
    var showSettings by remember { mutableStateOf(false) }
    var hasPermission by remember { mutableStateOf(SongRepository.hasAudioPermission(context)) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
        if (granted) vm.loadSongs()
    }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* الإشعار اختياري — النتيجة تظهر داخل التطبيق على أي حال */ }

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            vm.selectFile(uri)
            route = Route.DETAIL
        }
    }

    // لما نوصل إذن — حمّل الأغاني
    LaunchedEffect(hasPermission) {
        if (hasPermission) vm.loadSongs()
    }

    // أغنية جت من مشاركة تطبيق تاني
    LaunchedEffect(sharedUri) {
        if (sharedUri != null) {
            vm.selectFile(sharedUri)
            route = Route.DETAIL
        }
    }

    // تقدّم الشغل بيودينا لشاشة المعالجة/المشغّلة
    LaunchedEffect(state.phase) {
        when (state.phase) {
            JobPhase.UPLOADING, JobPhase.PROCESSING, JobPhase.DOWNLOADING -> route = Route.PROCESSING
            JobPhase.DONE -> if (state.result != null) route = Route.PLAYER
            else -> {}
        }
    }

    val startWork = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        vm.startSeparation()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SafaStarLogo(size = 34.dp)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                "صَفا",
                                fontSize = 22.sp, fontWeight = FontWeight.Black,
                                color = Gold400
                            )
                            Text(
                                "مزيل الموسيقى",
                                fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                color = Sea300
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Filled.Settings, contentDescription = "الإعدادات", tint = Gold300)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Abyss950)
            )
        },
        bottomBar = {
            NavigationBar(containerColor = Abyss950) {
                NavigationBarItem(
                    selected = bottomTab == Route.LIBRARY && route != Route.HISTORY,
                    onClick = { bottomTab = Route.LIBRARY; route = Route.LIBRARY },
                    icon = { Icon(Icons.Filled.LibraryMusic, contentDescription = null) },
                    label = { Text("الأغاني", fontWeight = FontWeight.Bold) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Gold500, selectedTextColor = Gold400,
                        indicatorColor = Abyss850, unselectedIconColor = Color.White.copy(alpha = 0.6f),
                        unselectedTextColor = Color.White.copy(alpha = 0.6f)
                    )
                )
                NavigationBarItem(
                    selected = route == Route.HISTORY || bottomTab == Route.HISTORY,
                    onClick = { bottomTab = Route.HISTORY; route = Route.HISTORY },
                    icon = { Icon(Icons.Filled.History, contentDescription = null) },
                    label = { Text("مكتبتي", fontWeight = FontWeight.Bold) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Gold500, selectedTextColor = Gold400,
                        indicatorColor = Abyss850, unselectedIconColor = Color.White.copy(alpha = 0.6f),
                        unselectedTextColor = Color.White.copy(alpha = 0.6f)
                    )
                )
            }
        },
        containerColor = Abyss950
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (route) {
                Route.LIBRARY -> LibraryScreen(
                    state = state,
                    hasPermission = hasPermission,
                    onRequestPermission = {
                        permissionLauncher.launch(SongRepository.audioPermission())
                    },
                    onSearchChange = vm::onSearchChange,
                    songs = vm.filteredSongs(),
                    onSongClick = { song ->
                        vm.selectDeviceSong(song)
                        route = Route.DETAIL
                    },
                    onPickFile = {
                        filePicker.launch(arrayOf("audio/*"))
                    }
                )
                Route.DETAIL -> {
                    val sel = state.selected
                    if (sel == null) {
                        LaunchedEffect(Unit) { route = Route.LIBRARY }
                    } else {
                        DetailScreen(
                            state = state, selected = sel,
                            onBack = { route = Route.LIBRARY },
                            onLiteMode = vm::setLiteMode,
                            onStems4 = vm::setStems4,
                            onStart = startWork
                        )
                    }
                }
                Route.PROCESSING -> ProcessingScreen(
                    state = state,
                    title = state.selected?.title ?: state.result?.title ?: "أغنية",
                    onCancel = { vm.cancelWork(); route = Route.DETAIL }
                )
                Route.PLAYER -> {
                    val entry = state.result
                    if (entry == null) {
                        LaunchedEffect(Unit) { route = Route.LIBRARY }
                    } else {
                        PlayerScreen(
                            entry = entry,
                            onBack = {
                                vm.clearSelection()
                                route = Route.HISTORY
                            },
                            onSave = { kind -> vm.saveResultToMusic(entry, kind) },
                            savedToMusic = state.savedToMusic,
                            error = state.errorMessage
                        )
                    }
                }
                Route.HISTORY -> HistoryScreen(
                    history = state.history,
                    onOpen = { e ->
                        vm.openHistory(e)
                        route = Route.PLAYER
                    },
                    onDelete = vm::deleteHistory
                )
            }
        }
    }

    if (showSettings) {
        SettingsDialog(
            onDismiss = { showSettings = false },
            onSave = { url, token ->
                ServerConfig.save(context, url, token)
                vm.reloadApi()
                showSettings = false
            }
        )
    }
}

// ===========================================================================
// الشعار: نجمة ذهبية رباعية
// ===========================================================================

@Composable
private fun SafaStarLogo(size: androidx.compose.ui.unit.Dp) {
    Canvas(Modifier.size(size)) {
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val outer = this.size.minDimension / 2f
        val inner = outer * 0.22f
        val path = Path().apply {
            moveTo(cx, 0f); lineTo(cx + inner, cy - inner)
            lineTo(this@Canvas.size.width, cy); lineTo(cx + inner, cy + inner)
            lineTo(cx, this@Canvas.size.height); lineTo(cx - inner, cy + inner)
            lineTo(0f, cy); lineTo(cx - inner, cy - inner)
            close()
        }
        drawPath(path, Gold500)
        drawCircle(Gold300, radius = outer * 0.16f, center = Offset(cx, cy))
    }
}

// ===========================================================================
// شاشة المكتبة (أغاني الجهاز)
// ===========================================================================

@Composable
private fun LibraryScreen(
    state: com.safa.app.ui.SafaUiState,
    hasPermission: Boolean,
    onRequestPermission: () -> Unit,
    onSearchChange: (String) -> Unit,
    songs: List<DeviceSong>,
    onSongClick: (DeviceSong) -> Unit,
    onPickFile: () -> Unit
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(8.dp))
        Text(
            "اختار أغنية من تليفونك",
            fontSize = 28.sp, fontWeight = FontWeight.Black, color = Color.White
        )
        Text(
            "هنشيل الموسيقى منها بضغطة واحدة — ونرجّع لك الصوت بس والموسيقى بس.",
            fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            color = Color.White.copy(alpha = 0.65f)
        )
        Spacer(Modifier.height(16.dp))

        OutlinedTextField(
            value = state.searchQuery,
            onValueChange = onSearchChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("دوّر على أغنية أو مطرب…") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = Gold400) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp)
        )
        Spacer(Modifier.height(12.dp))

        Button(
            onClick = onPickFile,
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Gold500, contentColor = Color(0xFF2A1C00))
        ) {
            Icon(Icons.Filled.FolderOpen, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("اختار ملف صوت من الجهاز", fontSize = 17.sp, fontWeight = FontWeight.Black)
        }
        Spacer(Modifier.height(16.dp))

        when {
            !hasPermission -> PermissionCard(onRequestPermission)
            state.songsLoading -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Gold500)
            }
            songs.isEmpty() -> EmptyCard(
                "📭 مفيش أغاني على الجهاز",
                if (state.searchQuery.isBlank()) "لو عندك أغاني في ملفاتك، اختارها بالزر اللي فوق."
                else "مفيش نتائج للبحث ده. جرّب كلمة تانية."
            )
            else -> {
                Text(
                    "${songs.size} أغنية على تليفونك",
                    fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    color = Color.White.copy(alpha = 0.55f)
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
                    items(songs, key = { it.id }) { song ->
                        SongRow(song, onClick = { onSongClick(song) })
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "استخدم صَفا بس مع الأغاني اللي عندك حقوق استخدامها. الملفات بتتمسح من السيرفر بعد ساعة.",
            fontSize = 12.sp, color = Color.White.copy(alpha = 0.4f),
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
        )
    }
}

@Composable
private fun PermissionCard(onRequest: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Abyss850),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Filled.LibraryMusic, contentDescription = null, tint = Gold400, modifier = Modifier.size(40.dp))
            Spacer(Modifier.height(12.dp))
            Text(
                "محتاجين إذن الأغاني",
                fontSize = 20.sp, fontWeight = FontWeight.Black, color = Color.White, textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "صَفا بيقرأ أغاني تليفونك عشان تختار منها. الإذن ده للقراءة بس، ومش بيتبعت أي حاجة من غير ما تضغط «افصل».",
                fontSize = 14.sp, color = Color.White.copy(alpha = 0.65f), textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = onRequest,
                colors = ButtonDefaults.buttonColors(containerColor = Gold500, contentColor = Color(0xFF2A1C00)),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("ادّي الإذن", fontWeight = FontWeight.Black, fontSize = 16.sp)
            }
        }
    }
}

@Composable
private fun EmptyCard(title: String, subtitle: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Abyss850),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(Modifier.padding(24.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, fontSize = 18.sp, fontWeight = FontWeight.Black, color = Color.White)
            Spacer(Modifier.height(6.dp))
            Text(subtitle, fontSize = 14.sp, color = Color.White.copy(alpha = 0.6f), textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun SongRow(song: DeviceSong, onClick: () -> Unit) {
    val context = LocalContext.current
    val art by produceState<Bitmap?>(initialValue = null, song.uri) {
        value = withContext(Dispatchers.IO) { SongRepository.loadCoverArt(context, song.uri) }
    }
    Card(
        modifier = Modifier.fillMaxWidth().clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = Abyss850.copy(alpha = 0.85f)),
        shape = RoundedCornerShape(18.dp)
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (art != null) {
                Image(
                    art!!.asImageBitmap(), contentDescription = "غلاف",
                    modifier = Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)),
                    contentScale = ContentScale.Crop
                )
            } else {
                Box(
                    Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)).background(Abyss850),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.MusicNote, contentDescription = null, tint = Gold400)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    song.title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    song.artist + " · " + SongRepository.formatDuration(song.durationSec),
                    fontSize = 13.sp, color = Color.White.copy(alpha = 0.55f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            Icon(Icons.Filled.Add, contentDescription = "افصل", tint = Gold500)
        }
    }
}

// ===========================================================================
// شاشة تفاصيل الأغنية المنتقاة + خيارات الفصل
// ===========================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailScreen(
    state: com.safa.app.ui.SafaUiState,
    selected: SelectedSong,
    onBack: () -> Unit,
    onLiteMode: (Boolean) -> Unit,
    onStems4: (Boolean) -> Unit,
    onStart: () -> Unit
) {
    val context = LocalContext.current
    val art by produceState<Bitmap?>(initialValue = null, selected.uri) {
        value = withContext(Dispatchers.IO) { SongRepository.loadCoverArt(context, selected.uri) }
    }
    val liteEligible = selected.durationSec in 1..LiteSeparator.MAX_SECONDS
    val tooLongForFree = !state.isPro && selected.durationSec > 300
    val tooLongForPro = selected.durationSec > 600

    Column(
        Modifier.fillMaxSize().padding(horizontal = 16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع", tint = Gold400)
            }
            Text("تجهيز الفصل", fontSize = 20.sp, fontWeight = FontWeight.Black, color = Color.White)
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Abyss850),
            shape = RoundedCornerShape(22.dp)
        ) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                if (art != null) {
                    Image(
                        art!!.asImageBitmap(), contentDescription = "غلاف الأغنية",
                        modifier = Modifier.size(72.dp).clip(RoundedCornerShape(16.dp)),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Box(
                        Modifier.size(72.dp).clip(RoundedCornerShape(16.dp)).background(Abyss850),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.MusicNote, contentDescription = null, tint = Gold400, modifier = Modifier.size(36.dp))
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        selected.title, fontSize = 19.sp, fontWeight = FontWeight.Black,
                        color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                    if (selected.artist.isNotBlank()) {
                        Text(selected.artist, fontSize = 14.sp, color = Color.White.copy(alpha = 0.6f), maxLines = 1)
                    }
                    Text(
                        buildString {
                            if (selected.durationSec > 0) append(SongRepository.formatDuration(selected.durationSec))
                            if (selected.sizeBytes > 0) append(" · ").append(SongRepository.formatSize(selected.sizeBytes))
                        },
                        fontSize = 13.sp, color = Sea300, fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))

        // وضع السيرفر (الافتراضي، جودة كاملة)
        ModeCard(
            selected = !state.liteMode,
            title = "فصل بالسيرفر — جودة كاملة ⭐",
            subtitle = "بنرفع الأغنية لـ Demucs على السيرفر ونرجع لك صوت نقي بلا موسيقى. بياخد دقايق — وبنوريك التقدم.",
            onClick = { onLiteMode(false) }
        )
        Spacer(Modifier.height(10.dp))

        // الوضع الخفيف على الجهاز
        ModeCard(
            selected = state.liteMode,
            enabled = liteEligible,
            title = "وضع خفيف — على تليفونك من غير نت",
            subtitle = if (liteEligible)
                "للمقاطع الأقل من دقيقة. جودة أقل من السيرفر، بس شغال أوفلاين تماماً."
            else
                "الوضع الخفيف للمقاطع الأقل من دقيقة بس — الأغنية دي أطول من كده.",
            badge = "أوفلاين · جودة أقل",
            onClick = { if (liteEligible) onLiteMode(true) }
        )

        if (!state.liteMode) {
            Spacer(Modifier.height(16.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Abyss850.copy(alpha = 0.8f)),
                shape = RoundedCornerShape(18.dp)
            ) {
                Row(
                    Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "فصل ٤ مسارات (برو)",
                            fontSize = 16.sp, fontWeight = FontWeight.Black, color = Color.White
                        )
                        Text(
                            if (state.isPro) "صوت · طبول · بيز · بقية الموسيقى — كل مسار لوحده."
                            else "ميزة برو: صوت · طبول · بيز · بقية الموسيقى منفصلة.",
                            fontSize = 13.sp, color = Color.White.copy(alpha = 0.6f)
                        )
                    }
                    Switch(
                        checked = state.stems4 && state.isPro,
                        onCheckedChange = { if (state.isPro) onStems4(it) },
                        enabled = state.isPro
                    )
                }
            }
        }

        if (state.freeRemaining != null && !state.isPro) {
            Spacer(Modifier.height(12.dp))
            Text(
                "فاضلك النهاردة ${state.freeRemaining} أغاني مجانية (لحد ٥ دقايق).",
                fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Sea300,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(Modifier.weight(1f))

        if (tooLongForPro) {
            WarningBanner("الأغنية أطول من ١٠ دقايق — ده أقصى طول نقدر نعالجه.")
        } else if (tooLongForFree && !state.liteMode) {
            WarningBanner("الأغنية أطول من ٥ دقايق — حد الخطة المجانية. برو يمد لحد ١٠ دقايق.")
        }

        state.errorMessage?.let { err ->
            Spacer(Modifier.height(10.dp))
            WarningBanner(err)
        }

        Spacer(Modifier.height(12.dp))
        Button(
            onClick = onStart,
            enabled = !tooLongForPro && !(tooLongForFree && !state.liteMode) && !(state.liteMode && !liteEligible),
            modifier = Modifier.fillMaxWidth().height(60.dp),
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Gold500, contentColor = Color(0xFF2A1C00))
        ) {
            Text(
                if (state.liteMode) "✨ افصل على الجهاز (أوفلاين)" else "✨ شيل الموسيقى من الأغنية",
                fontSize = 19.sp, fontWeight = FontWeight.Black
            )
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun ModeCard(
    selected: Boolean,
    enabled: Boolean = true,
    title: String,
    subtitle: String,
    badge: String? = null,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) Gold500 else Color.White.copy(alpha = 0.12f),
                shape = RoundedCornerShape(18.dp)
            )
            .clickable(enabled = enabled) { onClick() },
        colors = CardDefaults.cardColors(
            containerColor = if (selected) Abyss850 else Abyss850.copy(alpha = 0.55f)
        ),
        shape = RoundedCornerShape(18.dp)
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(26.dp).clip(CircleShape)
                    .background(if (selected) Gold500 else Color.Transparent)
                    .border(2.dp, if (selected) Gold500 else Color.White.copy(alpha = 0.35f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (selected) Icon(Icons.Filled.Check, contentDescription = null, tint = Color(0xFF2A1C00), modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 16.sp, fontWeight = FontWeight.Black,
                    color = if (enabled) Color.White else Color.White.copy(alpha = 0.45f))
                Text(subtitle, fontSize = 13.sp, color = Color.White.copy(alpha = 0.6f))
                if (badge != null) {
                    Spacer(Modifier.height(6.dp))
                    Surface(shape = RoundedCornerShape(50), color = Gold500.copy(alpha = 0.18f)) {
                        Text(
                            badge, fontSize = 12.sp, fontWeight = FontWeight.Black,
                            color = Gold400, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WarningBanner(text: String) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF5C1414).copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Warning, contentDescription = null, tint = Color(0xFFFF8A80))
            Spacer(Modifier.width(8.dp))
            Text(text, color = Color(0xFFFFD7D2), fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }
}

// ===========================================================================
// شاشة المعالجة (تقدم حقيقي)
// ===========================================================================

@Composable
private fun ProcessingScreen(
    state: com.safa.app.ui.SafaUiState,
    title: String,
    onCancel: () -> Unit
) {
    val isUpload = state.phase == JobPhase.UPLOADING
    val isLite = state.liteMode
    val percent = when {
        isUpload -> state.uploadPercent
        isLite -> 50
        else -> state.serverProgress
    }

    Column(
        Modifier.fillMaxSize().padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(24.dp))
        SafaStarLogo(size = 64.dp)
        Spacer(Modifier.height(16.dp))
        Text("بنشتغل على…", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Sea300)
        Text(
            title, fontSize = 24.sp, fontWeight = FontWeight.Black, color = Color.White,
            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(20.dp))

        // موجة متحركة
        WaveBars(playing = true, modifier = Modifier.fillMaxWidth().height(70.dp))
        Spacer(Modifier.height(20.dp))

        if (isLite) {
            CircularProgressIndicator(color = Gold500, modifier = Modifier.size(54.dp))
            Spacer(Modifier.height(12.dp))
            Text(
                state.liteProgressText ?: "بنفصل على تليفونك…",
                fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.Center
            )
            Text(
                "وضع خفيف — جودة أقل، من غير نت",
                fontSize = 13.sp, color = Gold400, fontWeight = FontWeight.Bold
            )
        } else {
            LinearProgressIndicator(
                progress = { (percent.coerceIn(0, 100)) / 100f },
                modifier = Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(50)),
                color = Gold500, trackColor = Abyss850
            )
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    when {
                        isUpload -> "بنرفع الأغنية…"
                        state.queuePosition > 0 -> "في الانتظار: رقم ${state.queuePosition}"
                        state.stageLabel.isNotBlank() -> state.stageLabel
                        state.phase == JobPhase.DOWNLOADING -> "بننزّل النتيجة…"
                        else -> "بنفصل الصوت عن الموسيقى…"
                    },
                    fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.85f)
                )
                Text("$percent٪", fontSize = 15.sp, fontWeight = FontWeight.Black, color = Gold400)
            }
            Spacer(Modifier.height(16.dp))

            // الخطوات الثلاث
            StepRow("بنرفع الأغنية", done = !isUpload, active = isUpload)
            Spacer(Modifier.height(8.dp))
            StepRow(
                "بنفصل الصوت عن الموسيقى",
                done = state.phase == JobPhase.DOWNLOADING,
                active = !isUpload && state.phase != JobPhase.DOWNLOADING
            )
            Spacer(Modifier.height(8.dp))
            StepRow("بنجهّز النتيجة", done = state.phase == JobPhase.DOWNLOADING, active = state.phase == JobPhase.DOWNLOADING)
        }

        Spacer(Modifier.weight(1f))
        Text(
            "الفصل الحقيقي بالذكاء الاصطناعي بياخد وقت على حسب طول الأغنية — بنوريك التقدم الحقيقي، مش هنوعدك بحاجة فورية.",
            fontSize = 13.sp, color = Color.White.copy(alpha = 0.5f), textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = onCancel, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.Close, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("إلغاء", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun StepRow(label: String, done: Boolean, active: Boolean) {
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (active) Abyss850 else Color.Transparent)
            .border(1.dp, if (active) Gold500.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(28.dp).clip(CircleShape)
                .background(if (done) Gold500 else Color.Transparent)
                .border(2.dp, if (done || active) Gold500 else Color.White.copy(alpha = 0.3f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (done) Icon(Icons.Filled.Check, contentDescription = null, tint = Color(0xFF2A1C00), modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text(
            label, fontSize = 15.sp, fontWeight = FontWeight.Bold,
            color = if (active || done) Color.White else Color.White.copy(alpha = 0.5f)
        )
    }
}

@Composable
private fun WaveBars(playing: Boolean, modifier: Modifier = Modifier) {
    val heights = remember { List(26) { i -> 0.35f + 0.65f * kotlin.math.abs(kotlin.math.sin(i * 0.55)) } }
    Row(
        modifier, horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically
    ) {
        heights.forEachIndexed { i, h ->
            val gold = i % 3 == 0
            Box(
                Modifier.width(5.dp).height((h * 64).dp).clip(RoundedCornerShape(50))
                    .background(if (gold) Gold500 else Sea300.copy(alpha = 0.85f))
            )
        }
    }
}

// ===========================================================================
// شاشة المشغّلة — تبديل لحظي بين الأصلية/الصوت/الموسيقى
// ===========================================================================

@Composable
private fun PlayerScreen(
    entry: HistoryEntry,
    onBack: () -> Unit,
    onSave: (String) -> Unit,
    savedToMusic: Boolean,
    error: String?
) {
    val context = LocalContext.current
    val player = remember { SafaPlayer(context) }
    var mode by remember { mutableStateOf(PlayerMode.ORIGINAL) }
    var isPlaying by remember { mutableStateOf(false) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var speedIdx by remember { mutableStateOf(2) }
    val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)

    DisposableEffect(Unit) {
        onDispose { player.release() }
    }

    var available by remember { mutableStateOf<Set<PlayerMode>>(emptySet()) }

    LaunchedEffect(entry.id) {
        player.setSources(
            original = entry.originalPath,
            vocals = entry.vocalsPath,
            music = entry.musicPath,
            startMode = PlayerMode.VOCALS
        )
        mode = PlayerMode.VOCALS
        available = player.availableModes()
        player.setOnPlayingChanged { isPlaying = it }
        player.setOnEnded { isPlaying = false }
        durationMs = player.duration()
    }

    // تحديث الموضع كل ربع ثانية أثناء التشغيل
    LaunchedEffect(mode, isPlaying) {
        while (isPlaying) {
            positionMs = player.currentPosition()
            val d = player.duration()
            if (d > 0) durationMs = d
            delay(200)
        }
    }

    fun switchTo(m: PlayerMode) {
        player.switchMode(m)
        mode = player.mode
        positionMs = player.currentPosition()
        isPlaying = player.isPlaying()
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { player.pauseAll(); onBack() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع", tint = Gold400)
            }
            Text("النتيجة جاهزة", fontSize = 20.sp, fontWeight = FontWeight.Black, color = Color.White)
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Abyss850),
            shape = RoundedCornerShape(22.dp)
        ) {
            Column(Modifier.padding(18.dp)) {
                Text(entry.title, fontSize = 22.sp, fontWeight = FontWeight.Black, color = Color.White, maxLines = 2)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        when (entry.engine) {
                            "spleeter" -> "اتعملت بالمحرك الخفيف (Spleeter)"
                            "lite-mdx" -> "وضع خفيف على الجهاز — جودة أقل"
                            else -> "اتعملت بالذكاء الاصطناعي (Demucs)"
                        },
                        fontSize = 13.sp, color = Color.White.copy(alpha = 0.6f), fontWeight = FontWeight.Bold
                    )
                    if (entry.isLite) {
                        Spacer(Modifier.width(8.dp))
                        Surface(shape = RoundedCornerShape(50), color = Gold500.copy(alpha = 0.18f)) {
                            Text("أوفلاين · جودة أقل", fontSize = 11.sp, fontWeight = FontWeight.Black,
                                color = Gold400, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                // التبديل الثلاثي — فوري وبنفس الموضع
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PlayerMode.values().forEach { m ->
                        val isActive = mode == m
                        val enabled = available.contains(m)
                        Box(
                            Modifier.weight(1f).height(64.dp).clip(RoundedCornerShape(16.dp))
                                .background(if (isActive) Gold500 else Abyss950.copy(alpha = 0.6f))
                                .border(1.dp, if (isActive) Gold500 else Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
                                .clickable(enabled = enabled && !isActive) { switchTo(m) },
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(m.icon, fontSize = 18.sp)
                                Text(
                                    m.label, fontSize = 14.sp, fontWeight = FontWeight.Black,
                                    color = if (isActive) Color(0xFF2A1C00) else if (enabled) Color.White else Color.White.copy(alpha = 0.35f)
                                )
                            }
                        }
                    }
                }
                Text(
                    "بدّل بينهم في أي لحظة — الصوت هيكمل من نفس الثانية بالظبط.",
                    fontSize = 12.sp, color = Color.White.copy(alpha = 0.5f),
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                )

                Spacer(Modifier.height(8.dp))
                WaveBars(playing = isPlaying, modifier = Modifier.fillMaxWidth().height(44.dp))

                // شريط التقدم
                val sliderValue = if (durationMs > 0) positionMs.toFloat() / durationMs.toFloat() else 0f
                Slider(
                    value = sliderValue.coerceIn(0f, 1f),
                    onValueChange = { ratio ->
                        val target = (ratio * durationMs).toLong()
                        player.seekTo(target)
                        positionMs = target
                    },
                    valueRange = 0f..1f,
                    modifier = Modifier.fillMaxWidth(),
                    colors = SliderDefaults.colors(
                        thumbColor = Gold400,
                        activeTrackColor = Gold500,
                        inactiveTrackColor = Color.White.copy(alpha = 0.18f)
                    )
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(SongRepository.formatDuration((positionMs / 1000).toInt()), fontSize = 13.sp,
                        color = Color.White.copy(alpha = 0.65f), fontWeight = FontWeight.Bold)
                    Text(SongRepository.formatDuration((durationMs / 1000).toInt()), fontSize = 13.sp,
                        color = Color.White.copy(alpha = 0.65f), fontWeight = FontWeight.Bold)
                }

                // أزرار التحكم
                Row(
                    Modifier.fillMaxWidth().padding(top = 6.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { player.skipBy(-10_000); positionMs = player.currentPosition() }) {
                        Icon(Icons.Filled.Replay10, contentDescription = "رجوع ١٠ ثواني", tint = Color.White)
                    }
                    Spacer(Modifier.width(10.dp))
                    Box(
                        Modifier.size(68.dp).clip(CircleShape).background(Gold500)
                            .clickable {
                                player.toggle()
                                isPlaying = player.isPlaying()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (isPlaying) "إيقاف" else "تشغيل",
                            tint = Color(0xFF2A1C00), modifier = Modifier.size(38.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    IconButton(onClick = { player.skipBy(10_000); positionMs = player.currentPosition() }) {
                        Icon(Icons.Filled.Forward10, contentDescription = "تقديم ١٠ ثواني", tint = Color.White)
                    }
                }

                // السرعة
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Text("السرعة", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.6f))
                    Spacer(Modifier.width(8.dp))
                    speeds.forEachIndexed { idx, s ->
                        val active = idx == speedIdx
                        Box(
                            Modifier.clip(RoundedCornerShape(9.dp))
                                .background(if (active) Gold500 else Abyss950.copy(alpha = 0.6f))
                                .clickable {
                                    speedIdx = idx
                                    player.setSpeed(s)
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(if (s == 1f) "1×" else "${s}×", fontSize = 13.sp, fontWeight = FontWeight.Black,
                                color = if (active) Color(0xFF2A1C00) else Color.White.copy(alpha = 0.75f))
                        }
                        Spacer(Modifier.width(6.dp))
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // الحفظ والمشاركة
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = { onSave("vocals") },
                modifier = Modifier.weight(1f).height(54.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Gold500, contentColor = Color(0xFF2A1C00))
            ) {
                Icon(Icons.Filled.SaveAlt, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("حفظ الصوت بس", fontWeight = FontWeight.Black, fontSize = 15.sp)
            }
            OutlinedButton(
                onClick = { onSave("music") },
                modifier = Modifier.weight(1f).height(54.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Filled.SaveAlt, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("حفظ الموسيقى بس", fontWeight = FontWeight.Black, fontSize = 15.sp)
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = { shareFile(context, entry.vocalsPath, entry.title) },
            modifier = Modifier.fillMaxWidth().height(50.dp),
            shape = RoundedCornerShape(16.dp)
        ) {
            Icon(Icons.Filled.Share, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("شارك الصوت بس (واتساب…)", fontWeight = FontWeight.Bold)
        }

        if (savedToMusic) {
            Spacer(Modifier.height(10.dp))
            Surface(shape = RoundedCornerShape(12.dp), color = Gold500.copy(alpha = 0.15f), modifier = Modifier.fillMaxWidth()) {
                Text(
                    "✓ اتحفظ في Music/Safa على تليفونك",
                    color = Gold400, fontWeight = FontWeight.Black, fontSize = 14.sp,
                    modifier = Modifier.padding(12.dp), textAlign = TextAlign.Center
                )
            }
        }
        error?.let {
            Spacer(Modifier.height(10.dp))
            WarningBanner(it)
        }

        if (entry.stems.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Text("المسارات المنفصلة (برو)", fontSize = 16.sp, fontWeight = FontWeight.Black, color = Gold400)
            Spacer(Modifier.height(8.dp))
            entry.stems.forEach { (name, _) ->
                OutlinedButton(
                    onClick = { onSave("stem_$name") },
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("حفظ مسار: ${stemLabel(name)}", fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "النتيجة محفوظة في مكتبتك هنا على الجهاز — تقدر تشغّلها على طول من غير نت.",
            fontSize = 12.sp, color = Color.White.copy(alpha = 0.45f), textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(16.dp))
    }
}

private fun stemLabel(name: String): String = when (name) {
    "drums" -> "🥁 الطبول"
    "bass" -> "🎛 البيز"
    "other" -> "🎹 بقية الموسيقى"
    "vocals" -> "🎤 الصوت"
    else -> name
}

private fun shareFile(context: Context, path: String?, title: String) {
    if (path.isNullOrBlank()) return
    val file = File(path)
    if (!file.exists()) return
    val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = if (file.extension.equals("wav", true)) "audio/wav" else "audio/mpeg"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, title)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "شارك الصوت بس"))
}

// ===========================================================================
// شاشة مكتبتي (السجل المحلي)
// ===========================================================================

@Composable
private fun HistoryScreen(
    history: List<HistoryEntry>,
    onOpen: (HistoryEntry) -> Unit,
    onDelete: (HistoryEntry) -> Unit
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(8.dp))
        Text("مكتبتي", fontSize = 28.sp, fontWeight = FontWeight.Black, color = Color.White)
        Text(
            "الأغاني اللي فصلتها قبل كده — محفوظة على تليفونك، وتقدر تشغّلها من غير نت.",
            fontSize = 14.sp, color = Color.White.copy(alpha = 0.6f)
        )
        Spacer(Modifier.height(16.dp))

        if (history.isEmpty()) {
            EmptyCard(
                "📭 لسه مفيش حاجة هنا",
                "أول أغنية هتفصلها هتظهر هنا على طول، حتى بعد إعادة فتح التطبيق."
            )
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
                items(history, key = { it.id }) { entry ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = Abyss850.copy(alpha = 0.85f)),
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)).background(Abyss850),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Filled.MusicNote, contentDescription = null, tint = Gold400)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(
                                Modifier.weight(1f).clickable { onOpen(entry) }
                            ) {
                                Text(entry.title, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                                    color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    buildString {
                                        append(SongRepository.formatDuration(entry.durationSec))
                                        append(" · ")
                                        append(
                                            when {
                                                entry.isLite -> "وضع خفيف (أوفلاين)"
                                                entry.engine == "spleeter" -> "Spleeter"
                                                else -> "Demucs"
                                            }
                                        )
                                    },
                                    fontSize = 13.sp, color = Color.White.copy(alpha = 0.55f)
                                )
                            }
                            IconButton(onClick = { onOpen(entry) }) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = "شغّل", tint = Gold500)
                            }
                            IconButton(onClick = { onDelete(entry) }) {
                                Icon(Icons.Filled.Delete, contentDescription = "احذف", tint = Color(0xFFFF8A80))
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

// ===========================================================================
// إعدادات السيرفر
// ===========================================================================

@Composable
private fun SettingsDialog(onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    val context = LocalContext.current
    var url by remember { mutableStateOf(ServerConfig.baseUrl(context)) }
    var token by remember { mutableStateOf(ServerConfig.proToken(context)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("إعدادات السيرفر", fontWeight = FontWeight.Black) },
        text = {
            Column {
                Text(
                    "عنوان سيرفر صَفا (للفصل بالسيرفر). المحاكي: http://10.0.2.2:8000/ — وتليفون حقيقي: عنوان السيرفر المنشور (https).",
                    fontSize = 13.sp, color = Color.White.copy(alpha = 0.65f)
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = url, onValueChange = { url = it },
                    label = { Text("عنوان السيرفر") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = token, onValueChange = { token = it },
                    label = { Text("توكن برو (اختياري)") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(url, token) },
                colors = ButtonDefaults.buttonColors(containerColor = Gold500, contentColor = Color(0xFF2A1C00))
            ) { Text("حفظ", fontWeight = FontWeight.Black) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } },
        containerColor = Abyss850
    )
}
