package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
  primary = CrimsonPrimary,
  onPrimary = Color.White,
  primaryContainer = CrimsonContainer,
  onPrimaryContainer = OnCrimsonContainer,
  secondary = RoseSecondary,
  onSecondary = Color.White,
  secondaryContainer = RoseContainer,
  onSecondaryContainer = OnRoseContainer,
  tertiary = WarmGoldTertiary,
  onTertiary = Color.White,
  tertiaryContainer = WarmGoldContainer,
  background = SurfaceLight,
  onBackground = OnSurfaceLight,
  surface = SurfaceCardLight,
  onSurface = OnSurfaceLight,
  surfaceVariant = SurfaceVariantLight,
  onSurfaceVariant = OnSurfaceVariantLight,
  outline = OutlineLight,
  error = Color(0xFFBA1A1A),
  onError = Color.White,
)

private val DarkColorScheme = darkColorScheme(
  primary = Color(0xFFFF897D),
  onPrimary = Color(0xFF690005),
  primaryContainer = Color(0xFF93000A),
  onPrimaryContainer = Color(0xFFFFDAD6),
  secondary = Color(0xFFFFB3B4),
  onSecondary = Color(0xFF5F121D),
  secondaryContainer = Color(0xFF7D2932),
  onSecondaryContainer = Color(0xFFFFDAD9),
  tertiary = Color(0xFFF3BF60),
  background = SurfaceDark,
  onBackground = OnSurfaceDark,
  surface = SurfaceCardDark,
  onSurface = OnSurfaceDark,
  surfaceVariant = SurfaceVariantDark,
  onSurfaceVariant = OnSurfaceVariantDark,
  outline = Color(0xFF534343),
)

val BloodConnectShapes = Shapes(
  extraSmall = RoundedCornerShape(8.dp),
  small = RoundedCornerShape(12.dp),
  medium = RoundedCornerShape(16.dp),
  large = RoundedCornerShape(22.dp),
  extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun MyApplicationTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
  MaterialTheme(
    colorScheme = colorScheme,
    typography = Typography,
    shapes = BloodConnectShapes,
    content = content,
  )
}
