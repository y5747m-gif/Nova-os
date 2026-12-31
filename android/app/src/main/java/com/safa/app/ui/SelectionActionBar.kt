package com.safa.app.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.clip
import com.safa.app.data.MusicTrack
import com.safa.app.data.TrackDeleter
import com.safa.app.data.Playlist

/**
 * شريط الإجراءات السفلي لما يكون فيه أغاني محددة (ضغطة مطوّلة).
 * بيحل محل شريط المشغّل وشريط التنقل لحد ما التحديد يخلص.
 */
@Composable
fun SelectionActionBar(vm: PlayerViewModel) {
    val context = LocalContext.current
    val state by vm.uiState.collectAsState()
    val selected = state.selectedIds
    if (selected.isEmpty()) return

    val count = selected.size
    val allSelected = state.selectionScope.isNotEmpty() && selected.containsAll(state.selectionScope)
    val allFav = vm.selectedTracks().let { list -> list.isNotEmpty() && list.all { vm.isFavorite(it.id) } }

    var showPlaylistPicker by remember { mutableStateOf(false) }
    var showCreatePlaylist by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    BackHandler { vm.clearSelection() }

    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()

    // نافذة النظام اللي بتأكد الحذف (Android 10+)
    val deleteLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) {
        val removed = vm.finishDeleteSelected()
        toast(
            if (removed > 0) "اتحذف $removed أغنية من الجهاز"
            else "ملتحذفتش أي أغنية"
        )
    }

    // إذن التخزين لأندرويد 8–9
    var retryDeleteAfterPermission by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && retryDeleteAfterPermission) {
            runDelete(vm, { req -> deleteLauncher.launch(req) }, { msg -> toast(msg) })
        } else if (!granted) {
            toast("محتاج إذن التخزين عشان أقدر أحذف الملف")
        }
        retryDeleteAfterPermission = false
    }

    fun requestDelete() {
        val outcome = vm.beginDeleteSelected()
        when (outcome) {
            is TrackDeleter.Outcome.Confirm -> deleteLauncher.launch(
                IntentSenderRequest.Builder(outcome.sender).build()
            )
            is TrackDeleter.Outcome.Removed -> toast(
                if (outcome.ids.isNotEmpty()) "اتحذف ${outcome.ids.size} أغنية من الجهاز"
                else "ملتحذفتش أي أغنية"
            )
            TrackDeleter.Outcome.NeedsPermission -> {
                retryDeleteAfterPermission = true
                permissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }
    }

    Column(
        Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface.copy(alpha = LocalSurfaceAlpha.current))
            .navigationBarsPadding()
            .padding(top = 8.dp, bottom = 10.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(34.dp).clip(RoundedCornerShape(10.dp))
                    .clickable { vm.clearSelection() },
                contentAlignment = Alignment.Center
            ) {
                SafaGlyph(SafaIconKind.Close, Modifier.size(20.dp), tint = Color.White)
            }
            Spacer(Modifier.width(8.dp))
            Text(
                "$count محددة", fontSize = 16.sp, fontWeight = FontWeight.Black,
                color = Color.White, modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(8.dp))

        LazyRow(
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val actions = buildList {
                add(SelectionAction("الكل", SafaIconKind.Check, selectable = !allSelected) { vm.selectAllInScope() })
                add(SelectionAction(if (allFav) "إزالة المفضلة" else "مفضلة", SafaIconKind.Favorite) { vm.favoriteSelected() })
                add(SelectionAction("لقائمة تشغيل", SafaIconKind.Add) { showPlaylistPicker = true })
                add(SelectionAction("تشغيل التالي", SafaIconKind.Next) {
                    vm.queueSelected(playNext = true)
                    toast("هتشتغل بعد الأغنية الحالية")
                })
                add(SelectionAction("لطابور الانتظار", SafaIconKind.Queue) {
                    vm.queueSelected(playNext = false)
                    toast("اتضافت للطابور")
                })
                add(SelectionAction("مشاركة", SafaIconKind.Share) {
                    shareTracks(context, vm.selectedTracks())
                })
                add(SelectionAction("حذف من الجهاز", SafaIconKind.Delete, danger = true) { showDeleteConfirm = true })
            }
            items(actions) { action ->
                SelectionChip(action)
            }
        }
    }

    if (showPlaylistPicker) {
        PlaylistPickerDialog(
            playlists = state.playlists,
            count = count,
            onPick = { pl: Playlist ->
                vm.addSelectedToPlaylist(pl.id)
                showPlaylistPicker = false
                toast("اتضافت $count أغنية لـ«${pl.name}»")
            },
            onCreateNew = {
                showPlaylistPicker = false
                showCreatePlaylist = true
            },
            onDismiss = { showPlaylistPicker = false }
        )
    }

    if (showCreatePlaylist) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreatePlaylist = false },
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
                        if (name.isNotBlank()) {
                            vm.createPlaylistWithSelected(name)
                            toast("اتعملت القائمة وضيفت فيها $count أغنية")
                        }
                        showCreatePlaylist = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) { Text("إنشاء وإضافة", fontWeight = FontWeight.Black) }
            },
            dismissButton = { TextButton(onClick = { showCreatePlaylist = false }) { Text("إلغاء") } },
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LocalSurfaceAlpha.current)
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("حذف $count أغنية من الجهاز؟", fontWeight = FontWeight.Black) },
            text = {
                Text(
                    "الملفات دي هتتمسح من تليفونك نهائياً، ومش هتتفتح تاني في التطبيق.",
                    fontSize = 14.sp, color = Color.White.copy(alpha = 0.75f)
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        requestDelete()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFD32F2F), contentColor = Color.White
                    )
                ) { Text("حذف", fontWeight = FontWeight.Black) }
            },
            dismissButton = { TextButton(onClick = { showDeleteConfirm = false }) { Text("إلغاء") } },
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LocalSurfaceAlpha.current)
        )
    }
}

