package com.safa.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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

// ===========================================================================
// شاشة القوائم الرئيسية
// ===========================================================================

@Composable
fun PlaylistsScreen(
    vm: PlayerViewModel,
    onOpenPlaylist: (String) -> Unit,
    onOpenCollection: (String) -> Unit
) {
    val state by vm.uiState.collectAsState()
    var showCreate by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<Playlist?>(null) }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("قوائم التشغيل", fontSize = 27.sp, fontWeight = FontWeight.Black, color = Color.White)
                Text(
                    "مجموعاتك الخاصة — الصبح، التمارين، السهرة…",
                    fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.6f)
                )
            }
            IconButton(onClick = { showCreate = true }) {
                Icon(Icons.Filled.Add, contentDescription = "قائمة جديدة", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
            }
        }
        Spacer(Modifier.height(14.dp))

        // المجموعات الذكية
        CollectionShortcutRow(
            icon = Icons.Filled.Favorite, title = "المفضلة",
            subtitle = "${state.favorites.size} أغنية بتحبها",
            onClick = { onOpenCollection("favorites") }
        )
        Spacer(Modifier.height(9.dp))
        CollectionShortcutRow(
            icon = Icons.Filled.History, title = "سُمعت قريبًا",
            subtitle = "${state.recents.size} أغنية أخيرة",
            onClick = { onOpenCollection("recents") }
        )
        Spacer(Modifier.height(9.dp))
        CollectionShortcutRow(
            icon = Icons.Filled.EmojiEvents, title = "الأكثر استماعًا",
            subtitle = "حسب عدّاد تشغيلك",
            onClick = { onOpenCollection("top") }
        )
        Spacer(Modifier.height(18.dp))

        Text(
            "قوائمك (${state.playlists.size})",
            fontSize = 16.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.tertiary
        )
        Spacer(Modifier.height(10.dp))

        if (state.playlists.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LocalSurfaceAlpha.current)),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(
                    Modifier.padding(24.dp).fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.AutoMirrored.Filled.PlaylistPlay, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(44.dp))
                    Spacer(Modifier.height(10.dp))
                    Text("لسه مفيش قوائم", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Color.White)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "اعمل أول قائمة من زرار + فوق، أو من قائمة أي أغنية اختار «إضافة لقائمة تشغيل».",
                        fontSize = 14.sp, color = Color.White.copy(alpha = 0.6f), textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                items(state.playlists, key = { it.id }) { playlist ->
                    PlaylistCard(
                        playlist = playlist,
                        firstTrack = vm.playlistTracks(playlist).firstOrNull(),
                        totalSec = vm.playlistTracks(playlist).sumOf { it.durationSec },
                        onClick = { onOpenPlaylist(playlist.id) },
                        onDelete = { deleteTarget = playlist }
                    )
                }
            }
        }
    }

    if (showCreate) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text("قائمة تشغيل جديدة", fontWeight = FontWeight.Black) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("اسم القائمة") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (name.isNotBlank()) vm.createPlaylist(name)
                        showCreate = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
                ) { Text("إنشاء", fontWeight = FontWeight.Black) }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("إلغاء") } },
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LocalSurfaceAlpha.current)
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("حذف القائمة؟", fontWeight = FontWeight.Black) },
            text = {
                Text(
                    "«${target.name}» هتتحذف من قوائمك. الأغاني نفسها مش هتتمسح من الجهاز.",
                    fontSize = 14.sp, color = Color.White.copy(alpha = 0.7f)
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.deletePlaylist(target.id)
                        deleteTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB3261E), contentColor = Color.White)
                ) { Text("حذف", fontWeight = FontWeight.Black) }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("إلغاء") } },
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LocalSurfaceAlpha.current)
        )
    }
}

