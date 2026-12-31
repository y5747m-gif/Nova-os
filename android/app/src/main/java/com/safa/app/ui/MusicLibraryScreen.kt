package com.safa.app.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.safa.app.data.MusicLibrary
import com.safa.app.data.MusicTrack
import com.safa.app.data.Playlist
import com.safa.app.data.SongRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * مكتبة Sound ASO — قراءة سريعة من الكاش، بحث فوري، ترتيب متنوع،
 * مجموعات سريعة (مفضلة/أخيرة/أكثر استماعًا)، وقائمة إجراءات لكل أغنية.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicLibraryScreen(
    vm: PlayerViewModel,
    hasPermission: Boolean,
    onRequestPermission: () -> Unit,
    onOpenSafa: (MusicTrack) -> Unit,
    onOpenCollection: (String) -> Unit,
    onGoNowPlaying: () -> Unit
) {
    val context = LocalContext.current
    val state by vm.uiState.collectAsState()
    val engineState by vm.playerState.collectAsState()

    // إظهار أي خطأ تشغيل بدل الصمت
    LaunchedEffect(engineState.errorMessage) {
        engineState.errorMessage?.let { msg ->
            android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()
        }
    }
    val tracks = vm.filteredTracks()
    // الأغاني الظاهرة هنا — عشان «تحديد الكل» في شريط الإجراءات
    val visibleIds = tracks.map { it.id }
    LaunchedEffect(visibleIds) { vm.setSelectionScope(visibleIds) }

    var showWallpaper by remember { mutableStateOf(false) }

    // أغنية اليوم: أكثر أغنية اتسمعت (أو أول أغنية) لأول مرة في الواجهة
    val heroTrack = remember(state.tracks) {
        state.tracks.maxByOrNull { state.playCounts[it.id] ?: 0 }?.takeIf { (state.playCounts[it.id] ?: 0) > 0 }
            ?: state.tracks.firstOrNull { it.id != engineState.currentTrackId }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "أغانيك على تليفونك", fontSize = 27.sp, fontWeight = FontWeight.Black,
                    color = Color.White
                )
                Text(
                    if (state.loading) "بنفحص الجهاز بسرعة…"
                    else "${state.tracks.size} أغنية جاهزة — اختيارك بيشتغل على طول",
                    fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.6f)
                )
            }
            GlassIconButton(onClick = { showWallpaper = true }) {
                SafaGlyph(SafaIconKind.Image, Modifier.size(21.dp), tint = MaterialTheme.colorScheme.tertiary)
            }
            Spacer(Modifier.width(8.dp))
            GlassIconButton(onClick = { vm.scanTracks() }) {
                SafaGlyph(SafaIconKind.Refresh, Modifier.size(21.dp), tint = MaterialTheme.colorScheme.tertiary)
            }
        }
        Spacer(Modifier.height(12.dp))

        // البحث
        OutlinedTextField(
            value = state.searchQuery,
            onValueChange = vm::onSearchChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("دوّر على أغنية أو مطرب أو ألبوم…") },
            leadingIcon = { SafaGlyph(SafaIconKind.Search, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.tertiary) },
            trailingIcon = {
                if (state.searchQuery.isNotEmpty()) {
                    IconButton(onClick = { vm.onSearchChange("") }) {
                        SafaGlyph(SafaIconKind.Close, Modifier.size(20.dp), tint = Color.White.copy(alpha = 0.7f))
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp)
        )
        Spacer(Modifier.height(10.dp))

        // المحتوى كله في قائمة واحدة قابلة للتمرير: الترتيب + الهيرو +
        // المجموعات السريعة، وبعدين الأغاني — الأغاني واخدة الشاشة كلها
        // (مش حتة صغيرة تحت البطاقات) والصفوف كبيرة وسهلة الاختيار.
        LazyColumn(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(9.dp),
            contentPadding = PaddingValues(bottom = 10.dp)
        ) {
            val searching = state.searchQuery.isNotBlank()

            // الترتيب
            item(key = "sort_chips") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SortMode.values().toList()) { mode ->
                        val active = state.sortMode == mode
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LocalSurfaceAlpha.current),
                            modifier = Modifier.clickable { vm.setSortMode(mode) }
                        ) {
                            Text(
                                mode.label, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                                color = if (active) MaterialTheme.colorScheme.onPrimary else Color.White.copy(alpha = 0.75f),
                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }

            // بطاقة «أغنية اليوم» البطولية (بتتمرير لفوق وتختفي — بتسيّب مكان للأغاني)
            if (!searching && heroTrack != null && !state.loading) {
                item(key = "hero") {
                    val ht = heroTrack ?: return@item
                    HeroSongCard(
                        track = ht,
                        plays = state.playCounts[ht.id] ?: 0,
                        onPlay = {
                            vm.playTrack(ht, state.tracks)
                            onGoNowPlaying()
                        },
                        onOpenSafa = { onOpenSafa(ht) }
                    )
                }
            }

            // المجموعات السريعة
            if (!searching) {
                item(key = "quick_collections") {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        QuickCollectionCard(
                            icon = SafaIconKind.Favorite, title = "المفضلة",
                            subtitle = "${state.favorites.size} أغنية",
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenCollection("favorites") }
                        )
                        QuickCollectionCard(
                            icon = SafaIconKind.Clock, title = "الأخيرة",
                            subtitle = "${state.recents.size} أغنية",
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenCollection("recents") }
                        )
                        QuickCollectionCard(
                            icon = SafaIconKind.Eq, title = "الأكثر استماعًا",
                            subtitle = "تشغيلاتك",
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenCollection("top") }
                        )
                    }
                }
            }

            when {
                !hasPermission -> item(key = "permission") {
                    PermissionNeededCard(onRequestPermission)
                }
                state.loading && tracks.isEmpty() -> item(key = "loading") {
                    Box(Modifier.fillMaxWidth().padding(vertical = 36.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(12.dp))
                            Text("بنقرأ أغاني جهازك…", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.7f))
                        }
                    }
                }
                tracks.isEmpty() -> item(key = "empty") {
                    EmptyLibraryCard(
                        searching = searching,
                        onRescan = { vm.scanTracks() }
                    )
                }
                else -> {
                    item(key = "songs_header") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (searching) "نتايج البحث" else "كل الأغاني",
                                fontSize = 16.sp, fontWeight = FontWeight.Black,
                                color = Color.White
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "${tracks.size} أغنية",
                                fontSize = 12.5.sp, fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }
                    }
                    items(tracks, key = { it.id }) { track ->
                        TrackRow(
                            track = track,
                            selected = track.id in state.selectedIds,
                            selectionMode = state.selectedIds.isNotEmpty(),
                            onToggleSelect = { vm.toggleSelected(track.id) },
                            onLongPress = { vm.startSelection(track.id) },
                            isCurrent = track.id == engineState.currentTrackId,
                            isPlayingNow = engineState.isPlaying && track.id == engineState.currentTrackId,
                            isFav = state.favorites.contains(track.id),
                            plays = state.playCounts[track.id] ?: 0,
                            playlists = state.playlists,
                            onPlay = {
                                vm.playTrack(track, tracks)
                                onGoNowPlaying()
                            },
                            onPlayNext = {
                                vm.engine.enqueueTrack(track, playNext = true)
                                android.widget.Toast.makeText(
                                    context,
                                    "«${track.title}» هتشتغل بعد الأغنية الحالية",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            },
                            onAddToQueue = {
                                vm.engine.enqueueTrack(track, playNext = false)
                                android.widget.Toast.makeText(
                                    context,
                                    "اتضافت «${track.title}» لطابور الانتظار",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            },
                            onRadio = {
                                vm.playSimilar(track)
                                onGoNowPlaying()
                            },
                            onToggleFav = { vm.toggleFavorite(track.id) },
                            onOpenSafa = { onOpenSafa(track) },
                            onAddToPlaylist = { pl -> vm.addTrackToPlaylist(pl.id, track.id) },
                            onCreatePlaylist = { name ->
                                vm.createPlaylist(name)
                                val created = vm.uiState.value.playlists.firstOrNull { it.name == name.trim() }
                                if (created != null) vm.addTrackToPlaylist(created.id, track.id)
                            },
                            onShare = { shareTrack(context, track) }
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Text(
            "استخدم Sound ASO وصَفا بس مع الأغاني اللي عندك حقوق استخدامها.",
            fontSize = 12.sp, color = Color.White.copy(alpha = 0.4f),
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)
        )
    }

    if (showWallpaper) {
        ModalBottomSheet(
            onDismissRequest = { showWallpaper = false },
            containerColor = MaterialTheme.colorScheme.surface,
            sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            WallpaperPickerContent(vm)
        }
    }
}

@Composable
private fun QuickCollectionCard(
    icon: SafaIconKind,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
    Box(
        modifier.height(76.dp).clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LocalSurfaceAlpha.current * (0.85f)))
            .border(1.dp, borderColor, RoundedCornerShape(18.dp))
            .clickable { onClick() }
            .padding(12.dp)
    ) {
        Column {
            Box(
                Modifier.size(26.dp).clip(RoundedCornerShape(9.dp))
                    .background(accentBrush()),
                contentAlignment = Alignment.Center
            ) {
                SafaGlyph(icon, Modifier.size(16.dp), tint = Color.White)
            }
            Spacer(Modifier.height(5.dp))
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Black, color = Color.White, maxLines = 1)
            Text(subtitle, fontSize = 11.sp, color = Color.White.copy(alpha = 0.55f), fontWeight = FontWeight.Bold)
        }
    }
}

