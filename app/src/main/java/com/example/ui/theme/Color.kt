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
    background = Color(0xFF0A0A0C),
    surface = Color(0xFF121215),
    surfaceElevated = Color(0xFF19191E),
    surfaceVariant = Color(0xFF222229),
    borderSubtle = Color(0xFF272730),
    primary = Color(0xFFFF5500),
    primaryGlow = Color(0xFFFF7A33),
    onPrimary = Color(0xFFFFFFFF),
    textPrimary = Color(0xFFF6F6F8),
    textSecondary = Color(0xFFA1A1AA),
    textMuted = Color(0xFF6B6B76),
    infoCyan = Color(0xFF38BDF8),
    successEmerald = Color(0xFF22C55E),
    warningAmber = Color(0xFFF59E0B),
    errorCoral = Color(0xFFEF4444),
  )

val NexoLightColors =
  NexoColors(
    background = Color(0xFFF5F4F0),
    surface = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFECEAE3),
    surfaceVariant = Color(0xFFE2DFD6),
    borderSubtle = Color(0xFFD5D1C7),
    primary = Color(0xFFEA4C00),
    primaryGlow = Color(0xFFFF5500),
    onPrimary = Color(0xFFFFFFFF),
    textPrimary = Color(0xFF111113),
    textSecondary = Color(0xFF52525B),
    textMuted = Color(0xFF8A8A94),
    infoCyan = Color(0xFF0284C7),
    successEmerald = Color(0xFF16A34A),
    warningAmber = Color(0xFFD97706),
    errorCoral = Color(0xFFDC2626),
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
