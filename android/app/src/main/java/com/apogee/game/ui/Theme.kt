package com.apogee.game.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.apogee.game.R

object Pal {
    val bg = Color(0xFF0B1820)
    val top = Color(0xFF0E1F28)
    val panel = Color(0xFF12252F)
    val panel2 = Color(0xFF183240)
    val line = Color(0xFF24424F)
    val ink = Color(0xFFE8F1F2)
    val dim = Color(0xFF8AA3AE)
    val accent = Color(0xFFFF5A36)
    val accentDark = Color(0xFFB8381C)
    val sky = Color(0xFF7CC4FF)
    val gold = Color(0xFFFFD34A)
    val good = Color(0xFF6FDC8C)
    val bad = Color(0xFFFF6B6B)
    val hud = Color(0xB8081016)
    val hudLine = Color(0x2E7CC4FF)
}

val Display = FontFamily(
    Font(R.font.bigshoulders_bold, FontWeight.Bold),
    Font(R.font.bigshoulders_extrabold, FontWeight.ExtraBold),
)
val Body = FontFamily(
    Font(R.font.barlow_regular, FontWeight.Normal),
    Font(R.font.barlow_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_bold, FontWeight.Bold),
)

object Type {
    val hero = TextStyle(fontFamily = Display, fontWeight = FontWeight.ExtraBold, fontSize = 40.sp, lineHeight = 42.sp, color = Pal.ink)
    val title = TextStyle(fontFamily = Display, fontWeight = FontWeight.ExtraBold, fontSize = 30.sp, lineHeight = 32.sp, color = Pal.ink)
    val h3 = TextStyle(fontFamily = Display, fontWeight = FontWeight.ExtraBold, fontSize = 21.sp, lineHeight = 24.sp, color = Pal.ink)
    val num = TextStyle(fontFamily = Display, fontWeight = FontWeight.ExtraBold, fontSize = 28.sp, lineHeight = 30.sp, color = Pal.ink)
    val body = TextStyle(fontFamily = Body, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 22.sp, color = Pal.ink)
    val small = TextStyle(fontFamily = Body, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 19.sp, color = Pal.dim)
    val label = TextStyle(fontFamily = Body, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp, color = Pal.ink)
    val button = TextStyle(fontFamily = Body, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 18.sp, color = Pal.ink)
}

@Composable
fun ApogeeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Pal.accent, onPrimary = Color.White, secondary = Pal.sky, background = Pal.bg, surface = Pal.panel,
            onSurface = Pal.ink, onBackground = Pal.ink, surfaceVariant = Pal.panel2, outline = Pal.line,
        ),
        typography = Typography(bodyLarge = Type.body, bodyMedium = Type.small, labelLarge = Type.button, titleLarge = Type.title),
        content = content,
    )
}
