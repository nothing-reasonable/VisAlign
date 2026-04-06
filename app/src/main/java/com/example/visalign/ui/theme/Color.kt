/**
 * Color.kt — Centralized color tokens for both dark and light themes.
 *
 * Zinc grays provide neutral backgrounds; Cyan/Blue accents provide brand identity.
 * The light palette mirrors the dark one but with inverted luminance.
 */
package com.example.visalign.ui.theme

import androidx.compose.ui.graphics.Color

// ─────────────────────────────────────────────────────────────────────────────
// Base palette (shared tokens)
// ─────────────────────────────────────────────────────────────────────────────

val Zinc950 = Color(0xFF09090B)
val Zinc900 = Color(0xFF18181B)
val Zinc800 = Color(0xFF27272A)
val Zinc700 = Color(0xFF3F3F46)
val Zinc600 = Color(0xFF52525B)
val Zinc500 = Color(0xFF71717A)
val Zinc400 = Color(0xFFA1A1AA)
val Zinc300 = Color(0xFFD4D4D8)
val Zinc200 = Color(0xFFE4E4E7)
val Zinc100 = Color(0xFFF4F4F5)
val Zinc50  = Color(0xFFFAFAFA)

val Cyan600 = Color(0xFF0891B2)
val Cyan500 = Color(0xFF06B6D4)
val Cyan400 = Color(0xFF22D3EE)
val Cyan300 = Color(0xFF67E8F9)
val Blue600 = Color(0xFF2563EB)

// ─────────────────────────────────────────────────────────────────────────────
// Pure-black neutrals (no colour cast — for AMOLED dark mode)
// ─────────────────────────────────────────────────────────────────────────────

val Black          = Color(0xFF000000)
val NearBlack1     = Color(0xFF0D0D0D)
val NearBlack2     = Color(0xFF1A1A1A)
val DarkGray       = Color(0xFF2A2A2A)

// ─────────────────────────────────────────────────────────────────────────────
// Material 3 semantic mappings — Dark
// ─────────────────────────────────────────────────────────────────────────────

val DarkPrimary         = Cyan500
val DarkOnPrimary       = Color.White
val DarkSecondary       = Blue600
val DarkOnSecondary     = Color.White
val DarkBackground      = Black
val DarkOnBackground    = Color.White
val DarkSurface         = NearBlack1
val DarkOnSurface       = Color.White
val DarkSurfaceVariant  = NearBlack2
val DarkOnSurfaceVariant = Zinc400
val DarkOutline         = DarkGray

// ─────────────────────────────────────────────────────────────────────────────
// Material 3 semantic mappings — Light (fallback for < API 31)
// ─────────────────────────────────────────────────────────────────────────────

val LightPrimary         = Cyan600
val LightOnPrimary       = Color.White
val LightSecondary       = Blue600
val LightOnSecondary     = Color.White
val LightBackground      = Zinc50
val LightOnBackground    = Zinc950
val LightSurface         = Color.White
val LightOnSurface       = Zinc900
val LightSurfaceVariant  = Zinc100
val LightOnSurfaceVariant = Zinc600
val LightOutline         = Zinc300

// ─────────────────────────────────────────────────────────────────────────────
// Legacy aliases (keep existing call-sites compiling)
// ─────────────────────────────────────────────────────────────────────────────

val Primary   = DarkPrimary
val OnPrimary = DarkOnPrimary
val Secondary = DarkSecondary
val OnSecondary = DarkOnSecondary
val Background  = DarkBackground
val OnBackground = DarkOnBackground
val Surface = DarkSurface
val OnSurface = DarkOnSurface
val SurfaceVariant = DarkSurfaceVariant
val OnSurfaceVariant = DarkOnSurfaceVariant
val Outline = DarkOutline