@Composable
private fun CollectionShortcutRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f), RoundedCornerShape(18.dp))
            .clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LocalSurfaceAlpha.current * (0.9f))),
        shape = RoundedCornerShape(18.dp)
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(34.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(11.dp)).background(accentBrush()),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(19.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 16.sp, fontWeight = FontWeight.Black, color = Color.White)
                Text(subtitle, fontSize = 12.sp, color = Color.White.copy(alpha = 0.55f), fontWeight = FontWeight.Bold)
            }
            Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun PlaylistCard(
    playlist: Playlist,
    firstTrack: MusicTrack?,
    totalSec: Int,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val thumb by produceState<Bitmap?>(initialValue = null, firstTrack?.id) {
        value = firstTrack?.let { withContext(Dispatchers.IO) { MusicLibrary.thumbnail(context, it, 144) } }
    }
    Card(
        modifier = Modifier.fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f), RoundedCornerShape(18.dp))
            .clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LocalSurfaceAlpha.current * (0.9f))),
        shape = RoundedCornerShape(18.dp)
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (thumb != null) {
                Image(
                    thumb!!.asImageBitmap(), contentDescription = "غلاف القائمة",
                    modifier = Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)),
                    contentScale = ContentScale.Crop
                )
            } else {
                Box(
                    Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)).background(accentBrush()),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.MusicNote, contentDescription = null, tint = Color.White)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    playlist.name, fontSize = 17.sp, fontWeight = FontWeight.Black,
                    color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${playlist.trackIds.size} أغنية" +
                        if (totalSec > 0) " · ${formatTotal(totalSec)}" else "",
                    fontSize = 13.sp, color = Color.White.copy(alpha = 0.55f), fontWeight = FontWeight.Bold
                )
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = "حذف القائمة", tint = Color(0xFFFF8A80))
            }
        }
    }
}

private fun formatTotal(totalSec: Int): String {
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    return if (h > 0) "$h س $m د" else "$m دقيقة"
}

// ===========================================================================
// تفاصيل قائمة تشغيل
// ===========================================================================

@Composable
fun PlaylistDetailScreen(
    vm: PlayerViewModel,
    playlistId: String,
    onBack: () -> Unit,
    onGoNowPlaying: () -> Unit
) {
    val state by vm.uiState.collectAsState()
    val playlist = state.playlists.firstOrNull { it.id == playlistId }
    val tracks = playlist?.let { vm.playlistTracks(it) } ?: emptyList()

    TrackListScaffold(
        title = playlist?.name ?: "قائمة التشغيل",
        subtitle = if (playlist != null) {
            "${tracks.size} أغنية" +
                if (tracks.isNotEmpty()) " · ${formatTotal(tracks.sumOf { it.durationSec })}" else ""
        } else "",
        tracks = tracks,
        emptyText = "القائمة فاضية — ضيف أغاني من المكتبة بقائمة أي أغنية.",
        onBack = onBack,
        onPlayAll = {
            val first = tracks.firstOrNull()
            if (first != null) {
                vm.playQueue(tracks, first)
                onGoNowPlaying()
            }
        },
        onTrackClick = { track ->
            vm.playTrack(track, tracks)
            onGoNowPlaying()
        },
        trailingFor = { track ->
            IconButton(onClick = { vm.removeTrackFromPlaylist(playlistId, track.id) }) {
                Icon(Icons.Filled.Delete, contentDescription = "إزالة من القائمة", tint = Color(0xFFFF8A80))
            }
        },
        playsOf = { track -> state.playCounts[track.id] ?: 0 }
    )
}

// ===========================================================================
// المجموعات الذكية (مفضلة / أخيرة / الأكثر استماعًا)
// ===========================================================================

