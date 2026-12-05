package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.data.local.AppThemeMode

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

private val NexoLightMaterialScheme =
  lightColorScheme(
    primary = NexoLightColors.primary,
    onPrimary = NexoLightColors.onPrimary,
    primaryContainer = NexoLightColors.surfaceElevated,
    onPrimaryContainer = NexoLightColors.textPrimary,
    secondary = NexoLightColors.infoCyan,
    onSecondary = NexoLightColors.background,
    background = NexoLightColors.background,
    onBackground = NexoLightColors.textPrimary,
    surface = NexoLightColors.surface,
    onSurface = NexoLightColors.textPrimary,
    surfaceVariant = NexoLightColors.surfaceVariant,
    onSurfaceVariant = NexoLightColors.textSecondary,
    outline = NexoLightColors.borderSubtle,
    error = NexoLightColors.errorCoral,
    onError = NexoLightColors.onPrimary,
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
fun NexoDLTheme(
  themeMode: AppThemeMode = AppThemeMode.SYSTEM,
  content: @Composable () -> Unit,
) {
  val systemDark = isSystemInDarkTheme()
  val darkTheme = when (themeMode) {
    AppThemeMode.LIGHT -> false
    AppThemeMode.DARK -> true
    AppThemeMode.SYSTEM -> systemDark
  }

  val activeColors = if (darkTheme) NexoDarkColors else NexoLightColors
  val activeScheme = if (darkTheme) NexoDarkMaterialScheme else NexoLightMaterialScheme

  val view = LocalView.current
  if (!view.isInEditMode) {
    SideEffect {
      val window = (view.context as? Activity)?.window
      if (window != null) {
        WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
        WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !darkTheme
      }
    }
  }

  CompositionLocalProvider(LocalNexoColors provides activeColors) {
    MaterialTheme(
      colorScheme = activeScheme,
      typography = NexoTypography,
      shapes = NexoShapes,
      content = content,
    )
  }
}
