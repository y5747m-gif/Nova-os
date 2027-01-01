package com.safa.app.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.safa.app.data.Lyrics
import com.safa.app.data.MusicLibrary
import com.safa.app.data.MusicTrack
import com.safa.app.data.SongRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)

/**
 * شاشة «يُشغَّل الآن» — قلب Sound ASO:
 * خلفية المستخدم/المموّهة، غلاف نابض، فيجوالايزر حي، إيماءات سحب
 * (يمين/يسار = تنقّل، فوق/تحت = مستوى الصوت)، كلمات متزامنة،
 * وحدة تحكم صوت، طابور، مؤقّت نوم، سرعة، مشاركة، ومراقبة مخرج الصوت.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalAnimationApi::class)
@Composable
fun NowPlayingScreen(
    vm: PlayerViewModel,
    onGoLibrary: () -> Unit,
    onOpenStudio: () -> Unit = {}
) {
    val context = LocalContext.current
    val engineState by vm.playerState.collectAsState()
    val uiState by vm.uiState.collectAsState()

    // إظهار أي خطأ تشغيل بدل الصمت
    LaunchedEffect(engineState.errorMessage) {
        engineState.errorMessage?.let { msg ->
            android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()
        }
    }
    val engine = vm.engine

    val track = vm.trackById(engineState.currentTrackId)

    var showEq by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var showWallpaper by remember { mutableStateOf(false) }
    var showOutput by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    var showLyrics by remember { mutableStateOf(false) }
    var showLyricsAdd by remember { mutableStateOf(false) }
    var lrcDraft by remember { mutableStateOf("") }
    var menuOpen by remember { mutableStateOf(false) }

    // الفيجوالايزر يشتغل بس وشاشة المشغّل ظاهرة (توفير بطارية)
    DisposableEffect(Unit) {
        engine.setVisualizerActive(true)
        onDispose { engine.setVisualizerActive(false) }
    }

    // إبقاء الشاشة مضيئة أثناء التشغيل (اختيار من الإعدادات — افتراضياً مطفي)
    DisposableEffect(uiState.keepScreenOn, engineState.isPlaying) {
        val window = (context as? android.app.Activity)?.window
        if (uiState.keepScreenOn && engineState.isPlaying) {
            window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    Box(Modifier.fillMaxSize()) {
        // الخلفية موحدة للتطبيق كله دلوقتي (AppWallpaperLayer في MainActivity)

        if (track == null) {
            Column(
                Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                SafaGlyph(SafaIconKind.MusicNote, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.tertiary)
                Spacer(Modifier.height(16.dp))
                Text(
                    "لسه ما اختارتش أغنية", fontSize = 22.sp, fontWeight = FontWeight.Black,
                    color = Color.White, textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "روح المكتبة واختار أي أغنية — هتشتغل هنا على طول، بالخلفية والغلاف اللي يعجبوك.",
                    fontSize = 15.sp, color = Color.White.copy(alpha = 0.65f), textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = onGoLibrary,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
                ) {
                    Text("روح المكتبة", fontWeight = FontWeight.Black, fontSize = 16.sp)
                }
            }
            return@Box
        }

        val isPlaying = engineState.isPlaying
        val isFav = uiState.favorites.contains(track.id)
        val favScale by animateFloatAsState(
            targetValue = if (isFav) 1.18f else 1f,
            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
            label = "fav"
        )

        // الكلمات (تتحمّل من المحفوظ أو ملف .lrc مجاور)
        val lyricsLines by produceState(
            initialValue = emptyList(),
            key1 = track.id,
            key2 = uiState.lyricsVersion
        ) {
            value = withContext(Dispatchers.IO) { Lyrics.loadForTrack(context, track) }
        }
        val currentLineIdx = remember(lyricsLines, engineState.positionMs) {
            Lyrics.indexAt(lyricsLines, engineState.positionMs)
        }
        val lyricsListState = rememberLazyListState()
        LaunchedEffect(currentLineIdx) {
            if (currentLineIdx >= 0) {
                lyricsListState.animateScrollToItem(currentLineIdx.coerceAtLeast(0))
            }
        }

        Column(
            Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // الشريط العلوي
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(40.dp).clip(androidx.compose.foundation.shape.CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LocalSurfaceAlpha.current * 0.8f))
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f), androidx.compose.foundation.shape.CircleShape)
                        .clickable { onGoLibrary() },
                    contentAlignment = Alignment.Center
                ) {
                    SafaGlyph(SafaIconKind.Back, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.tertiary)
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    "يُشغَّل الآن", fontSize = 17.sp, fontWeight = FontWeight.Black,
                    color = Color.White, modifier = Modifier.weight(1f), textAlign = TextAlign.Center
                )
                Spacer(Modifier.width(8.dp))
                Box {
                    Box(
                        Modifier.size(40.dp).clip(androidx.compose.foundation.shape.CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LocalSurfaceAlpha.current * 0.8f))
                            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f), androidx.compose.foundation.shape.CircleShape)
                            .clickable { menuOpen = true },
                        contentAlignment = Alignment.Center
                    ) {
                        SafaGlyph(SafaIconKind.More, Modifier.size(20.dp), tint = Color.White)
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        if (track.id > 0) {
                            DropdownMenuItem(
                                text = { Text(if (track.id in uiState.hiddenIds) "إظهار الأغنية في المكتبة" else "إخفاء الأغنية من المكتبة") },
                                onClick = { menuOpen = false; vm.toggleHidden(track.id) }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("مخرج الصوت: سماعة أم مكبّر؟") },
                            onClick = { menuOpen = false; showOutput = true }
                        )
                        DropdownMenuItem(
                            text = { Text("شغّل أغاني زي دي (راديو)") },
                            onClick = { menuOpen = false; vm.playSimilar(track) }
                        )
                        DropdownMenuItem(
                            text = { Text("اعمل ريمكس بالأغنية دي") },
                            onClick = {
                                menuOpen = false
                                vm.startRemixWith(track)
                                onOpenStudio()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("المظهر والخلفية") },
                            onClick = { menuOpen = false; showWallpaper = true }
                        )
                        DropdownMenuItem(
                            text = { Text("إضافة كلمات (LRC)") },
                            onClick = {
                                menuOpen = false
                                lrcDraft = ""
                                showLyricsAdd = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("مشاركة الأغنية الأصلية") },
                            onClick = { menuOpen = false; shareTrack(context, track) }
                        )
                    }
                }
            }

            // الغلاف أو الكلمات — بأنيميشن انتقال عند تغيّر الأغنية
            Box(
                Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = track.id,
                    transitionSpec = {
                        (slideInHorizontally { it / 3 } + fadeIn()) togetherWith
                            (slideOutHorizontally { -it / 3 } + fadeOut())
                    },
                    label = "trackChange"
                ) { _ ->
                    if (showLyrics) {
                        LyricsView(
                            lines = lyricsLines,
                            currentIndex = currentLineIdx,
                            listState = lyricsListState,
                            onAddLyrics = { lrcDraft = ""; showLyricsAdd = true }
                        )
                    } else {
                        ArtworkWithGestures(
                            track = track,
                            playing = isPlaying,
                            engine = engine
                        )
                    }
                }
            }

            // الفيجوالايزر الحي
            VisualizerBars(engine = engine, playing = isPlaying)
            Spacer(Modifier.height(10.dp))

            // العنوان والمطرب والمفضلة
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text(
                    track.title, fontSize = 23.sp, fontWeight = FontWeight.Black,
                    color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    track.artist, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.toggleFavorite(track.id) }) {
                    if (isFav) {
                        SafaGlyph(SafaIconKind.Favorite, Modifier.size(26.dp * favScale), tint = MaterialTheme.colorScheme.primary)
                    } else {
                        SafaGlyph(SafaIconKind.FavoriteBorder, Modifier.size(26.dp), tint = Color.White.copy(alpha = 0.8f))
                    }
                }
                Text(
                    if (uiState.playCounts[track.id] != null) "اتسمعت ${uiState.playCounts[track.id]} مرة" else "اسمعها أول مرة دلوقتي",
                    fontSize = 13.sp, color = Color.White.copy(alpha = 0.55f), fontWeight = FontWeight.Bold
                )
            }

            // شريط التقدم
            val duration = engineState.durationMs
            val position = engineState.positionMs
            Slider(
                value = if (duration > 0) (position.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f,
                onValueChange = { ratio -> engine.seekTo((ratio * duration).toLong()) },
                modifier = Modifier.fillMaxWidth(),
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    inactiveTrackColor = Color.White.copy(alpha = 0.2f)
                )
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    SongRepository.formatDuration((position / 1000).toInt()),
                    fontSize = 13.sp, color = Color.White.copy(alpha = 0.7f), fontWeight = FontWeight.Bold
                )
                Text(
                    "-${SongRepository.formatDuration(((duration - position).coerceAtLeast(0) / 1000).toInt())}",
                    fontSize = 13.sp, color = Color.White.copy(alpha = 0.7f), fontWeight = FontWeight.Bold
                )
                Text(
                    SongRepository.formatDuration((duration / 1000).toInt()),
                    fontSize = 13.sp, color = Color.White.copy(alpha = 0.7f), fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.height(8.dp))

            // أزرار التحكم الرئيسية
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { engine.setShuffle(!engineState.shuffle) }) {
                    SafaGlyph(SafaIconKind.Shuffle, Modifier.size(26.dp), tint = if (engineState.shuffle) MaterialTheme.colorScheme.tertiary else Color.White.copy(alpha = 0.6f))
                }
                IconButton(onClick = { engine.previous() }) {
                    SafaGlyph(SafaIconKind.Previous, Modifier.size(34.dp), tint = Color.White)
                }
                Box(
                    Modifier.size(74.dp).shadow(16.dp, CircleShape).clip(CircleShape)
                        .background(accentBrush())
                        .clickable { engine.togglePlayPause() },
                    contentAlignment = Alignment.Center
                ) {
                    SafaGlyph(if (isPlaying) SafaIconKind.Pause else SafaIconKind.Play, Modifier.size(42.dp), tint = Color.White)
                }
                IconButton(onClick = { engine.next() }) {
                    SafaGlyph(SafaIconKind.Next, Modifier.size(34.dp), tint = Color.White)
                }
                IconButton(onClick = { engine.cycleRepeat() }) {
                    val mode = engineState.repeatMode
                    SafaGlyph(SafaIconKind.Repeat, Modifier.size(26.dp), tint = if (mode != Player.REPEAT_MODE_OFF) MaterialTheme.colorScheme.tertiary else Color.White.copy(alpha = 0.6f))
                }
            }
            Spacer(Modifier.height(10.dp))

            // صف الإجراءات الثانوي
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ActionItem(
                    kind = SafaIconKind.Mic,
                    label = "كلمات",
                    active = showLyrics,
                    onClick = { showLyrics = !showLyrics }
                )
                ActionItem(
                    kind = SafaIconKind.Eq,
                    label = "الصوت",
                    active = uiState.eq.enabled && uiState.eq.preset != "flat",
                    onClick = { showEq = true }
                )
                ActionItem(
                    kind = SafaIconKind.Queue,
                    label = "القائمة",
                    active = false,
                    onClick = { showQueue = true }
                )
                ActionItem(
                    kind = SafaIconKind.Moon,
                    label = if (engineState.sleepRemainingMs > 0)
                        formatSleep(engineState.sleepRemainingMs) else "نوم",
                    active = engineState.sleepRemainingMs > 0,
                    onClick = { showSleep = true }
                )
                ActionItem(
                    kind = SafaIconKind.Remix,
                    label = "ريمكس",
                    active = false,
                    onClick = {
                        vm.startRemixWith(track)
                        onOpenStudio()
                    }
                )
                // السرعة
                Box(
                    Modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LocalSurfaceAlpha.current * (0.7f)))
                        .clickable { cycleSpeed(engine, engineState.speed) }
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Text(
                        speedLabel(engineState.speed), fontSize = 13.sp,
                        fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.tertiary
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "اسحب على الغلاف يمين/يسار للتنقل بين الأغاني • فوق/تحت لرفع وتنزيل الصوت",
                fontSize = 11.sp, color = Color.White.copy(alpha = 0.45f), textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(10.dp))
        }
    }

    // ---------------- النوافذ السفلية ----------------
    if (showEq) {
        ModalBottomSheet(
            onDismissRequest = { showEq = false },
            containerColor = MaterialTheme.colorScheme.surface,
            sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            EqualizerContent(vm)
        }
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

    if (showOutput) {
        ModalBottomSheet(
            onDismissRequest = { showOutput = false },
            containerColor = MaterialTheme.colorScheme.surface,
            sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) { AudioOutputContent() }
    }

    if (showQueue) {
        ModalBottomSheet(
            onDismissRequest = { showQueue = false },
            containerColor = MaterialTheme.colorScheme.surface,
            sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            QueueSheet(
                vm = vm,
                currentTrackId = engineState.currentTrackId,
                onPlay = { id -> engine.playAt(id); showQueue = false }
            )
        }
    }

    if (showSleep) {
        SleepTimerDialog(
            activeRemainingMs = engineState.sleepRemainingMs,
            afterTrackActive = engineState.sleepAfterTrack,
            onPick = { minutes -> vm.startSleepTimer(minutes); showSleep = false },
            onPickAfterTrack = { engine.sleepAfterCurrentTrack(); showSleep = false },
            onCancelTimer = { vm.cancelSleepTimer(); showSleep = false },
            onDismiss = { showSleep = false }
        )
    }

    if (showLyricsAdd) {
        AlertDialog(
            onDismissRequest = { showLyricsAdd = false },
            title = { Text("إضافة كلمات الأغنية", fontWeight = FontWeight.Black) },
            text = {
                Column {
                    Text(
                        "الصق كلمات بصيغة LRC — كل سطر بيبدأ بوقته زي [00:12.50] نص السطر.\nمثال:\n[00:00.00] مطلع الأغنية\n[00:05.25] السطر اللي بعده",
                        fontSize = 13.sp, color = Color.White.copy(alpha = 0.65f)
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = lrcDraft,
                        onValueChange = { lrcDraft = it },
                        modifier = Modifier.fillMaxWidth().height(180.dp),
                        placeholder = { Text("[00:00.00] اكتب أو الصق الكلمات هنا…") }
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        track?.id?.let { vm.saveLyrics(it, lrcDraft) }
                        showLyricsAdd = false
                        showLyrics = true
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
                ) { Text("حفظ الكلمات", fontWeight = FontWeight.Black) }
            },
            dismissButton = { TextButton(onClick = { showLyricsAdd = false }) { Text("إلغاء") } },
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LocalSurfaceAlpha.current)
        )
    }
}

@Composable
private fun ActionItem(
    kind: SafaIconKind,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable { onClick() }.padding(horizontal = 4.dp, vertical = 2.dp)
    ) {
        GlassGlyphTile(kind = kind, tileSize = 44.dp, glyphSize = 22.dp)
        Spacer(Modifier.height(4.dp))
        Text(
            label, fontSize = 11.sp, fontWeight = FontWeight.Bold,
            color = if (active) MaterialTheme.colorScheme.tertiary else Color.White.copy(alpha = 0.6f)
        )
    }
}

/** غلاف الأغنية مع إيماءات السحب (تنقّل + مستوى صوت) ونبض خفيف أثناء التشغيل. */
@Composable
private fun ArtworkWithGestures(track: MusicTrack, playing: Boolean, engine: PlayerEngine) {
    val context = LocalContext.current
    val art by produceState<Bitmap?>(initialValue = null, track.id) {
        value = withContext(Dispatchers.IO) { MusicLibrary.thumbnail(context, track, 480) }
    }

    var volPercent by remember { mutableIntStateOf(engine.systemVolumePercent()) }
    var showVolHud by remember { mutableStateOf(false) }
    LaunchedEffect(showVolHud) {
        if (showVolHud) {
            delay(900)
            showVolHud = false
        }
    }

    val scale by animateFloatAsState(
        targetValue = if (playing) 1.045f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "artworkPulse"
    )

    Box(
        Modifier.size(272.dp).clip(RoundedCornerShape(28.dp))
            .border(1.5.dp, if (playing) MaterialTheme.colorScheme.primary.copy(alpha = 0.75f) else Color.White.copy(alpha = 0.18f), RoundedCornerShape(28.dp))
            .shadow(if (playing) 18.dp else 6.dp, RoundedCornerShape(28.dp))
            .pointerInput(track.id) {
                var totalX = 0f
                var volAccum = 0f
                detectDragGestures(
                    onDragStart = { totalX = 0f; volAccum = 0f },
                    onDragEnd = {
                        when {
                            totalX < -130f -> engine.next()
                            totalX > 130f -> engine.previous()
                        }
                        showVolHud = false
                    },
                    onDragCancel = { showVolHud = false },
                    onDrag = { change, amount ->
                        change.consume()
                        totalX += amount.x
                        volAccum += -amount.y
                        if (volAccum > 30f) {
                            volPercent = engine.setSystemVolumePercent(volPercent + 5)
                            showVolHud = true
                            volAccum = 0f
                        } else if (volAccum < -30f) {
                            volPercent = engine.setSystemVolumePercent(volPercent - 5)
                            showVolHud = true
                            volAccum = 0f
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        if (art != null) {
            Image(
                bitmap = art!!.asImageBitmap(),
                contentDescription = "غلاف ${track.title}",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                Modifier.fillMaxSize().background(
                    androidx.compose.ui.graphics.Brush.linearGradient(
                        listOf(Color(0xFF4C1D95), Color(0xFF2E1065), Color(0xFF150C26))
                    )
                ),
                contentAlignment = Alignment.Center
            ) {
                SafaGlyph(SafaIconKind.MusicNote, Modifier.size(96.dp), tint = MaterialTheme.colorScheme.tertiary)
            }
        }

        // طبقة زجاجية خفيفة من فوق
        Box(
            Modifier.fillMaxSize().background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    colors = listOf(Color.White.copy(alpha = 0.10f), Color.Transparent, Color.Black.copy(alpha = 0.22f))
                )
            )
        )

        // مؤشر مستوى الصوت (HUD) أثناء السحب العمودي
        AnimatedVisibility(visible = showVolHud) {
            Surface(shape = RoundedCornerShape(16.dp), color = Color.Black.copy(alpha = 0.65f)) {
                Column(
                    Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("مستوى الصوت $volPercent٪", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Spacer(Modifier.height(6.dp))
                    Box(
                        Modifier.width(120.dp).height(6.dp).clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.25f))
                    ) {
                        Box(
                            Modifier.height(6.dp).width((120f * volPercent / 100f).dp)
                                .clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.primary)
                        )
                    }
                }
            }
        }

        // نبض خفيف على الحواف أثناء التشغيل (نفس مقياس الغلاف المضغوط بصرياً عبر الظل أعلاه)
        if (playing) {
            Box(
                Modifier.fillMaxSize().border(3.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f * scale), RoundedCornerShape(28.dp))
            )
        }
    }
}

