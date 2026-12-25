package com.naoufel.guesstheplayer.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

private val PitchGreen = Color(0xFF35C759)
private val TrophyGold = Color(0xFFF2C94C)
private val NightPitch = Color(0xFF0B1F17)
private val CardGreen = Color(0xFF16382A)
private val SoftWhite = Color(0xFFF4F7F4)
private val MutedGreen = Color(0xFFA7C4B5)

private val GuessThePlayerColors = darkColorScheme(
    primary = PitchGreen,
    onPrimary = Color(0xFF06230F),
    secondary = TrophyGold,
    onSecondary = Color(0xFF2A1E00),
    background = NightPitch,
    onBackground = SoftWhite,
    surface = CardGreen,
    onSurface = SoftWhite,
    surfaceVariant = Color(0xFF1E4634),
    onSurfaceVariant = MutedGreen,
    outline = Color(0xFF3E6B55),
    error = Color(0xFFFF8A80),
    onError = Color(0xFF3B0000),
)

/**
 * سمة داكنة باتجاه من اليمين إلى اليسار، لأن واجهة اللعبة عربية بالكامل.
 */
@Composable
fun GuessThePlayerTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(colorScheme = GuessThePlayerColors) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background,
                content = content,
            )
        }
    }
}