/** زر دائري زجاجي (أيقونة في إطار) مثل المرجع. */
@Composable
private fun GlassIconButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(androidx.compose.foundation.shape.CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LocalSurfaceAlpha.current * 0.8f))
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f), androidx.compose.foundation.shape.CircleShape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) { content() }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackRow(
    track: MusicTrack,
    selected: Boolean = false,
    selectionMode: Boolean = false,
    onToggleSelect: () -> Unit = {},
    onLongPress: () -> Unit = {},
    isCurrent: Boolean,
    isPlayingNow: Boolean,
    isFav: Boolean,
    plays: Int,
    playlists: List<Playlist>,
    onPlay: () -> Unit,
    onPlayNext: () -> Unit = {},
    onAddToQueue: () -> Unit = {},
    onRadio: () -> Unit = {},
    onToggleFav: () -> Unit,
    onOpenSafa: () -> Unit,
    onAddToPlaylist: (Playlist) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onShare: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var menuOpen by remember { mutableStateOf(false) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showCreateDialog by remember { mutableStateOf(false) }

    val thumb by produceState<Bitmap?>(initialValue = null, track.id) {
        value = withContext(Dispatchers.IO) { MusicLibrary.thumbnail(context, track, 144) }
    }

    Card(
        modifier = Modifier.fillMaxWidth()
            .border(
                width = if (selected || isCurrent) 1.5.dp else 1.dp,
                color = if (selected || isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.75f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                shape = RoundedCornerShape(18.dp)
            )
            .combinedClickable(
                onClick = { if (selectionMode) onToggleSelect() else onPlay() },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongPress()
                }
            ),
        colors = CardDefaults.cardColors(
            containerColor = when {
                selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                isCurrent -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LocalSurfaceAlpha.current)
                else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LocalSurfaceAlpha.current * (0.8f))
            }
        ),
        shape = RoundedCornerShape(18.dp)
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (thumb != null) {
                Image(
                    bitmap = thumb!!.asImageBitmap(), contentDescription = "غلاف",
                    modifier = Modifier.size(58.dp).clip(RoundedCornerShape(12.dp)),
                    contentScale = ContentScale.Crop
                )
            } else {
                Box(
                    Modifier.size(58.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.background),
                    contentAlignment = Alignment.Center
                ) {
                    SafaGlyph(SafaIconKind.MusicNote, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.tertiary)
                }
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    track.title, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                    color = if (isCurrent) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    buildString {
                        append(track.artist)
                        append(" · ")
                        append(SongRepository.formatDuration(track.durationSec))
                        if (plays > 0) append(" · $plays تشغيل")
                    },
                    fontSize = 13.sp, color = Color.White.copy(alpha = 0.55f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            if (isPlayingNow) {
                SafaGlyph(SafaIconKind.Eq, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.tertiary)
                Spacer(Modifier.width(4.dp))
            }
            if (isFav) {
                SafaGlyph(SafaIconKind.Favorite, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(2.dp))
            }
            if (selectionMode) {
                SelectionDot(selected)
            } else Box {
                IconButton(onClick = { menuOpen = true }) {
                    SafaGlyph(SafaIconKind.More, Modifier.size(22.dp), tint = Color.White.copy(alpha = 0.85f))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("تشغيل الآن") },
                        onClick = { menuOpen = false; onPlay() }
                    )
                    DropdownMenuItem(
                        text = { Text("تشغيل التالي") },
                        onClick = { menuOpen = false; onPlayNext() }
                    )
                    DropdownMenuItem(
                        text = { Text("إضافة لطابور الانتظار") },
                        onClick = { menuOpen = false; onAddToQueue() }
                    )
                    DropdownMenuItem(
                        text = { Text("شغّل أغاني زي دي (راديو)") },
                        onClick = { menuOpen = false; onRadio() }
                    )
                    DropdownMenuItem(
                        text = { Text(if (isFav) "إزالة من المفضلة" else "إضافة للمفضلة") },
                        onClick = { menuOpen = false; onToggleFav() }
                    )
                    DropdownMenuItem(
                        text = { Text("إضافة لقائمة تشغيل") },
                        onClick = { menuOpen = false; showAddDialog = true }
                    )
                    DropdownMenuItem(
                        text = { Text("إزالة الموسيقى بصَفا — الصوت بس") },
                        onClick = { menuOpen = false; onOpenSafa() }
                    )
                    DropdownMenuItem(
                        text = { Text("مشاركة") },
                        onClick = { menuOpen = false; onShare() }
                    )
                }
            }
        }
    }

    // حوار إضافة لقائمة
    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("إضافة لقائمة تشغيل", fontWeight = FontWeight.Black) },
            text = {
                Column {
                    if (playlists.isEmpty()) {
                        Text(
                            "لسه مفيش قوائم تشغيل. اعمل أول قائمة دلوقتي:",
                            fontSize = 14.sp, color = Color.White.copy(alpha = 0.65f)
                        )
                    } else {
                        playlists.forEach { pl ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        onAddToPlaylist(pl)
                                        showAddDialog = false
                                    }
                                    .padding(vertical = 12.dp, horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                SafaGlyph(SafaIconKind.MusicNote, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.tertiary)
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(pl.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                    Text("${pl.trackIds.size} أغنية", fontSize = 12.sp, color = Color.White.copy(alpha = 0.55f))
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    TextButton(onClick = {
                        showAddDialog = false
                        showCreateDialog = true
                    }) {
                        SafaGlyph(SafaIconKind.Add, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.tertiary)
                        Spacer(Modifier.width(6.dp))
                        Text("قائمة جديدة بهذه الأغنية", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.tertiary)
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("إغلاق") } },
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LocalSurfaceAlpha.current)
        )
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("اسم القائمة الجديدة", fontWeight = FontWeight.Black) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("مثلاً: أغاني الصبح، تمارين…") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (name.isNotBlank()) onCreatePlaylist(name)
                        showCreateDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
                ) { Text("إنشاء وإضافة", fontWeight = FontWeight.Black) }
            },
            dismissButton = { TextButton(onClick = { showCreateDialog = false }) { Text("إلغاء") } },
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LocalSurfaceAlpha.current)
        )
    }
}

