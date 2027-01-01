package com.safa.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

// ===========================================================================
// مجموعة أيقونات صَفا — مرسومة بالكانفس على شبكة 24×24 بنفس روح المرجع:
// أشكال هندسية ناعمة الحواف، تتلوّن بتدرّج بنفسجي→وردي أو بلون صريح.
// ===========================================================================

enum class SafaIconKind {
    Play, Pause, Next, Previous, Shuffle, Repeat,
    Favorite, FavoriteBorder,
    Share, Volume, VolumeOff, Queue, Mic, Download, More,
    Back, Close, Search, Home, MusicNote, Album, Person,
    Sliders, Moon, Sun, Eq, Cast, Clock, Headphones,
    Image, Check, Delete, Info, Refresh, Add, Hidden, Visible,
    ChevronUp, ChevronDown, Folder, Upload, Radio,
    /** لوحة/فيدر — استوديو الريمكس */
    Remix,
    /** ويدجت الشاشة الرئيسية */
    Widget,
    /** تسجيل (REC) */
    Record
}

@Composable
fun SafaGlyph(kind: SafaIconKind, modifier: Modifier = Modifier, brush: Brush) {
    Canvas(modifier) { drawGlyph(kind, brush) }
}

@Composable
fun SafaGlyph(kind: SafaIconKind, modifier: Modifier = Modifier, tint: Color) {
    SafaGlyph(kind, modifier, Brush.linearGradient(listOf(tint, tint)))
}

/** أيقونة بتدرّج التمييز العمودي (بنفسجي→وردي في الثيم الافتراضي). */
@Composable
fun SafaGlyphGradient(kind: SafaIconKind, modifier: Modifier = Modifier) {
    SafaGlyph(kind, modifier, accentVerticalBrush())
}

/** بلاطة زجاجية داكنة بحدّ ملوّن وأيقونة متدرّجة في النص — مثل أيقونات المرجع. */
@Composable
fun GlassGlyphTile(
    kind: SafaIconKind,
    modifier: Modifier = Modifier,
    tileSize: Dp = 46.dp,
    glyphSize: Dp = 24.dp,
    onClick: (() -> Unit)? = null
) {
    val shape = RoundedCornerShape(tileSize * 0.32f)
    val surfaceAlpha = LocalSurfaceAlpha.current
    var mod = modifier.size(tileSize).clip(shape)
        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = surfaceAlpha * 0.85f))
        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), shape)
    if (onClick != null) mod = mod.clickable { onClick() }
    Box(mod, contentAlignment = Alignment.Center) {
        SafaGlyphGradient(kind, Modifier.size(glyphSize))
    }
}