/** أعمدة الفيجوالايزر الحقيقية (FFT) — أو أنيميشن احتياطي سلس عند غيابها. */
@Composable
private fun VisualizerBars(engine: PlayerEngine, playing: Boolean) {
    var heights by remember { mutableStateOf(List(18) { 0.18f }) }
    LaunchedEffect(playing) {
        while (true) {
            delay(70)
            val real = engine.visualizerBars(18)
            val now = System.currentTimeMillis()
            val targets = List(18) { i ->
                when {
                    real != null && playing -> (0.12f + real[i] * 0.88f)
                    playing -> 0.3f + 0.45f * abs(sin(now / 210.0 + i * 0.85)).toFloat()
                    else -> 0.12f + 0.05f * abs(sin(now / 500.0 + i)).toFloat()
                }
            }
            heights = heights.mapIndexed { i, old -> old + (targets[i] - old) * 0.4f }
        }
    }
    val barBrush = accentVerticalBrush()
    val softTop = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f)
    val softBottom = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
    val barBrushSoft = androidx.compose.ui.graphics.Brush.verticalGradient(listOf(softTop, softBottom))
    Row(
        Modifier.fillMaxWidth().height(52.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.Bottom
    ) {
        heights.forEachIndexed { i, h ->
            val gold = i % 3 == 0
            Box(
                Modifier.width(5.dp).height(((h.coerceIn(0.08f, 1f)) * 46).dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (gold) barBrush else barBrushSoft)
            )
            Spacer(Modifier.width(4.dp))
        }
    }
}

