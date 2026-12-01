package com.example.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// BOOM Brand Palette — Electric Blue-Purple Gradients with Clean Cards
val BoomElectricBlue = Color(0xFF2563EB)
val BoomDeepCobalt = Color(0xFF1D4ED8)
val BoomRoyalViolet = Color(0xFF7C3AED)
val BoomNeonOrchid = Color(0xFFA78BFA)
val BoomSkyCyan = Color(0xFF38BDF8)

// Light Surface & Ink Tokens
val LightBackground = Color(0xFFF6F8FF)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceVariant = Color(0xFFEEF2FF)
val LightOutline = Color(0xFFDCE3F5)
val LightOnBackground = Color(0xFF0F172A)
val LightOnSurface = Color(0xFF1E293B)
val LightOnSurfaceVariant = Color(0xFF64748B)

// Dark Surface & Ink Tokens
val DarkBackground = Color(0xFF090D16)
val DarkSurface = Color(0xFF111827)
val DarkSurfaceElevated = Color(0xFF1A2338)
val DarkSurfaceVariant = Color(0xFF1E293B)
val DarkOutline = Color(0xFF2B3954)
val DarkOnBackground = Color(0xFFF1F5F9)
val DarkOnSurface = Color(0xFFE2E8F0)
val DarkOnSurfaceVariant = Color(0xFF94A3B8)
val DarkPrimary = Color(0xFF60A5FA)

// Semantic Status Colors
val StatusOnlineEmerald = Color(0xFF10B981)
val StatusWarningAmber = Color(0xFFF59E0B)
val StatusErrorRose = Color(0xFFEF4444)
val StatusEncryptedIndigo = Color(0xFF6366F1)

// Brand Gradients
val BoomPrimaryGradient = Brush.linearGradient(
    colors = listOf(BoomElectricBlue, BoomRoyalViolet)
)

val BoomHeaderGradientLight = Brush.linearGradient(
    colors = listOf(Color(0xFF1E40AF), Color(0xFF6D28D9))
)

val BoomHeaderGradientDark = Brush.linearGradient(
    colors = listOf(Color(0xFF172554), Color(0xFF3B0764))
)

val BoomCallBackgroundGradient = Brush.verticalGradient(
    colors = listOf(Color(0xFF0B1120), Color(0xFF1E1B4B), Color(0xFF090D16))
)