private fun DrawScope.drawGlyph(kind: SafaIconKind, brush: Brush) {
    val s = size.minDimension / 24f
    drawContext.canvas.save()
    drawContext.canvas.scale(s, s)
    val stroke = Stroke(width = 1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val strokeBold = Stroke(width = 2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)

    fun line(x1: Float, y1: Float, x2: Float, y2: Float, w: Float = 1.9f) {
        drawLine(brush, Offset(x1, y1), Offset(x2, y2), w, StrokeCap.Round)
    }
    fun polyline(points: List<Pair<Float, Float>>, w: Float = 1.9f, close: Boolean = false) {
        val p = Path()
        points.forEachIndexed { i, (x, y) -> if (i == 0) p.moveTo(x, y) else p.lineTo(x, y) }
        if (close) p.close()
        drawPath(p, brush, style = Stroke(width = w, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    fun roundedRect(l: Float, t: Float, w: Float, h: Float, r: Float) {
        drawRoundRect(brush, Offset(l, t), Size(w, h), CornerRadius(r, r))
    }

    fun tri(points: List<Pair<Float, Float>>) {
        val p = Path()
        points.forEachIndexed { i, (x, y) -> if (i == 0) p.moveTo(x, y) else p.lineTo(x, y) }
        p.close()
        drawPath(p, brush)
    }

    when (kind) {
        SafaIconKind.Play -> {
            val p = Path().apply {
                moveTo(8.2f, 5.2f)
                quadraticBezierTo(7.6f, 4.4f, 8.4f, 4.6f)
                lineTo(18.6f, 10.9f)
                quadraticBezierTo(19.6f, 12f, 18.6f, 13.1f)
                lineTo(8.4f, 19.4f)
                quadraticBezierTo(7.6f, 19.6f, 8.2f, 18.8f)
                close()
            }
            drawPath(p, brush)
        }
        SafaIconKind.Pause -> {
            roundedRect(6.3f, 5f, 4.1f, 14f, 2f)
            roundedRect(13.6f, 5f, 4.1f, 14f, 2f)
        }
        SafaIconKind.Next -> {
            tri(listOf(6.8f to 5.6f, 17.2f to 11.1f, 17.2f to 12.9f, 6.8f to 18.4f))
            roundedRect(18.3f, 5.2f, 2.4f, 13.6f, 1.2f)
        }
        SafaIconKind.Previous -> {
            tri(listOf(17.2f to 5.6f, 6.8f to 11.1f, 6.8f to 12.9f, 17.2f to 18.4f))
            roundedRect(3.3f, 5.2f, 2.4f, 13.6f, 1.2f)
        }
        SafaIconKind.Shuffle -> {
            // مساران متقاطعان برؤوس أسهم يمين
            val p1 = Path().apply {
                moveTo(3.2f, 6f); lineTo(7.4f, 6f)
                quadraticBezierTo(9.6f, 6f, 11.2f, 8.1f)
                lineTo(16.4f, 14f); lineTo(20.2f, 14f)
            }
            drawPath(p1, brush, style = stroke)
            polyline(listOf(17.8f to 11.8f, 20.4f to 14f, 17.8f to 16.2f))
            val p2 = Path().apply {
                moveTo(3.2f, 18f); lineTo(7.4f, 18f)
                quadraticBezierTo(9.6f, 18f, 10.6f, 16.6f)
                lineTo(13.6f, 12.8f)
                quadraticBezierTo(14.6f, 10.6f, 16.4f, 10f)
                lineTo(20.2f, 10f)
            }
            drawPath(p2, brush, style = stroke)
            polyline(listOf(17.8f to 7.8f, 20.4f to 10f, 17.8f to 12.2f))
        }
        SafaIconKind.Repeat -> {
            val top = Path().apply {
                moveTo(5.2f, 9.8f)
                quadraticBezierTo(8f, 4.6f, 13f, 4.8f)
                quadraticBezierTo(16.6f, 5f, 18.6f, 7.8f)
            }
            drawPath(top, brush, style = stroke)
            polyline(listOf(15.6f to 6.6f, 18.6f to 7.8f, 16.2f to 10.6f))
            val bottom = Path().apply {
                moveTo(18.8f, 14.2f)
                quadraticBezierTo(16f, 19.4f, 11f, 19.2f)
                quadraticBezierTo(7.4f, 19f, 5.4f, 16.2f)
            }
            drawPath(bottom, brush, style = stroke)
            polyline(listOf(8.4f to 17.4f, 5.4f to 16.2f, 7.8f to 13.4f))
        }
        SafaIconKind.Favorite, SafaIconKind.FavoriteBorder -> {
            val p = Path().apply {
                moveTo(12f, 20.4f)
                cubicTo(6.2f, 16.6f, 4f, 13.9f, 4f, 10.3f)
                cubicTo(4f, 7.3f, 6.1f, 5.1f, 8.5f, 5.1f)
                cubicTo(10.1f, 5.1f, 11.4f, 6f, 12f, 7.1f)
                cubicTo(12.6f, 6f, 13.9f, 5.1f, 15.5f, 5.1f)
                cubicTo(17.9f, 5.1f, 20f, 7.3f, 20f, 10.3f)
                cubicTo(20f, 13.9f, 17.8f, 16.6f, 12f, 20.4f)
                close()
            }
            if (kind == SafaIconKind.Favorite) drawPath(p, brush)
            else drawPath(p, brush, style = stroke)
        }
        SafaIconKind.Share -> {
            line(12f, 13.8f, 12f, 4.2f, 2f)
            polyline(listOf(8.6f to 7.2f, 12f to 4.1f, 15.4f to 7.2f), 2f)
            val box = Path().apply {
                moveTo(6f, 11.2f); lineTo(6f, 19f)
                quadraticBezierTo(6f, 20.2f, 7.2f, 20.2f)
                lineTo(16.8f, 20.2f)
                quadraticBezierTo(18f, 20.2f, 18f, 19f)
                lineTo(18f, 11.2f)
            }
            drawPath(box, brush, style = stroke)
        }
        SafaIconKind.Volume -> {
            val sp = Path().apply {
                moveTo(3.6f, 9.4f); lineTo(7.6f, 9.4f); lineTo(13f, 5.2f)
                lineTo(13f, 18.8f); lineTo(7.6f, 14.6f); lineTo(3.6f, 14.6f); close()
            }
            drawPath(sp, brush)
            drawArc(brush, -48f, 96f, false, Offset(14.2f, 8.4f), Size(6f, 7.2f), style = stroke)
            drawArc(brush, -48f, 96f, false, Offset(15.6f, 5f), Size(9.4f, 14f), style = stroke)
        }
        SafaIconKind.VolumeOff -> {
            val sp = Path().apply {
                moveTo(3.6f, 9.4f); lineTo(7.6f, 9.4f); lineTo(13f, 5.2f)
                lineTo(13f, 18.8f); lineTo(7.6f, 14.6f); lineTo(3.6f, 14.6f); close()
            }
            drawPath(sp, brush)
            line(16f, 9.2f, 20.8f, 14.8f, 2.1f)
            line(20.8f, 9.2f, 16f, 14.8f, 2.1f)
        }
        SafaIconKind.Queue -> {
            line(4f, 6.5f, 19.5f, 6.5f)
            line(4f, 11f, 15f, 11f)
            // نوتة صغيرة تحت
            withTransform({ rotate(-18f, Offset(17.2f, 17.6f)) }) {
                drawOval(brush, Offset(14.9f, 16.1f), Size(4.6f, 3.2f))
            }
            val stem = Path().apply { moveTo(19.3f, 17.8f); lineTo(19.3f, 10.8f) }
            drawPath(stem, brush, style = stroke)
            val flag = Path().apply {
                moveTo(19.3f, 10.8f)
                quadraticBezierTo(17.6f, 11.4f, 16.6f, 12.8f)
            }
            drawPath(flag, brush, style = stroke)
        }
        SafaIconKind.Mic -> {
            roundedRect(9.4f, 3f, 5.2f, 10.4f, 2.6f)
            drawArc(brush, 0f, 180f, false, Offset(6.8f, 8.6f), Size(10.4f, 9.6f), style = stroke)
            line(12f, 18.2f, 12f, 20.8f, 2f)
            line(8.4f, 20.8f, 15.6f, 20.8f, 2f)
        }
        SafaIconKind.Download -> {
            line(12f, 4f, 12f, 14.6f, 2.1f)
            polyline(listOf(7.8f to 10.8f, 12f to 15f, 16.2f to 10.8f), 2.1f)
            val tray = Path().apply {
                moveTo(4.6f, 16.4f); lineTo(4.6f, 19.3f)
                quadraticBezierTo(4.6f, 20.4f, 5.7f, 20.4f)
                lineTo(18.3f, 20.4f)
                quadraticBezierTo(19.4f, 20.4f, 19.4f, 19.3f)
                lineTo(19.4f, 16.4f)
            }
            drawPath(tray, brush, style = stroke)
        }
        SafaIconKind.More -> {
            listOf(5.4f, 12f, 18.6f).forEach { cx ->
                drawCircle(brush, 1.95f, Offset(cx, 12f))
            }
        }
        SafaIconKind.Back -> {
            // سهم رجوع (في اتجاه بداية السطر — يمين في الواجهة العربية)
            line(4.6f, 12f, 19.2f, 12f, 2.1f)
            polyline(listOf(14.2f to 6.6f, 19.4f to 12f, 14.2f to 17.4f), 2.1f)
        }
        SafaIconKind.Close -> {
            line(6f, 6f, 18f, 18f, 2.2f)
            line(18f, 6f, 6f, 18f, 2.2f)
        }
        SafaIconKind.Search -> {
            drawCircle(brush, 6.1f, Offset(10.6f, 10.6f), style = strokeBold)
            line(15.1f, 15.1f, 20.4f, 20.4f, 2.4f)
        }
        SafaIconKind.Home -> {
            val p = Path().apply {
                moveTo(12f, 3.4f)
                lineTo(19.6f, 10.2f); lineTo(17.6f, 10.2f); lineTo(17.6f, 19.6f)
                lineTo(14.1f, 19.6f); lineTo(14.1f, 14.8f); lineTo(9.9f, 14.8f)
                lineTo(9.9f, 19.6f); lineTo(6.4f, 19.6f); lineTo(6.4f, 10.2f)
                lineTo(4.4f, 10.2f); close()
            }
            drawPath(p, brush)
        }
        SafaIconKind.MusicNote -> {
            // عتبتان + عارضة مائلة
            val beam = Path().apply {
                moveTo(9.2f, 6.4f); lineTo(20.6f, 4.2f)
                lineTo(20.6f, 8.4f); lineTo(9.2f, 10.6f); close()
            }
            drawPath(beam, brush)
            drawRoundRect(brush, Offset(8.8f, 6.2f), Size(2.1f, 11.6f), CornerRadius(1f, 1f))
            drawRoundRect(brush, Offset(20.2f, 4f), Size(2.1f, 11.6f), CornerRadius(1f, 1f))
            withTransform({ rotate(-16f, Offset(7.4f, 18.2f)) }) {
                drawOval(brush, Offset(4.6f, 16.4f), Size(5.6f, 3.9f))
            }
            withTransform({ rotate(-16f, Offset(18.8f, 16f)) }) {
                drawOval(brush, Offset(16f, 14.2f), Size(5.6f, 3.9f))
            }
        }
        SafaIconKind.Album -> {
            drawCircle(brush, 8.4f, Offset(12f, 12f), style = Stroke(width = 1.7f, cap = StrokeCap.Round))
            drawCircle(brush, 3.4f, Offset(12f, 12f), style = stroke)
            drawCircle(brush, 1.25f, Offset(12f, 12f))
        }
        SafaIconKind.Person -> {
            drawCircle(brush, 3.7f, Offset(12f, 8.2f))
            val p = Path().apply {
                moveTo(4.8f, 20f)
                quadraticBezierTo(5f, 14.2f, 12f, 14.2f)
                quadraticBezierTo(19f, 14.2f, 19.2f, 20f)
                close()
            }
            drawPath(p, brush)
        }
        SafaIconKind.Sliders -> {
            line(4f, 6f, 20f, 6f, 1.9f)
            line(4f, 12f, 20f, 12f, 1.9f)
            line(4f, 18f, 20f, 18f, 1.9f)
            drawCircle(brush, 2.25f, Offset(15f, 6f))
            drawCircle(brush, 2.25f, Offset(9f, 12f))
            drawCircle(brush, 2.25f, Offset(13.5f, 18f))
        }
        SafaIconKind.Moon -> {
            val p = Path()
            p.fillType = PathFillType.EvenOdd
            p.addOval(Rect(3.4f, 4f, 19.4f, 20f))
            p.addOval(Rect(9f, 2.6f, 22f, 15.6f))
            drawPath(p, brush)
        }
        SafaIconKind.Sun -> {
            drawCircle(brush, 3.3f, Offset(12f, 12f))
            for (i in 0 until 8) {
                val a = Math.toRadians(i * 45.0)
                val x1 = 12f + 5.1f * cos(a).toFloat()
                val y1 = 12f + 5.1f * sin(a).toFloat()
                val x2 = 12f + 7.5f * cos(a).toFloat()
                val y2 = 12f + 7.5f * sin(a).toFloat()
                drawLine(brush, Offset(x1, y1), Offset(x2, y2), 2f, StrokeCap.Round)
            }
        }
        SafaIconKind.Eq -> {
            val centers = listOf(4.5f, 8.3f, 12f, 15.7f, 19.5f)
            val hs = listOf(7.5f, 12.5f, 16f, 10.5f, 5.5f)
            centers.forEachIndexed { i, cx ->
                val h = hs[i]
                drawRoundRect(brush, Offset(cx - 1.15f, 12f - h / 2f), Size(2.3f, h), CornerRadius(1.15f, 1.15f))
            }
        }
        SafaIconKind.Cast -> {
            val screen = Path().apply {
                moveTo(4f, 6.5f); lineTo(20f, 6.5f)
                quadraticBezierTo(21f, 6.5f, 21f, 7.5f)
                lineTo(21f, 16.5f)
                quadraticBezierTo(21f, 17.5f, 20f, 17.5f)
                lineTo(12f, 17.5f)
            }
            drawPath(screen, brush, style = stroke)
            drawArc(brush, -90f, 90f, false, Offset(4.8f, 12.6f), Size(5.2f, 5.2f), style = stroke)
            drawArc(brush, -90f, 90f, false, Offset(4.4f, 9.6f), Size(9f, 9f), style = stroke)
            drawCircle(brush, 1.15f, Offset(7.4f, 17.6f))
        }
        SafaIconKind.Clock -> {
            drawCircle(brush, 8.5f, Offset(12f, 12f), style = stroke)
            line(12f, 12f, 12f, 7.6f, 2f)
            line(12f, 12f, 15.4f, 14f, 2f)
            // رأس سهم دوّار خفيف أعلى اليسار
            drawArc(brush, 150f, 62f, false, Offset(2.8f, 2.8f), Size(18.4f, 18.4f), style = Stroke(width = 1.7f, cap = StrokeCap.Round))
            polyline(listOf(3.4f to 9.8f, 5.1f to 7f, 7.9f to 9.2f), 1.7f)
        }
        SafaIconKind.Headphones -> {
            drawArc(brush, 180f, 180f, false, Offset(4.6f, 4.4f), Size(14.8f, 15f), style = Stroke(width = 2.1f, cap = StrokeCap.Round))
            roundedRect(4f, 12.4f, 3.6f, 6.2f, 1.6f)
            roundedRect(16.4f, 12.4f, 3.6f, 6.2f, 1.6f)
        }
        SafaIconKind.Image -> {
            val frame = Path().apply {
                moveTo(6.2f, 4.6f); lineTo(17.8f, 4.6f)
                quadraticBezierTo(19.4f, 4.6f, 19.4f, 6.2f)
                lineTo(19.4f, 17.8f)
                quadraticBezierTo(19.4f, 19.4f, 17.8f, 19.4f)
                lineTo(6.2f, 19.4f)
                quadraticBezierTo(4.6f, 19.4f, 4.6f, 17.8f)
                lineTo(4.6f, 6.2f)
                quadraticBezierTo(4.6f, 4.6f, 6.2f, 4.6f)
                close()
            }
            drawPath(frame, brush, style = stroke)
            drawCircle(brush, 1.45f, Offset(8.6f, 9.4f))
            polyline(listOf(5f to 17.2f, 9.6f to 11.8f, 12.4f to 15f, 14.8f to 12.4f, 19f to 17.2f), 1.8f)
        }
        SafaIconKind.Check -> {
            polyline(listOf(4.8f to 12.6f, 9.8f to 17.6f, 19.2f to 6.8f), 2.4f)
        }
        SafaIconKind.Delete -> {
            line(4.6f, 6.6f, 19.4f, 6.6f, 2f)
            val handle = Path().apply {
                moveTo(9.6f, 6.6f); lineTo(10.4f, 4.4f)
                quadraticBezierTo(10.6f, 3.8f, 11.2f, 3.8f)
                lineTo(12.8f, 3.8f)
                quadraticBezierTo(13.4f, 3.8f, 13.6f, 4.4f)
                lineTo(14.4f, 6.6f)
            }
            drawPath(handle, brush, style = stroke)
            val body = Path().apply {
                moveTo(6.2f, 6.6f); lineTo(7f, 19.2f)
                quadraticBezierTo(7.1f, 20.4f, 8.3f, 20.4f)
                lineTo(15.7f, 20.4f)
                quadraticBezierTo(16.9f, 20.4f, 17f, 19.2f)
                lineTo(17.8f, 6.6f)
            }
            drawPath(body, brush, style = stroke)
            line(10f, 10.2f, 10.3f, 17f, 1.8f)
            line(14f, 10.2f, 13.7f, 17f, 1.8f)
        }
        SafaIconKind.Hidden, SafaIconKind.Visible -> {
            val eye = Path().apply {
                moveTo(2.8f, 12f)
                quadraticBezierTo(12f, 2.4f, 21.2f, 12f)
                quadraticBezierTo(12f, 21.6f, 2.8f, 12f)
                close()
            }
            drawPath(eye, brush, style = stroke)
            drawCircle(brush, 2.8f, Offset(12f, 12f), style = stroke)
            if (kind == SafaIconKind.Hidden) line(4f, 20f, 20f, 4f, 2.4f)
        }
        SafaIconKind.Info -> {
            drawCircle(brush, 8.5f, Offset(12f, 12f), style = stroke)
            drawCircle(brush, 1.35f, Offset(12f, 8.1f))
            line(12f, 11.2f, 12f, 16.2f, 2.2f)
        }
        SafaIconKind.Refresh -> {
            drawArc(brush, -58f, 298f, false, Offset(5f, 5f), Size(14f, 14f), style = stroke)
            polyline(listOf(12.4f to 5f, 16.1f to 5.6f, 17f to 9.3f), 2f)
        }
        SafaIconKind.Add -> {
            line(12f, 5f, 12f, 19f, 2.2f)
            line(5f, 12f, 19f, 12f, 2.2f)
        }
        SafaIconKind.ChevronUp -> {
            polyline(listOf(5.5f to 14.5f, 12f to 7.8f, 18.5f to 14.5f), 2.3f)
        }
        SafaIconKind.ChevronDown -> {
            polyline(listOf(5.5f to 9.5f, 12f to 16.2f, 18.5f to 9.5f), 2.3f)
        }
        SafaIconKind.Folder -> {
            val p = Path().apply {
                moveTo(3.2f, 6.8f); lineTo(8.6f, 6.8f); lineTo(10.6f, 9f)
                lineTo(20.8f, 9f)
                quadraticBezierTo(21.4f, 9f, 21.4f, 9.8f)
                lineTo(21.4f, 17.6f)
                quadraticBezierTo(21.4f, 18.4f, 20.6f, 18.4f)
                lineTo(3.4f, 18.4f)
                quadraticBezierTo(2.6f, 18.4f, 2.6f, 17.6f)
                lineTo(2.6f, 7.6f)
                quadraticBezierTo(2.6f, 6.8f, 3.2f, 6.8f)
                close()
            }
            drawPath(p, brush, style = stroke)
            // نوتة موسيقية صغيرة جوه المجلد (هوية التطبيق)
            drawCircle(brush, 1.5f, Offset(10.2f, 15.2f))
            line(11.6f, 15.2f, 11.6f, 10.6f, 1.8f)
            polyline(listOf(11.6f to 10.6f, 14.6f to 11.6f), 1.8f)
        }
        SafaIconKind.Upload -> {
            line(12f, 16.5f, 12f, 4.8f, 2f)
            polyline(listOf(7f to 9.8f, 12f to 4.8f, 17f to 9.8f), 2f)
            polyline(
                listOf(4.5f to 13.8f, 4.5f to 19.3f, 19.5f to 19.3f, 19.5f to 13.8f),
                2f
            )
        }
        SafaIconKind.Remix -> {
            // ثلاث فيدرات رأسية بمقابض — رمز الخلط والريمكس
            line(6f, 4f, 6f, 20f, 1.7f)
            line(12f, 4f, 12f, 20f, 1.7f)
            line(18f, 4f, 18f, 20f, 1.7f)
            drawRoundRect(brush, Offset(4.3f, 7.4f), Size(3.4f, 3.4f), CornerRadius(1.2f, 1.2f))
            drawRoundRect(brush, Offset(10.3f, 12.6f), Size(3.4f, 3.4f), CornerRadius(1.2f, 1.2f))
            drawRoundRect(brush, Offset(16.3f, 5.4f), Size(3.4f, 3.4f), CornerRadius(1.2f, 1.2f))
        }
        SafaIconKind.Widget -> {
            // مربّع كبير + مربّعان صغيران = شكل الويدجت على الشاشة
            roundedRect(3.4f, 3.4f, 17.2f, 8f, 2.4f)
            roundedRect(3.4f, 13.4f, 8f, 7.2f, 2.2f)
            roundedRect(13.6f, 13.4f, 7f, 7.2f, 2.2f)
        }
        SafaIconKind.Record -> {
            drawCircle(brush, 7.4f, Offset(12f, 12f), style = stroke)
            drawCircle(brush, 3.6f, Offset(12f, 12f))
        }
        SafaIconKind.Radio -> {
            drawCircle(brush, 1.7f, Offset(12f, 12f))
            polyline(listOf(8.2f to 10.4f, 7f to 12f, 8.2f to 13.6f), 2f)
            polyline(listOf(15.8f to 10.4f, 17f to 12f, 15.8f to 13.6f), 2f)
            polyline(listOf(5.2f to 8.6f, 3.4f to 12f, 5.2f to 15.4f), 2f)
            polyline(listOf(18.8f to 8.6f, 20.6f to 12f, 18.8f to 15.4f), 2f)
        }
    }
    drawContext.canvas.restore()
}

