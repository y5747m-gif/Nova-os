package com.safa.app.ui

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.safa.app.data.MixOptions
import com.safa.app.data.MixTransition
import com.safa.app.data.PadLength
import com.safa.app.data.RemixDeck
import com.safa.app.data.RemixDeckUi
import com.safa.app.data.RemixMath
import com.safa.app.data.RemixPreset
import com.safa.app.data.RemixStore
import com.safa.app.data.SongRepository

// ===========================================================================
// استوديو الريمكس — واجهة «الريمكس اليدوي» اللي بيصنعه المستخدم بنفسه:
// يختار أغنيتين، يشغّلهم على لوحتين، يخلط بينهم بكروسينج فيدر، يظبّط
// السرعة والبيز والتريبل ومستوى كل لوحة، ويستخدم لوحات (Pads) للوب لحظي.
// ويسجّل حركته ويحفظ الريمكس كبريست على جهازه.
// ===========================================================================

@Composable
fun RemixStudioContent(vm: PlayerViewModel, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val engine = vm.remixEngine
    val state by vm.remixState.collectAsState()
    val library by vm.uiState.collectAsState()

    var selectedDeck by remember { mutableStateOf(RemixDeck.A) }
    var pickingDeck by remember { mutableStateOf<RemixDeck?>(null) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var presetName by remember { mutableStateOf("") }
    var presets by remember { mutableStateOf(RemixStore.loadPresets(context)) }

    // آخر جلسة تتخزن عند الخروج من الاستوديو (ترجع زي ما سِبتها).
    DisposableEffect(Unit) {
        onDispose { engine.persist() }
    }

    LaunchedEffect(state.message) {
        state.message?.let { msg ->
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            engine.clearMessage()
        }
    }

    // تصدير بريست كملف — ومشاركته مع أي حد.
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            val preset = engine.snapshot(if (presetName.isBlank()) "ريمكس" else presetName)
            val ok = writeText(context, uri, RemixStore.toJson(preset))
            Toast.makeText(
                context,
                if (ok) "اتصدّر ملف الريمكس — افتحه على أي جهاز فيه Sound ASO."
                else "مقدرناش نكتب الملف. جرّب مكان تاني.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    // استيراد بريست من ملف (من جهاز تاني أو من صاحبك)
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val text = readText(context, uri)
            val parsed = text?.let { RemixStore.fromJson(it) }
            if (parsed == null) {
                Toast.makeText(context, "الملف ده مش ملف ريمكس صالح.", Toast.LENGTH_LONG).show()
            } else {
                val fresh = parsed.copy(id = "rx_" + System.currentTimeMillis(), createdAt = System.currentTimeMillis())
                RemixStore.savePreset(context, fresh)
                presets = RemixStore.loadPresets(context)
                vm.applyRemixPreset(fresh)
            }
        }
    }

    var exportPreset by remember { mutableStateOf<RemixPreset?>(null) }

    // ---------- تصدير ملف صوتي حقيقي (M4A) ----------
    val mixExport by vm.mixExport.collectAsState()
    var exportTransition by remember { mutableStateOf(MixTransition.CROSSFADE) }
    var exportFullLength by remember { mutableStateOf(true) }
    var exportSeconds by remember { mutableStateOf(60L) }
    var exportCrossfadeSec by remember { mutableStateOf(8L) }
    // مزج الباكدّات والحركة المسجّلة في مجرى الـPCM وقت التصدير
    var exportWithMotion by remember { mutableStateOf(true) }

    fun currentMixOptions(): MixOptions {
        val deckA = state.deck(RemixDeck.A)
        val deckB = state.deck(RemixDeck.B)
        val master = state.master.coerceIn(0f, 1f)
        val automation = if (exportWithMotion) vm.remixEventsForExport() else emptyList()
        return MixOptions(
            durationMs = exportSeconds * 1000L,
            fullLength = exportFullLength,
            transition = exportTransition,
            crossfadeMs = exportCrossfadeSec * 1000L,
            gainA = deckA.volume.coerceIn(0f, 1f),
            gainB = deckB.volume.coerceIn(0f, 1f),
            rateA = deckA.rate,
            rateB = deckB.rate,
            master = master,
            automation = automation
        )
    }

    val exportAudioLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("audio/mp4")
    ) { uri ->
        if (uri != null) {
            vm.exportRemix(uri, currentMixOptions())
        }
    }

    LaunchedEffect(mixExport.message) {
        mixExport.message?.let { msg ->
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            vm.clearMixExportMessage()
        }
    }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(8.dp))

        // ---------- الرأس ----------
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(accentBrush()),
                contentAlignment = Alignment.Center
            ) {
                SafaGlyph(SafaIconKind.Remix, Modifier.size(22.dp), tint = Color.White)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("استوديو الريمكس", fontSize = 22.sp, fontWeight = FontWeight.Black, color = Color.White)
                Text(
                    "لوحتان + كروسينج فيدر + لوحات لوب — اصنع ريمكسك بإيدك",
                    fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.6f)
                )
            }
            if (state.replaying) {
                Box(
                    Modifier.clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.22f))
                        .border(1.dp, MaterialTheme.colorScheme.tertiary, RoundedCornerShape(10.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        "إعادة",
                        fontSize = 11.sp, fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                    Spacer(Modifier.width(6.dp))
                }
            }
            if (state.recording) {
                Box(
                    Modifier.clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.error.copy(alpha = 0.25f))
                        .border(1.dp, MaterialTheme.colorScheme.error, RoundedCornerShape(10.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        "REC ${state.eventCount}",
                        fontSize = 11.sp, fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        // ---------- اختيار أغنيتين ----------
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = { pickingDeck = RemixDeck.A },
                modifier = Modifier.weight(1f).height(50.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                SafaGlyph(SafaIconKind.Add, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onPrimary)
                Spacer(Modifier.width(6.dp))
                Text("اختَر أغنيتين", fontWeight = FontWeight.Black, fontSize = 14.sp)
            }
            OutlinedButton(
                onClick = {
                    // اختيار سريع: أغنية عشوائية من المكتبة على كل لوحة
                    val pool = library.tracks.filter { it.id !in library.hiddenIds }
                    if (pool.size >= 2) {
                        val shuffled = pool.shuffled()
                        engine.loadTrack(RemixDeck.A, shuffled[0])
                        engine.loadTrack(RemixDeck.B, shuffled[1])
                    } else {
                        Toast.makeText(context, "محتاج أغنيتين على الأقل في المكتبة.", Toast.LENGTH_LONG).show()
                    }
                },
                modifier = Modifier.height(50.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                SafaGlyph(SafaIconKind.Shuffle, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.tertiary)
                Spacer(Modifier.width(6.dp))
                Text("عشوائي", fontWeight = FontWeight.Black, fontSize = 13.sp, color = MaterialTheme.colorScheme.tertiary)
            }
        }
        Spacer(Modifier.height(12.dp))

        // ---------- بطاقتا اللوحتين ----------
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            RemixDeckCard(
                deck = RemixDeck.A,
                deckUi = state.deckA,
                selected = selectedDeck == RemixDeck.A,
                onSelect = { selectedDeck = RemixDeck.A },
                onPick = { pickingDeck = RemixDeck.A },
                onToggle = { engine.toggle(RemixDeck.A) },
                modifier = Modifier.weight(1f)
            )
            RemixDeckCard(
                deck = RemixDeck.B,
                deckUi = state.deckB,
                selected = selectedDeck == RemixDeck.B,
                onSelect = { selectedDeck = RemixDeck.B },
                onPick = { pickingDeck = RemixDeck.B },
                onToggle = { engine.toggle(RemixDeck.B) },
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(10.dp))

        // ---------- لوحة التحكم الكاملة للوحة المختارة ----------
        PanelCard {
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "لوحة ${selectedDeck.label}",
                        fontSize = 15.sp, fontWeight = FontWeight.Black, color = Color.White
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        state.deck(selectedDeck).track?.title ?: "ما اختارتش أغنية",
                        fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.6f),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(6.dp))

                val deckUi = state.deck(selectedDeck)
                val duration = deckUi.durationMs
                val position = deckUi.positionMs
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        SongRepository.formatDuration((position / 1000).toInt()),
                        fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.7f)
                    )
                    Text(
                        SongRepository.formatDuration((duration / 1000).toInt()),
                        fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.7f)
                    )
                }
                Slider(
                    value = RemixMath.progress(position, duration),
                    onValueChange = { ratio ->
                        if (duration > 0L) engine.seek(selectedDeck, (ratio * duration).toLong())
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                        inactiveTrackColor = Color.White.copy(alpha = 0.18f)
                    )
                )

                MiniSliderRow(
                    label = "مستوى اللوحة",
                    valueText = "${(deckUi.volume * 100).toInt()}٪",
                    value = deckUi.volume,
                    onChange = { engine.setVolume(selectedDeck, it) }
                )
                MiniSliderRow(
                    label = "السرعة (Tempo)",
                    valueText = "%.2f×".format(deckUi.rate),
                    value = (deckUi.rate - 0.5f) / 1.5f,
                    onChange = { engine.setRate(selectedDeck, 0.5f + it * 1.5f) }
                )
                MiniSliderRow(
                    label = "بيز",
                    valueText = signedPercent(deckUi.bass),
                    value = (deckUi.bass + 1f) / 2f,
                    onChange = { engine.setBass(selectedDeck, it * 2f - 1f) }
                )
                MiniSliderRow(
                    label = "تريبل",
                    valueText = signedPercent(deckUi.treble),
                    value = (deckUi.treble + 1f) / 2f,
                    onChange = { engine.setTreble(selectedDeck, it * 2f - 1f) }
                )

                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SmallAction(
                        label = if (deckUi.hasLoop) "لوب شغال" else "لوب من هنا",
                        active = deckUi.hasLoop,
                        modifier = Modifier.weight(1f)
                    ) {
                        engine.setLoop(
                            selectedDeck,
                            deckUi.positionMs,
                            deckUi.positionMs + 4_000L
                        )
                    }
                    SmallAction(label = "لوب الأغنية", active = false, modifier = Modifier.weight(1f)) {
                        engine.loopWholeTrack(selectedDeck)
                    }
                    SmallAction(label = "إلغاء اللوب", active = false, modifier = Modifier.weight(1f)) {
                        engine.clearLoop(selectedDeck)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (deckUi.bpm > 0f) "الإيقاع: ${deckUi.bpm.toInt()} BPM" else "اضغط TAP على دقّة الأغنية",
                        fontSize = 11.5.sp, fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.65f), modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = { engine.tapBpm(selectedDeck) },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            horizontal = 12.dp, vertical = 4.dp
                        )
                    ) {
                        Text("TAP", fontWeight = FontWeight.Black, fontSize = 12.sp, color = MaterialTheme.colorScheme.tertiary)
                    }
                    Spacer(Modifier.width(6.dp))
                    TextButton(onClick = { engine.resetBpm(selectedDeck) }) {
                        Text("تصفير", fontSize = 11.sp, color = Color.White.copy(alpha = 0.55f))
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        // ---------- المزج: كروسينج + ماستر ----------
        PanelCard {
            Column(Modifier.padding(14.dp)) {
                Text("المزج", fontSize = 15.sp, fontWeight = FontWeight.Black, color = Color.White)
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("A", fontSize = 13.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary)
                    Text(
                        "كروسينج فيدر",
                        fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.6f)
                    )
                    Text("B", fontSize = 13.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.tertiary)
                }
                Slider(
                    value = state.crossfader,
                    onValueChange = { engine.setCrossfader(it) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = MaterialTheme.colorScheme.tertiary,
                        inactiveTrackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                    )
                )
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SmallAction(label = "A بس", active = state.crossfader < 0.05f, modifier = Modifier.weight(1f)) {
                        engine.setCrossfader(0f)
                    }
                    SmallAction(label = "نص ونص", active = state.crossfader in 0.45f..0.55f, modifier = Modifier.weight(1f)) {
                        engine.setCrossfader(0.5f)
                    }
                    SmallAction(label = "B بس", active = state.crossfader > 0.95f, modifier = Modifier.weight(1f)) {
                        engine.setCrossfader(1f)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SmallAction(label = "شغّل الاتنين", active = state.anyPlaying, modifier = Modifier.weight(1f)) {
                        engine.playBoth()
                    }
                    SmallAction(label = "وقّف الاتنين", active = false, modifier = Modifier.weight(1f)) {
                        engine.stopAll()
                    }
                    SmallAction(label = "زامن السرعة", active = false, modifier = Modifier.weight(1f)) {
                        engine.syncTempo(selectedDeck)
                    }
                }
                Spacer(Modifier.height(8.dp))
                MiniSliderRow(
                    label = "الماستر",
                    valueText = "${(state.master * 100).toInt()}٪",
                    value = state.master,
                    onChange = { engine.setMaster(it) }
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        // ---------- اللوحات (Pads) ----------
        PanelCard {
            Column(Modifier.padding(14.dp)) {
                Text("اللوحات — لوب لحظي", fontSize = 15.sp, fontWeight = FontWeight.Black, color = Color.White)
                Text(
                    "اضغط بَد من غير ما تسيب الأغنية شغالة؛ نفس البَد تاني بيلغي اللوب.",
                    fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.55f)
                )
                Spacer(Modifier.height(8.dp))
                PadLength.entries.chunked(3).forEach { rowPads ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        rowPads.forEach { pad ->
                            RemixPad(
                                label = pad.label,
                                active = state.deck(selectedDeck).activePad == pad,
                                modifier = Modifier.weight(1f),
                                onClick = { engine.togglePad(selectedDeck, pad) }
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        // ---------- التسجيل والحفظ ----------
        PanelCard {
            Column(Modifier.padding(14.dp)) {
                Text("التسجيل والحفظ", fontSize = 15.sp, fontWeight = FontWeight.Black, color = Color.White)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            if (state.recording) {
                                val preset = engine.stopRecordingAndSave()
                                presets = RemixStore.loadPresets(context)
                                presetName = preset.name
                            } else {
                                engine.startRecording()
                            }
                        },
                        modifier = Modifier.weight(1f).height(46.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (state.recording) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.primary,
                            contentColor = Color.White
                        )
                    ) {
                        SafaGlyph(
                            if (state.recording) SafaIconKind.Check else SafaIconKind.Mic,
                            Modifier.size(18.dp), tint = Color.White
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (state.recording) "إيقاف وحفظ" else "تسجيل",
                            fontWeight = FontWeight.Black, fontSize = 13.sp
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            presetName = RemixMath.defaultPresetName(System.currentTimeMillis())
                            showSaveDialog = true
                        },
                        modifier = Modifier.height(46.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        SafaGlyph(SafaIconKind.Download, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.tertiary)
                        Spacer(Modifier.width(6.dp))
                        Text("حفظ", fontWeight = FontWeight.Black, fontSize = 13.sp, color = MaterialTheme.colorScheme.tertiary)
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        if (state.replaying) {
                            engine.stopReplay()
                        } else {
                            engine.replay(engine.recordedEvents())
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    SafaGlyph(
                        if (state.replaying) SafaIconKind.Close else SafaIconKind.Play,
                        Modifier.size(16.dp), tint = MaterialTheme.colorScheme.tertiary
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (state.replaying) "إيقاف إعادة الحركة" else "إعادة الحركة المسجّلة",
                        fontWeight = FontWeight.Black, fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    if (state.recording) {
                        "بنسجّل كل حركة (${state.eventCount} حركة) — تقدر تحفظها كبريست في أي لحظة."
                    } else {
                        "التسجيل بيحفظ حركاتك (فيدرات، لوب، بَدّات) في البريست، وممكن تعيدها زي ما عملتها."
                    },
                    fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.55f)
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        // ---------- تصدير ملف صوتي حقيقي ----------
        PanelCard {
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SafaGlyph(SafaIconKind.Download, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.tertiary)
                    Spacer(Modifier.width(8.dp))
                    Text("تصدير ريمكس كملف صوتي", fontSize = 15.sp, fontWeight = FontWeight.Black, color = Color.White)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "بيتم فك ترميز الأغنيتين ومزجهم على الجهاز وتحويل النتيجة لملف M4A (AAC 192k) — من غير سيرفر.",
                    fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.55f), lineHeight = 17.sp
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "نوع الانتقال", fontSize = 12.sp, fontWeight = FontWeight.Black,
                    color = Color.White.copy(alpha = 0.75f)
                )
                Spacer(Modifier.height(4.dp))
                MixTransition.entries.chunked(2).forEach { rowItems ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        rowItems.forEach { transition ->
                            SmallAction(
                                label = transition.label,
                                active = exportTransition == transition,
                                modifier = Modifier.weight(1f)
                            ) { exportTransition = transition }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
                Text(
                    exportTransition.hint,
                    fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.45f)
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "مدة الملف", fontSize = 12.sp, fontWeight = FontWeight.Black,
                    color = Color.White.copy(alpha = 0.75f)
                )
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(30L to "٣٠ ث", 60L to "دقيقة", 90L to "دقيقة ونص").forEach { (seconds, label) ->
                        SmallAction(
                            label = label,
                            active = !exportFullLength && exportSeconds == seconds,
                            modifier = Modifier.weight(1f)
                        ) {
                            exportFullLength = false
                            exportSeconds = seconds
                        }
                    }
                    SmallAction(
                        label = "الأطول",
                        active = exportFullLength,
                        modifier = Modifier.weight(1f)
                    ) { exportFullLength = true }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "نافذة الكروسينج", fontSize = 12.sp, fontWeight = FontWeight.Black,
                    color = Color.White.copy(alpha = 0.75f)
                )
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(4L to "٤ ث", 8L to "٨ ث", 15L to "١٥ ث").forEach { (seconds, label) ->
                        SmallAction(
                            label = label,
                            active = exportCrossfadeSec == seconds,
                            modifier = Modifier.weight(1f)
                        ) { exportCrossfadeSec = seconds }
                    }
                }
                Spacer(Modifier.height(10.dp))

                // ---------- مزج الباكدّات والحركة المسجّلة ----------
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        Text(
                            "مزج الباكدّات والحركة",
                            fontSize = 12.sp, fontWeight = FontWeight.Black,
                            color = Color.White.copy(alpha = 0.75f)
                        )
                    }
                    Switch(
                        checked = exportWithMotion && state.eventCount > 0,
                        onCheckedChange = { exportWithMotion = it },
                        enabled = state.eventCount > 0
                    )
                }
                Text(
                    if (state.eventCount > 0) {
                        "هيتضمّن ${state.eventCount} حركة سجّلتها (بادّات، لوب، سيك، حركة الفيدرات والسرعة) — وقتها في التسجيل بيبقى وقتها في الملف."
                    } else {
                        "مفيش حركة مسجّلة. سجّل في الاستوديو الأول (زر التسجيل) عشان الباكدّات تدخل في الملف."
                    },
                    fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.5f), lineHeight = 16.sp
                )
                Spacer(Modifier.height(12.dp))

                if (mixExport.running) {
                    LinearProgressIndicator(
                        progress = { mixExport.percent / 100f },
                        modifier = Modifier.fillMaxWidth().height(6.dp),
                        color = MaterialTheme.colorScheme.tertiary,
                        trackColor = Color.White.copy(alpha = 0.15f)
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${mixExport.phase} ${mixExport.percent}٪",
                            fontSize = 11.5.sp, fontWeight = FontWeight.Bold,
                            color = Color.White.copy(alpha = 0.7f), modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { vm.cancelMixExport() }) {
                            Text("إلغاء", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.error)
                        }
                    }
                } else {
                    Button(
                        onClick = {
                            exportAudioLauncher.launch("SoundASO-Remix-${System.currentTimeMillis()}.m4a")
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        enabled = state.deckA.hasTrack || state.deckB.hasTrack,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        SafaGlyph(SafaIconKind.Download, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text("اختَر مكان الحفظ وابدأ التصدير", fontWeight = FontWeight.Black, fontSize = 13.sp)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "الملف بيطلع ستيريو 44.1kHz · AAC 192kbps · بيفتح في أي مشغّل.",
                        fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.45f)
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        // ---------- البريستات المحفوظة ----------
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("مقاطع الريمكس", fontSize = 16.sp, fontWeight = FontWeight.Black, color = Color.White)
            Spacer(Modifier.width(8.dp))
            Text(
                "${presets.size} محفوظ",
                fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.5f)
            )
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }) {
                Text("استيراد", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.7f))
            }
            TextButton(onClick = { exportPreset = engine.snapshot(presetName.ifBlank { RemixMath.defaultPresetName(System.currentTimeMillis()) }) }) {
                Text("تصدير", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.tertiary)
            }
        }
        Spacer(Modifier.height(4.dp))
        if (presets.isEmpty()) {
            Text(
                "لسه مفيش ريمكس محفوظ. العب باللوحات وبعدين دوس «حفظ».",
                fontSize = 12.5.sp, color = Color.White.copy(alpha = 0.55f)
            )
        } else {
            presets.take(12).forEach { preset ->
                PresetRow(
                    preset = preset,
                    onLoad = { vm.applyRemixPreset(preset) },
                    onReplay = {
                        vm.applyRemixPreset(preset)
                        if (!engine.replayPreset(preset)) {
                            Toast.makeText(context, "البريست ده مفيهوش حركة مسجّلة.", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onDelete = {
                        presets = RemixStore.deletePreset(context, preset.id)
                        Toast.makeText(context, "اتحذف «${preset.name}»", Toast.LENGTH_SHORT).show()
                    },
                    onExport = {
                        presetName = preset.name
                        exportPreset = preset
                    }
                )
                Spacer(Modifier.height(6.dp))
            }
        }
        Spacer(Modifier.height(28.dp))
    }

    // ---------- نافذة اختيار الأغنية ----------
    pickingDeck?.let { deck ->
        TrackPickerDialog(
            tracks = library.tracks.filter { it.id !in library.hiddenIds },
            title = if (deck == RemixDeck.A) "اختَر أغنية اللوحة A" else "اختَر أغنية اللوحة B",
            onPick = { track ->
                engine.loadTrack(deck, track)
                pickingDeck = null
                // لو اللوحة التانية فاضية نكمل على طول لاختيارها (اختيار أغنيتين بضغطة)
                if (!state.deck(deck.other).hasTrack) {
                    pickingDeck = deck.other
                }
            },
            onDismiss = { pickingDeck = null }
        )
    }

    // ---------- نافذة حفظ البريست ----------
    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text("اسم الريمكس", fontWeight = FontWeight.Black) },
            text = {
                OutlinedTextField(
                    value = presetName,
                    onValueChange = { presetName = it.take(48) },
                    singleLine = true,
                    label = { Text("الاسم") }
                )
            },
            confirmButton = {
                Button(onClick = {
                    val preset = engine.saveCurrentAsPreset(presetName)
                    presets = RemixStore.loadPresets(context)
                    presetName = preset.name
                    showSaveDialog = false
                }) { Text("حفظ", fontWeight = FontWeight.Black) }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) { Text("إلغاء") }
            },
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    }

    // ---------- تصدير بريست لملف ----------
    exportPreset?.let { preset ->
        LaunchedEffect(preset.id) {
            val safeName = preset.name.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(40)
            exportLauncher.launch("$safeName.remix.json")
            exportPreset = null
        }
    }
}

