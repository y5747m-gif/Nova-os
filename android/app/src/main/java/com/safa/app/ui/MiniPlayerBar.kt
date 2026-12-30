package com.safa.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.safa.app.data.MusicLibrary
import com.safa.app.data.MusicTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * المشغّل المصغّر — شريط زجاجي عائم فوق شريط التنقل:
 * غلاف + عنوان + شريط تقدّم رفيع + تحكم (سابق/تشغيل/التالي).
 * الضغط على الشريط يفتح شاشة «يُشغَّل الآن».
 */
@Composable
fun MiniPlayerBar(
    playerVm: PlayerViewModel,
    track: MusicTrack,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    onOpen: () -> Unit
) {
    val context = LocalContext.current
    val surfaceAlpha = LocalSurfaceAlpha.current
    val engine = playerVm.engine

    val thumb by produceState<Bitmap?>(initialValue = null, key1 = track.id) {
        value = withContext(Dispatchers.IO) { MusicLibrary.thumbnail(context, track, 144) }
    }

    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = surfaceAlpha * 0.92f))
                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), RoundedCornerShape(22.dp))
                .clickable { onOpen() }
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (thumb != null) {
                Image(
                    bitmap = thumb!!.asImageBitmap(), contentDescription = "غلاف",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(46.dp).clip(RoundedCornerShape(12.dp))
                )
            } else {
                Box(
                    Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)).background(accentBrush()),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.MusicNote, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                }
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    track.title, fontSize = 14.5.sp, fontWeight = FontWeight.Bold,
                    color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    track.artist, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.55f), maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = { engine.previous() }) {
                Icon(Icons.Filled.SkipPrevious, contentDescription = "السابقة", tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(26.dp))
            }
            Box(
                Modifier.size(42.dp).clip(CircleShape).background(accentBrush())
                    .clickable { engine.togglePlayPause() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (isPlaying) "إيقاف مؤقت" else "تشغيل",
                    tint = Color.White, modifier = Modifier.size(24.dp)
                )
            }
            IconButton(onClick = { engine.next() }) {
                Icon(Icons.Filled.SkipNext, contentDescription = "التالية", tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(26.dp))
            }
        }

        // شريط تقدّم رفيع مموّج تحت الشريط
        Spacer(Modifier.height(4.dp))
        val fraction = if (durationMs > 0) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(3.dp)
                .clip(RoundedCornerShape(50)),
            color = MaterialTheme.colorScheme.primary,
            trackColor = Color.White.copy(alpha = 0.18f)
        )
    }
}
