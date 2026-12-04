package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.sonic.core.ButtonShapeStyle
import com.example.sonic.core.StudioFontFamily
import com.example.sonic.core.StudioThemeConfig
import com.example.sonic.core.ThemePreset

val SpaceGroteskFontFamily = FontFamily(Font(R.font.space_grotesk, FontWeight.Normal))
val PlusJakartaFontFamily = FontFamily(Font(R.font.plus_jakarta_sans, FontWeight.Normal))
val InterFontFamily = FontFamily(Font(R.font.inter, FontWeight.Normal))
val JetBrainsMonoFontFamily = FontFamily(Font(R.font.jetbrains_mono, FontWeight.Normal))

val LocalStudioThemeConfig = staticCompositionLocalOf { StudioThemeConfig() }

fun StudioFontFamily.toComposeFontFamily(): FontFamily = when (this) {
  StudioFontFamily.SPACE_GROTESK -> SpaceGroteskFontFamily
  StudioFontFamily.PLUS_JAKARTA -> PlusJakartaFontFamily
  StudioFontFamily.INTER -> InterFontFamily
  StudioFontFamily.JETBRAINS_MONO -> JetBrainsMonoFontFamily
  StudioFontFamily.SYSTEM_DEFAULT -> FontFamily.Default
}

@Composable
fun SonicStudioTheme(
  config: StudioThemeConfig = StudioThemeConfig(),
  content: @Composable () -> Unit
) {
  val context = LocalContext.current
  val sysDark = isSystemInDarkTheme()

  val primary = Color(config.primaryHex)
  val secondary = Color(config.secondaryHex)
  val background = Color(config.backgroundHex)
  val surface = Color(config.surfaceHex)
  val textColor = Color(config.textHex)
  val accent = Color(config.accentHex)
  val border = Color(config.borderHex)
  val isLightBg = background.luminance() > 0.45f

  val colorScheme = when {
    config.preset == ThemePreset.MATERIAL_DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
      if (sysDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }
    isLightBg -> lightColorScheme(
      primary = primary,
      onPrimary = Color.White,
      secondary = secondary,
      onSecondary = Color.White,
      tertiary = accent,
      background = background,
      onBackground = textColor,
      surface = surface,
      onSurface = textColor,
      surfaceVariant = surface.copy(alpha = 0.88f),
      onSurfaceVariant = textColor.copy(alpha = 0.72f),
      outline = border,
      error = Color(0xFFDC2626),
      onError = Color.White
    )
    else -> darkColorScheme(
      primary = primary,
      onPrimary = Color(0xFF041218),
      secondary = secondary,
      onSecondary = Color(0xFF04140B),
      tertiary = accent,
      background = background,
      onBackground = textColor,
      surface = surface,
      onSurface = textColor,
      surfaceVariant = Color(0xFF1D2740),
      onSurfaceVariant = textColor.copy(alpha = 0.76f),
      outline = border,
      error = Color(0xFFEF4444),
      onError = Color.White
    )
  }

  val radius = when (config.buttonShape) {
    ButtonShapeStyle.SQUARE -> 4.dp
    ButtonShapeStyle.ROUNDED -> config.cornerRadiusDp.coerceIn(4f, 32f).dp
    ButtonShapeStyle.CIRCULAR -> 28.dp
  }
  val shapes = Shapes(
    extraSmall = RoundedCornerShape((radius.value * 0.5f).dp),
    small = RoundedCornerShape((radius.value * 0.75f).dp),
    medium = RoundedCornerShape(radius),
    large = RoundedCornerShape((radius.value * 1.25f).coerceAtMost(32f).dp),
    extraLarge = RoundedCornerShape(28.dp)
  )

  val bodyFont = config.fontFamily.toComposeFontFamily()
  val scale = config.fontSizeScale.coerceIn(0.8f, 1.35f)
  val baseWeight = if (config.fontWeightBold) FontWeight.SemiBold else FontWeight.Normal
  val lineMult = config.lineSpacingMultiplier.coerceIn(1.0f, 1.6f)

  val typography = Typography(
    displaySmall = TextStyle(
      fontFamily = SpaceGroteskFontFamily,
      fontWeight = FontWeight.Bold,
      fontSize = (28f * scale).sp,
      lineHeight = (34f * scale * (lineMult / 1.2f)).sp
    ),
    headlineSmall = TextStyle(
      fontFamily = SpaceGroteskFontFamily,
      fontWeight = FontWeight.Bold,
      fontSize = (22f * scale).sp,
      lineHeight = (28f * scale * (lineMult / 1.2f)).sp
    ),
    titleLarge = TextStyle(
      fontFamily = SpaceGroteskFontFamily,
      fontWeight = FontWeight.SemiBold,
      fontSize = (18f * scale).sp,
      lineHeight = (24f * scale * (lineMult / 1.2f)).sp
    ),
    titleMedium = TextStyle(
      fontFamily = bodyFont,
      fontWeight = FontWeight.SemiBold,
      fontSize = (15f * scale).sp,
      lineHeight = (20f * scale * (lineMult / 1.2f)).sp
    ),
    bodyLarge = TextStyle(
      fontFamily = bodyFont,
      fontWeight = baseWeight,
      fontSize = (14.5f * scale).sp,
      lineHeight = (20f * scale * (lineMult / 1.2f)).sp
    ),
    bodyMedium = TextStyle(
      fontFamily = bodyFont,
      fontWeight = baseWeight,
      fontSize = (13f * scale).sp,
      lineHeight = (18f * scale * (lineMult / 1.2f)).sp
    ),
    labelMedium = TextStyle(
      fontFamily = JetBrainsMonoFontFamily,
      fontWeight = FontWeight.Medium,
      fontSize = (11.5f * scale).sp,
      lineHeight = (15f * scale).sp
    ),
    labelSmall = TextStyle(
      fontFamily = JetBrainsMonoFontFamily,
      fontWeight = FontWeight.Medium,
      fontSize = (10.5f * scale).sp,
      lineHeight = (14f * scale).sp
    )
  )

  CompositionLocalProvider(LocalStudioThemeConfig provides config) {
    MaterialTheme(
      colorScheme = colorScheme,
      shapes = shapes,
      typography = typography,
      content = content
    )
  }
}
