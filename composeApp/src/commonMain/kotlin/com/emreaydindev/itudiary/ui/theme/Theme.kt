package com.emreaydindev.itudiary.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.emreaydindev.itudiary.resources.Res
import com.emreaydindev.itudiary.resources.manrope_bold
import com.emreaydindev.itudiary.resources.manrope_medium
import com.emreaydindev.itudiary.resources.manrope_semibold
import org.jetbrains.compose.resources.Font

/** Black, warm greys and a single yellow. The yellow marks what matters now; nothing else has a colour. */
object Ink {
    val Black = Color(0xFF000000)
    val Yellow = Color(0xFFF6B93B)
    val Text = Color(0xFFF3EFE7)
    val Soft = Color(0xFFA8A297)
    val Faint = Color(0xFF6E6960)
    val Line = Color(0x1FFFF6E5)

    /** Glass: lit from above, like a pane on a dark table. */
    val GlassFill = Brush.verticalGradient(listOf(Color(0x1AFFF6E5), Color(0x0DFFF6E5)))
    val GlassEdge = Brush.verticalGradient(listOf(Color(0x38FFF6E5), Color(0x0FFFF6E5)))

    /** The bar floats over moving content, so it is denser than the cards. */
    val BarFill = Brush.verticalGradient(listOf(Color(0xE6262420), Color(0xE6151412)))
}

@Composable
private fun manrope() = FontFamily(
    Font(Res.font.manrope_medium, FontWeight.Medium),
    Font(Res.font.manrope_semibold, FontWeight.SemiBold),
    Font(Res.font.manrope_bold, FontWeight.Bold),
)

@Composable
fun DiaryTheme(content: @Composable () -> Unit) {
    val family = manrope()
    fun style(size: Int, line: Int, weight: FontWeight, spacing: Double = 0.0) = TextStyle(
        fontFamily = family, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = spacing.sp,
        // Lining, equal-width digits keep times and hours aligned.
        fontFeatureSettings = "tnum",
    )
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Ink.Yellow, onPrimary = Ink.Black,
            primaryContainer = Ink.Yellow, onPrimaryContainer = Ink.Black,
            secondary = Ink.Soft, onSecondary = Ink.Black,
            secondaryContainer = Color(0xFF3A3325), onSecondaryContainer = Ink.Text,
            tertiary = Ink.Yellow, onTertiary = Ink.Black,
            tertiaryContainer = Color(0xFF3A3325), onTertiaryContainer = Ink.Text,
            background = Ink.Black, onBackground = Ink.Text,
            surface = Ink.Black, onSurface = Ink.Text, onSurfaceVariant = Ink.Soft,
            surfaceVariant = Color(0xFF1D1B18), surfaceContainer = Color(0xFF161412),
            surfaceContainerHigh = Color(0xFF191714), surfaceContainerHighest = Color(0xFF24211D),
            outline = Ink.Faint, outlineVariant = Color(0xFF2C2924),
            error = Ink.Yellow, onError = Ink.Black,
        ),
        typography = Typography(
            headlineLarge = style(32, 38, FontWeight.Bold, -0.8),
            headlineMedium = style(24, 30, FontWeight.Bold, -0.4),
            titleLarge = style(20, 26, FontWeight.Bold, -0.2),
            titleMedium = style(16, 22, FontWeight.SemiBold),
            bodyLarge = style(16, 24, FontWeight.Medium),
            bodyMedium = style(14, 20, FontWeight.Medium),
            bodySmall = style(12, 17, FontWeight.Medium),
            labelLarge = style(14, 18, FontWeight.SemiBold),
            labelMedium = style(12, 16, FontWeight.SemiBold),
            labelSmall = style(11, 14, FontWeight.SemiBold),
        ),
        content = content,
    )
}