@Composable
fun CollectionScreen(
    vm: PlayerViewModel,
    kind: String,
    onBack: () -> Unit,
    onGoNowPlaying: () -> Unit
) {
    val state by vm.uiState.collectAsState()
    val (title, subtitle, tracks) = when (kind) {
        "favorites" -> Triple(
            "المفضلة",
            "الأغاني اللي قلبت عليها من المشغّل أو المكتبة",
            vm.favoritesResolved()
        )
        "recents" -> Triple(
            "سُمعت قريبًا",
            "آخر ما شغّلته — جاهز يكمّل من حيث وقفت",
            vm.recentsResolved()
        )
        else -> Triple(
            "الأكثر استماعًا",
            "حسب عدّاد التشغيل على جهازك",
            vm.mostPlayedResolved(30)
        )
    }

    TrackListScaffold(
        title = title,
        subtitle = subtitle,
        tracks = tracks,
        emptyText = "لسه مفيش حاجة هنا — شغّل أغاني من المكتبة وهتظهر هنا على طول.",
        onBack = onBack,
        onPlayAll = {
            val first = tracks.firstOrNull()
            if (first != null) {
                vm.playQueue(tracks, first)
                onGoNowPlaying()
            }
        },
        onTrackClick = { track ->
            vm.playTrack(track, tracks)
            onGoNowPlaying()
        },
        trailingFor = { track ->
            if (kind == "favorites") {
                IconButton(onClick = { vm.toggleFavorite(track.id) }) {
                    Icon(Icons.Filled.Delete, contentDescription = "إزالة من المفضلة", tint = Color(0xFFFF8A80))
                }
            }
        },
        playsOf = { track -> state.playCounts[track.id] ?: 0 }
    )
}

// ===========================================================================
// هيكل قائمة أغاني مشترك
// ===========================================================================

@Composable
private fun TrackListScaffold(
    title: String,
    subtitle: String,
    tracks: List<MusicTrack>,
    emptyText: String,
    onBack: () -> Unit,
    onPlayAll: () -> Unit,
    onTrackClick: (MusicTrack) -> Unit,
    trailingFor: @Composable (MusicTrack) -> Unit,
    playsOf: (MusicTrack) -> Int
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع", tint = MaterialTheme.colorScheme.tertiary)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    title, fontSize = 22.sp, fontWeight = FontWeight.Black,
                    color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotBlank()) {
                    Text(subtitle, fontSize = 13.sp, color = Color.White.copy(alpha = 0.55f), fontWeight = FontWeight.Bold)
                }
            }
            if (tracks.isNotEmpty()) {
                Button(
                    onClick = onPlayAll,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("شغّل الكل", fontWeight = FontWeight.Black)
                }
            }
        }
        Spacer(Modifier.height(14.dp))

        if (tracks.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LocalSurfaceAlpha.current)),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(
                    Modifier.padding(24.dp).fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Filled.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(40.dp))
                    Spacer(Modifier.height(8.dp))
                    Text(
                        emptyText, fontSize = 14.sp, color = Color.White.copy(alpha = 0.65f),
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(9.dp),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                items(tracks, key = { it.id }) { track ->
                    SimpleTrackRow(
                        track = track,
                        plays = playsOf(track),
                        onClick = { onTrackClick(track) },
                        trailing = { trailingFor(track) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SimpleTrackRow(
    track: MusicTrack,
    plays: Int,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit
) {
    val context = LocalContext.current
    val thumb by produceState<Bitmap?>(initialValue = null, track.id) {
        value = withContext(Dispatchers.IO) { MusicLibrary.thumbnail(context, track, 144) }
    }
    Card(
        modifier = Modifier.fillMaxWidth().clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LocalSurfaceAlpha.current * (0.85f))),
        shape = RoundedCornerShape(18.dp)
    ) {
        Row(Modifier.padding(11.dp), verticalAlignment = Alignment.CenterVertically) {
            if (thumb != null) {
                Image(
                    thumb!!.asImageBitmap(), contentDescription = "غلاف",
                    modifier = Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)),
                    contentScale = ContentScale.Crop
                )
            } else {
                Box(
                    Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.background),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                }
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    track.title, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                    color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    buildString {
                        append(track.artist)
                        append(" · ")
                        append(SongRepository.formatDuration(track.durationSec))
                        if (plays > 0) append(" · $plays تشغيل")
                    },
                    fontSize = 12.sp, color = Color.White.copy(alpha = 0.55f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            trailing()
        }
    }
}
