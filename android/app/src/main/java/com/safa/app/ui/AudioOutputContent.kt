package com.safa.app.ui

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.AudioAttributes
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** لا نحتاج Bluetooth permission: نسأل نظام الصوت عن مخرج الوسائط، لا نمسح الأجهزة المجاورة. */
internal data class AudioOutput(val id: Int, val type: Int, val name: String) {
    val label: String get() = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "مكبّر صوت الهاتف"
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "سماعة المكالمات في الهاتف"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> "سماعة سلكية"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "سماعة أو مكبّر بلوتوث"
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET -> "سماعة بلوتوث"
        AudioDeviceInfo.TYPE_BLE_SPEAKER -> "مكبّر بلوتوث"
        AudioDeviceInfo.TYPE_HEARING_AID -> "مساعدة سمعية"
        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_ACCESSORY -> "سماعة أو جهاز USB"
        AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_HDMI_ARC,
        AudioDeviceInfo.TYPE_HDMI_EARC -> "شاشة أو مكبّر HDMI"
        AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_LINE_DIGITAL -> "مخرج صوت خارجي"
        else -> "جهاز صوت آخر"
    }
    val icon: SafaIconKind get() = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE,
        AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_HDMI,
        AudioDeviceInfo.TYPE_HDMI_ARC, AudioDeviceInfo.TYPE_HDMI_EARC -> SafaIconKind.Volume
        else -> SafaIconKind.Headphones
    }
}

internal data class AudioOutputs(
    val routed: List<AudioOutput>,
    val connected: List<AudioOutput>,
    /** قبل Android 13 تتوفر الأجهزة المتصلة فقط، وليس المسار المستخدم بالضبط. */
    val routeKnown: Boolean
)

internal object AudioOutputMonitor {
    fun read(manager: AudioManager): AudioOutputs {
        val connected = runCatching {
            manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.asOutput() }
        }.getOrDefault(emptyList())
        val routed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                manager.getAudioDevicesForAttributes(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
                ).map { it.asOutput() }
            }.getOrDefault(emptyList())
        } else emptyList()
        return AudioOutputs(
            routed = routed.distinctBy { it.id },
            connected = connected.distinctBy { it.id },
            routeKnown = routed.isNotEmpty()
        )
    }

    private fun AudioDeviceInfo.asOutput(): AudioOutput = AudioOutput(
        id = id, type = type,
        name = runCatching { productName?.toString().orEmpty() }.getOrDefault("")
    )
}

/** يعمل فقط والشيت/قسم الإعدادات ظاهر؛ callback يتوقف تلقائياً عند الخروج. */
@Composable
fun AudioOutputContent(showTitle: Boolean = true) {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    var outputs by remember(manager) { mutableStateOf(AudioOutputMonitor.read(manager)) }

    DisposableEffect(manager) {
        val handler = Handler(Looper.getMainLooper())
        fun refresh() { outputs = AudioOutputMonitor.read(manager) }
        val deviceCallback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = refresh()
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = refresh()
        }
        val playbackCallback = object : AudioManager.AudioPlaybackCallback() {
            override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) = refresh()
        }
        manager.registerAudioDeviceCallback(deviceCallback, handler)
        manager.registerAudioPlaybackCallback(playbackCallback, handler)
        refresh()
        onDispose {
            manager.unregisterAudioDeviceCallback(deviceCallback)
            manager.unregisterAudioPlaybackCallback(playbackCallback)
        }
    }

    Column(
        Modifier.fillMaxWidth()
            .then(if (showTitle) Modifier.navigationBarsPadding() else Modifier)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        if (showTitle) {
            Text("مخرج الصوت", fontSize = 21.sp, fontWeight = FontWeight.Black, color = Color.White)
            Spacer(Modifier.size(8.dp))
        }
        when {
            outputs.routeKnown -> {
                Text(
                    "مسار الموسيقى الحالي حسب نظام أندرويد:", fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                outputs.routed.forEach { OutputDeviceRow(it, active = true) }
                val others = outputs.connected.filter { connected ->
                    outputs.routed.none { it.id == connected.id } &&
                        connected.type != AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                }
                if (others.isNotEmpty()) {
                    Text("مخارج متصلة أخرى", fontSize = 13.sp, color = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.padding(top = 10.dp))
                    others.forEach { OutputDeviceRow(it, active = false) }
                }
            }
            outputs.connected.isNotEmpty() -> {
                Text(
                    "المخارج المتصلة: إصدار أندرويد ده لا يحدد لنا أي مخرج شغال فعلاً. " +
                        "لو فيه سماعة ومكبّر متصلين، راجع لوحة الوسائط في الهاتف.",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                outputs.connected.forEach { OutputDeviceRow(it, active = false) }
            }
            else -> Text(
                "تعذّر قراءة مخرج الصوت حالياً. جرّب فتح إعدادات الصوت في الهاتف.",
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
        Text(
            "للتبديل بين الأجهزة استخدم لوحة إخراج الوسائط في أندرويد؛ التطبيق يعرض الحالة ولا يغيّر المسار من تلقاء نفسه.",
            fontSize = 12.sp, color = Color.White.copy(alpha = 0.55f),
            modifier = Modifier.padding(top = 12.dp, bottom = 6.dp)
        )
    }
}

@Composable
private fun OutputDeviceRow(device: AudioOutput, active: Boolean) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = LocalSurfaceAlpha.current))
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SafaGlyph(
            device.icon, Modifier.size(25.dp),
            tint = if (active) MaterialTheme.colorScheme.tertiary else Color.White.copy(alpha = 0.6f)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(device.label, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White)
            if (device.name.isNotBlank() && device.name != device.label) {
                Text(
                    device.name, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (active) Text("نشط", fontSize = 12.sp, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.tertiary)
    }
}
