package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class NexoColors(
  val background: Color,
  val surface: Color,
  val surfaceElevated: Color,
  val surfaceVariant: Color,
  val borderSubtle: Color,
  val primary: Color,
  val primaryGlow: Color,
  val onPrimary: Color,
  val textPrimary: Color,
  val textSecondary: Color,
  val textMuted: Color,
  val infoCyan: Color,
  val successEmerald: Color,
  val warningAmber: Color,
  val errorCoral: Color,
)

val NexoDarkColors =
  NexoColors(
    background = Color(0xFF0D0D14),
    surface = Color(0xFF151521),
    surfaceElevated = Color(0xFF1E1D2E),
    surfaceVariant = Color(0xFF252438),
    borderSubtle = Color(0xFF32304B),
    primary = Color(0xFF7C5CFF),
    primaryGlow = Color(0xFF9B82FF),
    onPrimary = Color(0xFFFFFFFF),
    textPrimary = Color(0xFFF3F4F8),
    textSecondary = Color(0xFFB4B6C8),
    textMuted = Color(0xFF7B7D94),
    infoCyan = Color(0xFF38BDF8),
    successEmerald = Color(0xFF22C55E),
    warningAmber = Color(0xFFFBBF24),
    errorCoral = Color(0xFFEF4444),
  )

object NexoSpacing {
  val xxs = 4.dp
  val xs = 8.dp
  val sm = 12.dp
  val md = 16.dp
  val lg = 20.dp
  val xl = 24.dp
  val xxl = 32.dp
}

val LocalNexoColors = staticCompositionLocalOf { NexoDarkColors }