private class SelectionAction(
    val label: String,
    val icon: SafaIconKind,
    val danger: Boolean = false,
    val selectable: Boolean = true,
    val onClick: () -> Unit
)

@Composable
private fun SelectionChip(action: SelectionAction) {
    val tint = if (action.danger) Color(0xFFFF8A80) else MaterialTheme.colorScheme.tertiary
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier.width(78.dp).clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LocalSurfaceAlpha.current * 0.85f))
            .border(1.dp, tint.copy(alpha = 0.35f), shape)
            .clickable(enabled = action.selectable) { action.onClick() }
            .padding(vertical = 10.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        SafaGlyph(action.icon, Modifier.size(22.dp), tint = tint)
        Spacer(Modifier.height(4.dp))
        Text(
            action.label, fontSize = 11.sp, fontWeight = FontWeight.Bold,
            color = Color.White.copy(alpha = if (action.selectable) 0.9f else 0.4f),
            maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}

@Composable
private fun PlaylistPickerDialog(
    playlists: List<Playlist>,
    count: Int,
    onPick: (Playlist) -> Unit,
    onCreateNew: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("إضافة $count أغنية لقائمة تشغيل", fontWeight = FontWeight.Black) },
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
                                .clickable { onPick(pl) }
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
                TextButton(onClick = onCreateNew) {
                    SafaGlyph(SafaIconKind.Add, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.tertiary)
                    Spacer(Modifier.width(6.dp))
                    Text("قائمة جديدة بالأغاني دي", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.tertiary)
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("إغلاق") } },
        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LocalSurfaceAlpha.current)
    )
}

private fun runDelete(vm: PlayerViewModel, launch: (IntentSenderRequest) -> Unit, toast: (String) -> Unit) {
    when (val outcome = vm.beginDeleteSelected()) {
        is TrackDeleter.Outcome.Confirm -> launch(IntentSenderRequest.Builder(outcome.sender).build())
        is TrackDeleter.Outcome.Removed -> toast(
            if (outcome.ids.isNotEmpty()) "اتحذف ${outcome.ids.size} أغنية من الجهاز"
            else "ملتحذفتش أي أغنية"
        )
        TrackDeleter.Outcome.NeedsPermission -> toast("محتاج إذن التخزين عشان أقدر أحذف الملف")
    }
}

/** مشاركة أكتر من أغنية في خطوة واحدة. */
fun shareTracks(context: Context, tracks: List<MusicTrack>) {
    if (tracks.isEmpty()) return
    try {
        val uris = ArrayList<Uri>(tracks.map { it.uri })
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "audio/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "شارك ${tracks.size} أغنية"))
    } catch (_: Exception) {
        // لا يوجد تطبيق مشاركة
    }
}
