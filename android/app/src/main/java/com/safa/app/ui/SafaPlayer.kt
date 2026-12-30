package com.safa.app.ui

import android.content.Context
import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import java.io.File

/** أوضاع المشغّلة الثلاثة — التبديل فوري وبنفس الموضع. */
enum class PlayerMode(val label: String, val icon: ImageVector) {
    ORIGINAL("الأصلية", Icons.Filled.MusicNote),
    VOCALS("الصوت بس", Icons.Filled.Mic),
    MUSIC("الموسيقى بس", Icons.Filled.GraphicEq)
}

/**
 * مشغّلة ثلاثية متزامنة: 3 نسخ ExoPlayer (أصلي / صوت / موسيقى).
 * التبديل بينهم فوري ويكمل من نفس الثانية بالظبط — عشان تسمع الفرق لحظياً.
 */
class SafaPlayer(context: Context) {

    private val players: Map<PlayerMode, ExoPlayer> = PlayerMode.values().associateWith {
        ExoPlayer.Builder(context.applicationContext).build()
    }

    var mode: PlayerMode = PlayerMode.ORIGINAL
        private set

    /** الأوضاع اللي ليها مصدر صوت فعلياً (بتتحدد في setSources). */
    private var availableModesInternal: Set<PlayerMode> = setOf(PlayerMode.ORIGINAL)

    private var onPlayingChanged: ((Boolean) -> Unit)? = null
    private var onEnded: (() -> Unit)? = null

    init {
        players.values.forEach { p ->
            p.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_ENDED) onEnded?.invoke()
                }
            })
        }
    }

    fun setOnPlayingChanged(cb: (Boolean) -> Unit) { onPlayingChanged = cb }
    fun setOnEnded(cb: () -> Unit) { onEnded = cb }

    /** تحميل المسارات (ملفات محلية أو URLs). أي مسار null يُستبعد من التبديل. */
    fun setSources(
        original: String?,
        vocals: String?,
        music: String?,
        startMode: PlayerMode = PlayerMode.ORIGINAL
    ) {
        pauseAll()
        val map = mapOf(
            PlayerMode.ORIGINAL to original,
            PlayerMode.VOCALS to vocals,
            PlayerMode.MUSIC to music
        )
        map.forEach { (m, src) ->
            val p = players[m]!!
            if (src.isNullOrBlank()) {
                p.clearMediaItems()
            } else {
                val item = if (src.startsWith("content://") || src.startsWith("file://")) {
                    MediaItem.fromUri(Uri.parse(src))
                } else if (File(src).exists()) {
                    MediaItem.fromUri(Uri.fromFile(File(src)))
                } else {
                    MediaItem.fromUri(src) // URL مباشر
                }
                p.setMediaItem(item)
                p.prepare()
            }
        }
        availableModesInternal = map.filterValues { !it.isNullOrBlank() }.keys.toSet()
        // صفّي المواضع على صفر واختر الوضع الابتدائي
        players.values.forEach { it.seekTo(0) }
        mode = if (map[startMode].isNullOrBlank()) PlayerMode.ORIGINAL else startMode
    }

    fun availableModes(): Set<PlayerMode> = availableModesInternal

    fun activePlayer(): ExoPlayer = players[mode]!!

    fun isPlaying(): Boolean = activePlayer().isPlaying

    fun currentPosition(): Long = activePlayer().currentPosition

    fun duration(): Long = activePlayer().duration
        .takeIf { it > 0 && it != C.TIME_UNSET } ?: 0L

    fun play() {
        activePlayer().play()
        onPlayingChanged?.invoke(true)
    }

    fun pause() {
        activePlayer().pause()
        onPlayingChanged?.invoke(false)
    }

    fun toggle() = if (isPlaying()) pause() else play()

    fun seekTo(positionMs: Long) {
        players.values.forEach { p ->
            try { p.seekTo(positionMs.coerceAtLeast(0)) } catch (_: Exception) {}
        }
    }

    fun skipBy(deltaMs: Long) {
        val target = (currentPosition() + deltaMs).coerceAtLeast(0)
        val dur = duration()
        seekTo(if (dur > 0) target.coerceAtMost(dur) else target)
    }

    fun setSpeed(rate: Float) {
        players.values.forEach { it.setPlaybackSpeed(rate) }
    }

    /**
     * التبديل الفوري لوضع تاني — نفس الموضع، ونفس حالة التشغيل.
     * دي أهم لحظة في المنتج: المستخدم يسمع الموسيقى تختفي وهو شغال.
     */
    fun switchMode(newMode: PlayerMode) {
        if (newMode == mode) return
        if (!availableModesInternal.contains(newMode)) return
        val pos = currentPosition()
        val wasPlaying = isPlaying()
        val rate = activePlayer().playbackParameters.speed

        pauseAll()
        val target = players[newMode]!!
        try { target.seekTo(pos) } catch (_: Exception) {}
        target.setPlaybackSpeed(rate)
        mode = newMode
        if (wasPlaying) {
            target.play()
            onPlayingChanged?.invoke(true)
        }
    }

    fun pauseAll() {
        players.values.forEach { try { it.pause() } catch (_: Exception) {} }
        onPlayingChanged?.invoke(false)
    }

    fun release() {
        players.values.forEach { try { it.release() } catch (_: Exception) {} }
    }
}