/** عرض الكلمات المتزامنة مع تمرير تلقائي للسطر الحالي. */
@Composable
private fun LyricsView(
    lines: List<Lyrics.Line>,
    currentIndex: Int,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onAddLyrics: () -> Unit
) {
    if (lines.isEmpty()) {
        Box(Modifier.size(272.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                SafaGlyph(SafaIconKind.Mic, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.tertiary)
                Spacer(Modifier.height(10.dp))
                Text(
                    "مفيش كلمات محفوظة للأغنية دي",
                    fontSize = 17.sp, fontWeight = FontWeight.Black, color = Color.White,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "ضيف كلمات LRC مرة واحدة وهتظهر متزامنة مع الصوت، أو حط ملف .lrc جنب الأغنية.",
                    fontSize = 13.sp, color = Color.White.copy(alpha = 0.6f),
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = onAddLyrics,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
                ) {
                    Text("إضافة كلمات", fontWeight = FontWeight.Black)
                }
            }
        }
        return
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxWidth().height(290.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 90.dp)
    ) {
        itemsIndexed(lines) { idx, line ->
            val active = idx == currentIndex
            val scale by animateFloatAsState(
                targetValue = if (active) 1.12f else 1f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy),
                label = "lyricScale"
            )
            Text(
                line.text,
                fontSize = (if (active) 19 else 15).sp * scale,
                fontWeight = if (active) FontWeight.Black else FontWeight.SemiBold,
                color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else Color.White.copy(alpha = 0.55f),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp)
            )
        }
    }
}

