package com.naoufel.guesstheplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** ألوان الزجاج السائل: أسطح شفافة فوق خلفية متدرجة مضيئة. */
internal object Glass {
    val fill = Color.White.copy(alpha = 0.08f)
    val fillStrong = Color.White.copy(alpha = 0.14f)
    val border = Color.White.copy(alpha = 0.22f)
    val highlight = Color.White.copy(alpha = 0.35f)
}

private val GuessThePlayerColors = darkColorScheme(
    primary = Color(0xFF30D158),
    onPrimary = Color(0xFF04150A),
    secondary = Color(0xFFFFD60A),
    onSecondary = Color(0xFF2A1E00),
    background = Color(0xFF06110D),
    onBackground = Color(0xFFF5F7F5),
    surface = Color(0xFF12241B),
    onSurface = Color(0xFFF5F7F5),
    surfaceVariant = Color(0xFF1C3328),
    onSurfaceVariant = Color(0xFFB9CFC2),
    outline = Color(0xFF4A6B5A),
    error = Color(0xFFFF8A80),
    onError = Color(0xFF3B0000),
)

/**
 * سمة Liquid Glass: خلفية متدرجة عميقة مع توهجات ملونة مموهة تظهر
 * الأسطح الزجاجية الشفافة فوقها، واتجاه من اليمين إلى اليسار.
 */
@Composable
fun GuessThePlayerTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(colorScheme = GuessThePlayerColors) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color(0xFF0A2E22),
                                Color(0xFF06110D),
                                Color(0xFF0B1A2E),
                            ),
                        ),
                    ),
            ) {
                Box(
                    Modifier
                        .offset(x = (-70).dp, y = (-90).dp)
                        .size(280.dp)
                        .blur(90.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF30D158).copy(alpha = 0.35f)),
                )
                Box(
                    Modifier
                        .offset(x = 240.dp, y = 420.dp)
                        .size(260.dp)
                        .blur(100.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF0A84FF).copy(alpha = 0.28f)),
                )
                Box(
                    Modifier
                        .offset(x = (-60).dp, y = 640.dp)
                        .size(220.dp)
                        .blur(100.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFFFD60A).copy(alpha = 0.16f)),
                )
                content()
            }
        }
    }
}
