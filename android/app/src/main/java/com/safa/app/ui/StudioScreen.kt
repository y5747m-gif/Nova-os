package com.safa.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * «الاستوديو» — تبويب جديد في التطبيق بيجمع أدوات المستخدم:
 * 1) استوديو الريمكس: اختيار أغنيتين والخلط اليدوي باللوحات.
 * 2) ويدجت الشاشة الرئيسية: تثبيت أي مقاس ويدجت بضغطة.
 */
@Composable
fun StudioScreen(vm: PlayerViewModel, modifier: Modifier = Modifier) {
    var tab by remember { mutableStateOf(0) }

    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StudioTab(
                label = "استوديو الريمكس",
                description = "لوحتان ولوحات لوب",
                active = tab == 0,
                modifier = Modifier.weight(1f)
            ) { tab = 0 }
            StudioTab(
                label = "ويدجت الشاشة",
                description = "٣ مقاسات",
                active = tab == 1,
                modifier = Modifier.weight(1f)
            ) { tab = 1 }
        }
        Box(Modifier.weight(1f)) {
            if (tab == 0) {
                RemixStudioContent(vm)
            } else {
                WidgetGalleryContent()
            }
        }
    }
}

@Composable
private fun StudioTab(
    label: String,
    description: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier
            .height(56.dp)
            .clip(shape)
            .background(
                if (active) accentBrush()
                else Brush.horizontalGradient(
                    listOf(
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
                    )
                )
            )
            .border(
                1.dp,
                if (active) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.12f),
                shape
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (active) {
                SafaGlyph(
                    if (label.contains("ريمكس")) SafaIconKind.Remix else SafaIconKind.Widget,
                    Modifier.size(18.dp), tint = Color.White
                )
                Box(Modifier.width(8.dp))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    label,
                    fontSize = 13.sp, fontWeight = FontWeight.Black,
                    color = if (active) Color.White else Color.White.copy(alpha = 0.85f)
                )
                Text(
                    description,
                    fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                    color = if (active) Color.White.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.5f)
                )
            }
        }
    }
}