// ===========================================================================
// مكوّنات مساعدة
// ===========================================================================

/** بطاقة لوحة صغيرة (A/B) فوق لوحة التحكم. */
@Composable
private fun RemixDeckCard(
    deck: RemixDeck,
    deckUi: RemixDeckUi,
    selected: Boolean,
    onSelect: () -> Unit,
    onPick: () -> Unit,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val border = if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.14f)
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f))
            .border(if (selected) 1.6.dp else 1.dp, border, RoundedCornerShape(16.dp))
            .clickable { onSelect() }
            .padding(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(24.dp).clip(CircleShape)
                    .background(
                        if (deck == RemixDeck.A) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.tertiary
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    deck.label, fontSize = 12.sp, fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.onPrimary
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                if (deckUi.hasTrack) (if (deckUi.playing) "شغالة" else "جاهزة") else "فاضية",
                fontSize = 10.5.sp, fontWeight = FontWeight.Bold,
                color = Color.White.copy(alpha = 0.6f)
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            deckUi.track?.title ?: "اختَر أغنية",
            fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = Color.White,
            maxLines = 2, overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                Modifier.weight(1f).height(32.dp).clip(RoundedCornerShape(9.dp))
                    .background(accentBrush())
                    .clickable { onToggle() },
                contentAlignment = Alignment.Center
            ) {
                SafaGlyph(
                    if (deckUi.playing) SafaIconKind.Pause else SafaIconKind.Play,
                    Modifier.size(16.dp), tint = Color.White
                )
            }
            Box(
                Modifier.weight(1f).height(32.dp).clip(RoundedCornerShape(9.dp))
                    .background(Color.White.copy(alpha = 0.12f))
                    .clickable { onPick() },
                contentAlignment = Alignment.Center
            ) {
                SafaGlyph(SafaIconKind.Add, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.tertiary)
            }
        }
    }
}

