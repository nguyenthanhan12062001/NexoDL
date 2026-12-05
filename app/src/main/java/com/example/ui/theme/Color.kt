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
    background = Color(0xFF070709),
    surface = Color(0xFF111118),
    surfaceElevated = Color(0xFF1A1A26),
    surfaceVariant = Color(0xFF232333),
    borderSubtle = Color(0xFF2C2C3D),
    primary = Color(0xFF7C5CFF),
    primaryGlow = Color(0xFF9B82FF),
    onPrimary = Color(0xFFFFFFFF),
    textPrimary = Color(0xFFF8F9FC),
    textSecondary = Color(0xFFB8BACB),
    textMuted = Color(0xFF7A7C92),
    infoCyan = Color(0xFF38BDF8),
    successEmerald = Color(0xFF34D399),
    warningAmber = Color(0xFFFBBF24),
    errorCoral = Color(0xFFF87171),
  )

val NexoLightColors =
  NexoColors(
    background = Color(0xFFF6F8FC),
    surface = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFEDF1F8),
    surfaceVariant = Color(0xFFE2E7F0),
    borderSubtle = Color(0xFFD6DCE7),
    primary = Color(0xFF6C4CE8),
    primaryGlow = Color(0xFF5B3BD6),
    onPrimary = Color(0xFFFFFFFF),
    textPrimary = Color(0xFF111827),
    textSecondary = Color(0xFF4B5563),
    textMuted = Color(0xFF888CA0),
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
