package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

/**
 * One composed scheme, not a mechanically inverted pair. Both the app
 * ground and the surfaces are warm charcoal; the only cool notes are the
 * signal hues, which exist to report machine state.
 *
 * Every saturated role pairs with InkOnPigment so a filled surface always
 * carries ink, never white.
 */
private val DarkColorScheme = darkColorScheme(
  primary = BlenderOrange,
  onPrimary = InkOnPigment,
  primaryContainer = BlenderOrangeDark,
  onPrimaryContainer = InkOnPigment,
  secondary = SignalCyan,
  onSecondary = InkOnPigment,
  secondaryContainer = SignalCyanDeep,
  onSecondaryContainer = InkOnPigment,
  tertiary = ElectricIndigo,
  onTertiary = InkOnPigment,
  background = ObsidianGround,
  onBackground = TextPrimary,
  surface = PanelCharcoal,
  onSurface = TextPrimary,
  surfaceVariant = HairlineUmber,
  onSurfaceVariant = TextSecondary,
  error = ErrorRed,
  onError = InkOnPigment,
)

/**
 * The alternate scheme is still a dark room — the app is a tool for
 * looking at models, and a bright sheet would fight the viewport.
 * It is composed separately, not inverted.
 */
private val AlternateColorScheme = darkColorScheme(
  primary = BlenderOrange,
  onPrimary = InkOnPigment,
  primaryContainer = BlenderOrangeLight,
  onPrimaryContainer = InkOnPigment,
  secondary = SignalCyanDeep,
  onSecondary = InkOnPigment,
  tertiary = ElectricIndigo,
  onTertiary = InkOnPigment,
  background = ObsidianGround,
  onBackground = TextPrimary,
  surface = PanelCharcoal,
  onSurface = TextPrimary,
  surfaceVariant = PanelRaised,
  onSurfaceVariant = TextSecondary,
  error = ErrorRed,
  onError = InkOnPigment,
)

@Composable
fun BPyModelLabTheme(
  darkTheme: Boolean = true, // Default to rich atelier dark mode for the 3D workbench
  content: @Composable () -> Unit
) {
  val colorScheme = if (darkTheme) DarkColorScheme else AlternateColorScheme

  MaterialTheme(
    colorScheme = colorScheme,
    typography = Typography,
    content = content,
  )
}