/** ورقة قائمة التشغيل الحالية (بالترتيب الفعلي المسموع). */
@Composable
private fun QueueSheet(vm: PlayerViewModel, currentTrackId: Long, onPlay: (Long) -> Unit) {
    val engineState by vm.playerState.collectAsState()
    val queue = remember(engineState.queueIds) { vm.engine.queueTracks() }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "قائمة التشغيل (${queue.size})",
                    fontSize = 20.sp, fontWeight = FontWeight.Black, color = Color.White
                )
                Text(
                    if (engineState.shuffle) "ترتيب عشوائي شغال دلوقتي" else "بالترتيب الأصلي",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSecondaryContainer, fontWeight = FontWeight.Bold
                )
            }
            if (queue.size > 1) {
                TextButton(onClick = { vm.engine.clearQueueExceptCurrent() }) {
                    Text(
                        "مسح الكل عدا الحالية", fontWeight = FontWeight.Bold,
                        color = Color(0xFFFF8A80), fontSize = 13.sp
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LocalSurfaceAlpha.current * (0.8f)))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "انتقال ناعم (Crossfade)",
                    fontSize = 15.sp, fontWeight = FontWeight.Black, color = Color.White
                )
                Text(
                    "الصوت يوطى ويعلى بسلاسة بين الأغاني بدل القطع المفاجئ",
                    fontSize = 12.sp, color = Color.White.copy(alpha = 0.55f)
                )
            }
            Switch(
                checked = engineState.crossfade,
                onCheckedChange = { on ->
                    vm.engine.setCrossfade(on, engineState.crossfadeSec)
                }
            )
        }
        Spacer(Modifier.height(12.dp))
        LazyColumn(Modifier.height(420.dp)) {
            items(count = queue.size, key = { queue[it].id }) { index ->
                val t = queue[index]
                val isCurrent = t.id == currentTrackId
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .background(if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else Color.Transparent)
                        .clickable { onPlay(t.id) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isCurrent) {
                        SafaGlyph(
                            if (engineState.isPlaying) SafaIconKind.Eq else SafaIconKind.Play,
                            Modifier.size(18.dp), tint = MaterialTheme.colorScheme.tertiary
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            t.title, fontSize = 15.sp,
                            fontWeight = if (isCurrent) FontWeight.Black else FontWeight.Bold,
                            color = if (isCurrent) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            t.artist + " · " + SongRepository.formatDuration(t.durationSec),
                            fontSize = 12.sp, color = Color.White.copy(alpha = 0.55f),
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (!isCurrent) {
                        // نقل لأعلى/لأسفل + إزالة من الطابور (إدارة كاملة للطابور)
                        Box(
                            Modifier.size(34.dp).clip(androidx.compose.foundation.shape.CircleShape)
                                .clickable(enabled = index > 0) {
                                    vm.engine.moveInQueue(t.id, -1)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            SafaGlyph(
                                SafaIconKind.ChevronUp, Modifier.size(19.dp),
                                tint = if (index > 0) Color.White.copy(alpha = 0.85f)
                                else Color.White.copy(alpha = 0.25f)
                            )
                        }
                        Box(
                            Modifier.size(34.dp).clip(androidx.compose.foundation.shape.CircleShape)
                                .clickable(enabled = index < queue.lastIndex) {
                                    vm.engine.moveInQueue(t.id, 1)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            SafaGlyph(
                                SafaIconKind.ChevronDown, Modifier.size(19.dp),
                                tint = if (index < queue.lastIndex) Color.White.copy(alpha = 0.85f)
                                else Color.White.copy(alpha = 0.25f)
                            )
                        }
                        Box(
                            Modifier.size(34.dp).clip(androidx.compose.foundation.shape.CircleShape)
                                .clickable { vm.engine.removeFromQueue(t.id) },
                            contentAlignment = Alignment.Center
                        ) {
                            SafaGlyph(
                                SafaIconKind.Close, Modifier.size(18.dp),
                                tint = Color(0xFFFF8A80)
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "دوّس على أي أغنية عشان تشتغل فوراً — الأسهم بتنقلها في الطابور والـ × بتشيلها.",
            fontSize = 12.sp, color = Color.White.copy(alpha = 0.45f)
        )
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun SleepTimerDialog(
    activeRemainingMs: Long,
    afterTrackActive: Boolean = false,
    onPick: (Int) -> Unit,
    onPickAfterTrack: () -> Unit = {},
    onCancelTimer: () -> Unit,
    onDismiss: () -> Unit
) {
    val options = listOf(5, 10, 15, 30, 45, 60)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("مؤقّت النوم", fontWeight = FontWeight.Black) },
        text = {
            Column {
                val active = activeRemainingMs > 0
                Text(
                    when {
                        afterTrackActive -> "المؤقّت مضبوط يوقف التشغيل مع انتهاء الأغنية الحالية."
                        active -> "المؤقّت شغال — فاضل ${formatSleep(activeRemainingMs)}\nوالصوت هيوطى تدريجياً وبعدين يقف."
                        else -> "اختار بعد قد ايه الصوت يقف بالتلاشي — مثالي قبل النوم من غير ما الأغنية تقطع فجأة."
                    },
                    fontSize = 13.sp, color = Color.White.copy(alpha = 0.65f)
                )
                Spacer(Modifier.height(12.dp))
                // خيار «بعد الأغنية دي» — ستوب عند نهاية الأغنية الحالية
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(
                            if (afterTrackActive) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.background.copy(alpha = LocalSurfaceAlpha.current * (0.6f))
                        )
                        .border(
                            1.dp,
                            if (afterTrackActive) MaterialTheme.colorScheme.primary
                            else Color.White.copy(alpha = 0.15f),
                            RoundedCornerShape(12.dp)
                        )
                        .clickable { onPickAfterTrack() }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (afterTrackActive) "هيقف بعد الأغنية الحالية" else "بعد نهاية الأغنية دي",
                        fontSize = 15.sp, fontWeight = FontWeight.Black,
                        color = if (afterTrackActive) MaterialTheme.colorScheme.onPrimary else Color.White
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    options.take(3).forEach { m ->
                        SleepChip("$m د", active = false) { onPick(m) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    options.drop(3).forEach { m ->
                        SleepChip("$m د", active = false) { onPick(m) }
                    }
                }
                if (active || afterTrackActive) {
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = onCancelTimer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("إلغاء المؤقّت", fontWeight = FontWeight.Bold, color = Color(0xFFFF8A80))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("إغلاق") } },
        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LocalSurfaceAlpha.current)
    )
}

@Composable
private fun RowScope.SleepChip(label: String, active: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
            .background(if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.background.copy(alpha = LocalSurfaceAlpha.current * (0.6f)))
            .border(1.dp, if (active) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.15f), RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, fontSize = 15.sp, fontWeight = FontWeight.Black, color = if (active) MaterialTheme.colorScheme.onPrimary else Color.White)
    }
}

private fun cycleSpeed(engine: PlayerEngine, current: Float) {
    val idx = SPEEDS.indexOfFirst { abs(it - current) < 0.01f }
    val next = SPEEDS[(idx + 1).mod(SPEEDS.size)]
    engine.setSpeed(next)
}

private fun speedLabel(speed: Float): String =
    if (speed == 1f) "1×" else "${speed}×"

private fun formatSleep(ms: Long): String {
    val totalSec = (ms / 1000).toInt().coerceAtLeast(0)
    val m = totalSec / 60
    val s = totalSec % 60
    return if (m > 0) "$m:${s.toString().padStart(2, '0')}" else "${s}ث"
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
        // لا يوجد تطبيق مشاركة متاح
    }
}
