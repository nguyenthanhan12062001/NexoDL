package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.unit.dp

private val NexoDarkMaterialScheme =
  darkColorScheme(
    primary = NexoDarkColors.primary,
    onPrimary = NexoDarkColors.onPrimary,
    primaryContainer = NexoDarkColors.surfaceElevated,
    onPrimaryContainer = NexoDarkColors.textPrimary,
    secondary = NexoDarkColors.infoCyan,
    onSecondary = NexoDarkColors.background,
    background = NexoDarkColors.background,
    onBackground = NexoDarkColors.textPrimary,
    surface = NexoDarkColors.surface,
    onSurface = NexoDarkColors.textPrimary,
    surfaceVariant = NexoDarkColors.surfaceVariant,
    onSurfaceVariant = NexoDarkColors.textSecondary,
    outline = NexoDarkColors.borderSubtle,
    error = NexoDarkColors.errorCoral,
    onError = NexoDarkColors.onPrimary,
  )

val NexoShapes =
  Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
  )

object NexoTheme {
  val colors: NexoColors
    @Composable @ReadOnlyComposable get() = LocalNexoColors.current
}

@Composable
fun NexoDLTheme(content: @Composable () -> Unit) {
  CompositionLocalProvider(LocalNexoColors provides NexoDarkColors) {
    MaterialTheme(
      colorScheme = NexoDarkMaterialScheme,
      typography = NexoTypography,
      shapes = NexoShapes,
      content = content,
    )
  }
}