/** علامة التحديد الدائرية على صف الأغنية في وضع التحديد المتعدد. */
@Composable
internal fun SelectionDot(selected: Boolean) {
    Box(
        Modifier.size(26.dp).clip(CircleShape)
            .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
            .border(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (selected) SafaGlyph(SafaIconKind.Check, Modifier.size(16.dp), tint = Color.White)
    }
}

@Composable
private fun PermissionNeededCard(onRequest: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LocalSurfaceAlpha.current)),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            SafaGlyph(SafaIconKind.MusicNote, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.tertiary)
            Spacer(Modifier.height(12.dp))
            Text(
                "محتاجين إذن الأغاني", fontSize = 20.sp, fontWeight = FontWeight.Black,
                color = Color.White, textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Sound ASO بيقرأ أغاني تليفونك عشان تشغّلها وتفلترها — الإذن للقراءة بس، ومش بيتبعت أي حاجة لأي سيرفر. فحص المكتبة بيتم على جهازك محلياً بسرعة.",
                fontSize = 14.sp, color = Color.White.copy(alpha = 0.65f), textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = onRequest,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("ادّي الإذن", fontWeight = FontWeight.Black, fontSize = 16.sp)
            }
        }
    }
}

@Composable
private fun EmptyLibraryCard(searching: Boolean, onRescan: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LocalSurfaceAlpha.current)),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(Modifier.padding(24.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            SafaGlyph(if (searching) SafaIconKind.Search else SafaIconKind.MusicNote, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.tertiary)
            Spacer(Modifier.height(8.dp))
            Text(
                if (searching) "مفيش نتائج للبحث ده" else "مفيش أغاني على الجهاز",
                fontSize = 18.sp, fontWeight = FontWeight.Black, color = Color.White
            )
            Spacer(Modifier.height(6.dp))
            Text(
                if (searching) "جرّب كلمة تانية — البحث فوري على العنوان والمطرب والألبوم."
                else "لو عندك أغاني في ملفاتك هتظهر هنا بعد إعادة الفحص.",
                fontSize = 14.sp, color = Color.White.copy(alpha = 0.6f), textAlign = TextAlign.Center
            )
            if (!searching) {
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = onRescan,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("إعادة فحص الجهاز", fontWeight = FontWeight.Black)
                }
            }
        }
    }
}

private fun shareTrack(context: Context, track: MusicTrack) {
    try {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "audio/*"
            putExtra(Intent.EXTRA_STREAM, track.uri)
            putExtra(Intent.EXTRA_SUBJECT, track.title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "شارك «${track.title}»"))
    } catch (_: Exception) {
        // لا يوجد تطبيق مشاركة
    }
}
