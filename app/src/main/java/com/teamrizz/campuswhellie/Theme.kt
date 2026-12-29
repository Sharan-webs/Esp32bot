package com.teamrizz.campuswhellie

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

val Poppins = FontFamily(
    Font(R.font.poppins_light, FontWeight.Light),
    Font(R.font.poppins_regular, FontWeight.Normal),
    Font(R.font.poppins_medium, FontWeight.Medium),
    Font(R.font.poppins_bold, FontWeight.Bold),
)

object Palette {
    val Bg = Color(0xFF000000)
    val Surface = Color(0xFF0D0F12)
    val Card = Color(0xFF15181C)
    val Line = Color(0xFF2A2F36)
    val Text = Color(0xFFF2F4F7)
    val Muted = Color(0xFF8E96A1)
    val Accent = Color(0xFF28E0FF)
    val Good = Color(0xFF2DD36F)
    val Bad = Color(0xFFFF5C5C)
    val Term = Color(0xFF21E06B)
}

private fun TextStyle.p() = copy(fontFamily = Poppins)

@Composable
fun WhellieTheme(content: @Composable () -> Unit) {
    val b = Typography()
    val typo = Typography(
        displayLarge = b.displayLarge.p(),
        displayMedium = b.displayMedium.p(),
        displaySmall = b.displaySmall.p(),
        headlineLarge = b.headlineLarge.p(),
        headlineMedium = b.headlineMedium.p(),
        headlineSmall = b.headlineSmall.p(),
        titleLarge = b.titleLarge.p(),
        titleMedium = b.titleMedium.p(),
        titleSmall = b.titleSmall.p(),
        bodyLarge = b.bodyLarge.p(),
        bodyMedium = b.bodyMedium.p(),
        bodySmall = b.bodySmall.p(),
        labelLarge = b.labelLarge.p(),
        labelMedium = b.labelMedium.p(),
        labelSmall = b.labelSmall.p(),
    )
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Palette.Accent,
            onPrimary = Color.Black,
            background = Palette.Bg,
            onBackground = Palette.Text,
            surface = Palette.Surface,
            onSurface = Palette.Text,
            surfaceVariant = Palette.Card,
            onSurfaceVariant = Palette.Muted,
            outline = Palette.Line,
            error = Palette.Bad,
        ),
        typography = typo,
        content = content,
    )
}