/** سلايدر مصغّر بسطر واحد (عنوان + قيمة + شريط). */
@Composable
private fun MiniSliderRow(
    label: String,
    valueText: String,
    value: Float,
    onChange: (Float) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            label, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            color = Color.White.copy(alpha = 0.75f), modifier = Modifier.width(96.dp)
        )
        Slider(
            value = value.coerceIn(0f, 1f),
            onValueChange = onChange,
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = Color.White.copy(alpha = 0.16f)
            )
        )
        Text(
            valueText, fontSize = 11.sp, fontWeight = FontWeight.Black,
            color = MaterialTheme.colorScheme.tertiary,
            textAlign = TextAlign.End, modifier = Modifier.width(56.dp)
        )
    }
}

/** زر صغير بحالة (مستخدم في اللوبات والمزج). */
@Composable
private fun SmallAction(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier.height(36.dp).clip(RoundedCornerShape(10.dp))
            .background(
                if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                else Color.White.copy(alpha = 0.1f)
            )
            .border(
                1.dp,
                if (active) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.16f),
                RoundedCornerShape(10.dp)
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            label, fontSize = 11.5.sp, fontWeight = FontWeight.Black,
            color = if (active) MaterialTheme.colorScheme.onPrimary else Color.White.copy(alpha = 0.85f),
            maxLines = 1
        )
    }
}

