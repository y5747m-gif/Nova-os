package com.safa.app.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.graphicsLayer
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

/** بطاقة «أغنية اليوم»: غلاف ممتد + تدرّج + زر تشغيل مموّج. */
@Composable
fun HeroSongCard(
    track: MusicTrack,
    plays: Int,
    onPlay: () -> Unit,
    onOpenSafa: () -> Unit
) {
    val context = LocalContext.current
    val surfaceAlpha = LocalSurfaceAlpha.current
    val art by produceState<Bitmap?>(initialValue = null, track.id) {
        value = withContext(Dispatchers.IO) { MusicLibrary.thumbnail(context, track, 640) }
    }
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, label = "heroScale")

    Box(
        Modifier.fillMaxWidth().height(168.dp)
            .graphicsLayer(scaleX = scale, scaleY = scale)
            .clip(RoundedCornerShape(26.dp))
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), RoundedCornerShape(26.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = surfaceAlpha * 0.9f))
            .clickable { pressed = !pressed; onPlay() }
    ) {
        if (art != null) {
            Image(art!!.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }

        // تدرّج عضوي: بنفسجي غامق من الطرف للسطح، شفاف من النص
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(
                    listOf(
                        MaterialTheme.colorScheme.background.copy(alpha = 0.92f),
                        MaterialTheme.colorScheme.background.copy(alpha = 0.55f),
                        Color.Transparent
                    )
                )
            )
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.35f))
                )
            )
        )

        Column(
            Modifier.align(Alignment.CenterStart).padding(start = 18.dp, end = 16.dp, top = 14.dp, bottom = 12.dp)
        ) {
            Text(
                "أغنية اليوم", fontSize = 12.sp, fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.tertiary
            )
            Spacer(Modifier.height(3.dp))
            Text(
                track.title, fontSize = 21.sp, fontWeight = FontWeight.Black,
                color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                buildString {
                    append(track.artist)
                    if (plays > 0) append(" · $plays تشغيل")
                },
                fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                color = Color.White.copy(alpha = 0.75f),
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(46.dp).clip(androidx.compose.foundation.shape.CircleShape)
                        .background(accentBrush())
                        .clickable { pressed = !pressed; onPlay() },
                    contentAlignment = Alignment.Center
                ) {
                    SafaGlyph(SafaIconKind.Play, Modifier.size(28.dp), tint = Color.White)
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    "تشغيل", fontSize = 15.sp, fontWeight = FontWeight.Black, color = Color.White
                )
                Spacer(Modifier.width(14.dp))
                MiniWaveBars(playing = true, modifier = Modifier.height(20.dp))
                Spacer(Modifier.width(12.dp))
                // اختصار فصل بصَفا — بيفتح شاشة تجهيز الفصل للأغنية دي
                Row(
                    Modifier.clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = surfaceAlpha * 0.85f))
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), RoundedCornerShape(50))
                        .clickable { onOpenSafa() }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SafaGlyph(SafaIconKind.Mic, Modifier.size(17.dp), tint = MaterialTheme.colorScheme.tertiary)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "صَفا", fontSize = 14.sp, fontWeight = FontWeight.Black,
                        color = Color.White
                    )
                }
            }
        }
    }
}

/** شرطات صوتية مصغّرة متحركة (بطاقة الأغنية البطولية). */
@Composable
private fun MiniWaveBars(playing: Boolean, modifier: Modifier = Modifier) {
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(playing) {
        while (playing) {
            kotlinx.coroutines.delay(130)
            tick++
        }
    }
    val heights = listOf(0.5f, 0.85f, 1f, 0.7f, 0.4f)
    val brushTop = MaterialTheme.colorScheme.tertiary
    val brushBottom = MaterialTheme.colorScheme.primary
    Canvas(modifier.width(52.dp)) {
        val w = size.width
        val h = size.height
        val brush = Brush.verticalGradient(listOf(brushTop, brushBottom))
        val barW = w * 0.11f
        heights.forEachIndexed { i, base ->
            val phase = if (playing) kotlin.math.sin((tick + i * 2) * 0.7).toFloat() else 0f
            val frac = (base * (0.75f + 0.25f * phase)).coerceIn(0.15f, 1f)
            val bh = h * frac
            val cx = w * (0.12f + i * 0.19f)
            val x = cx - barW / 2
            drawRoundRect(
                brush = brush,
                topLeft = androidx.compose.ui.geometry.Offset(x, (h - bh) / 2f),
                size = androidx.compose.ui.geometry.Size(barW, bh),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(barW / 2, barW / 2)
            )
        }
    }
}
