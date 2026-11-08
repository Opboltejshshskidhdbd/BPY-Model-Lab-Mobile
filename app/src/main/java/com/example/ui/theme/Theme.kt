package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColorScheme = darkColorScheme(
  primary = BlenderOrange,
  onPrimary = Color.White,
  primaryContainer = BlenderOrangeDark,
  onPrimaryContainer = Color.White,
  secondary = NeonCyan,
  onSecondary = Color.Black,
  secondaryContainer = NeonCyanDark,
  onSecondaryContainer = Color.White,
  tertiary = ElectricIndigo,
  background = ObsidianDark,
  onBackground = TextPrimary,
  surface = SlateCard,
  onSurface = TextPrimary,
  surfaceVariant = SlateCardBorder,
  onSurfaceVariant = TextSecondary,
  error = ErrorRed,
  onError = Color.White,
)

private val LightColorScheme = darkColorScheme(
  primary = BlenderOrange,
  onPrimary = Color.White,
  primaryContainer = BlenderOrangeLight,
  onPrimaryContainer = Color.Black,
  secondary = NeonCyanDark,
  onSecondary = Color.White,
  background = Color(0xFF0F172A),
  onBackground = TextPrimary,
  surface = Color(0xFF1E293B),
  onSurface = TextPrimary,
  surfaceVariant = Color(0xFF334155),
  onSurfaceVariant = TextSecondary,
)

@Composable
fun BPyModelLabTheme(
  darkTheme: Boolean = true, // Default to rich cyber precision dark mode for 3D IDE
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

  MaterialTheme(
    colorScheme = colorScheme,
    typography = Typography,
    content = content,
  )
}