/** بَد لوب (Stutter / Beat Repeat). */
@Composable
private fun RemixPad(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier.height(52.dp).clip(RoundedCornerShape(12.dp))
            .background(
                if (active) Brush.horizontalGradient(
                    listOf(MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.primary)
                ) else Brush.horizontalGradient(
                    listOf(Color.White.copy(alpha = 0.09f), Color.White.copy(alpha = 0.09f))
                )
            )
            .border(
                1.dp,
                if (active) MaterialTheme.colorScheme.tertiary else Color.White.copy(alpha = 0.14f),
                RoundedCornerShape(12.dp)
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            fontSize = 11.sp, fontWeight = FontWeight.Black,
            color = if (active) Color.White else Color.White.copy(alpha = 0.8f),
            textAlign = TextAlign.Center
        )
    }
}

/** صف بريست محفوظ: تشغيل + حذف + تصدير. */
@Composable
private fun PresetRow(
    preset: RemixPreset,
    onLoad: () -> Unit,
    onReplay: () -> Unit,
    onDelete: () -> Unit,
    onExport: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f))
            .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(preset.name, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
            Text(
                "${RemixStore.parseEvents(preset.eventsJson).size} حركة · كروسينج ${(preset.crossfader * 100).toInt()}٪",
                fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.55f)
            )
        }
        TextButton(onClick = onLoad) {
            Text("فتح", fontSize = 12.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.tertiary)
        }
        TextButton(onClick = onReplay) {
            SafaGlyph(SafaIconKind.Play, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.tertiary)
        }
        TextButton(onClick = onExport) {
            SafaGlyph(SafaIconKind.Share, Modifier.size(16.dp), tint = Color.White.copy(alpha = 0.7f))
        }
        TextButton(onClick = onDelete) {
            SafaGlyph(SafaIconKind.Delete, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
        }
    }
}

/** بطاقة بمظهر موحّد لأقسام الاستوديو. */
@Composable
private fun PanelCard(content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f))
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f), RoundedCornerShape(18.dp))
    ) { content() }
}

private fun signedPercent(value: Float): String {
    val pct = (value * 100).toInt()
    return if (pct > 0) "+$pct٪" else "$pct٪"
}

/** كتابة نص في ملف اختاره المستخدم (تصدير البريست). */
private fun writeText(context: Context, uri: Uri, text: String): Boolean = try {
    context.contentResolver.openOutputStream(uri)?.use { out ->
        out.write(text.toByteArray(Charsets.UTF_8))
        out.flush()
    } != null
} catch (_: Exception) {
    false
}

/** قراءة نص من ملف (استيراد بريست). */
internal fun readText(context: Context, uri: Uri): String? = try {
    context.contentResolver.openInputStream(uri)?.use { input ->
        input.readBytes().toString(Charsets.UTF_8)
    }
} catch (_: Exception) {
    null
}
