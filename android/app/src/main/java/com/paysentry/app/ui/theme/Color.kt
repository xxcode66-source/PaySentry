package com.paysentry.app.ui.theme

import androidx.compose.ui.graphics.Color

// ---------------------------------------------------------------------------
// PaySentry light theme — mirrored 1:1 from the live web theme.
// Sources: ~/workspace/PaySentry/app/src/app/globals.css
//          ~/workspace/PaySentry/app/tailwind.config.ts
//   body bg #faf6ef · body text #3a2a18 · ink DEFAULT #2b1a0c
//   ink-900 #faf6ef · ink-800 #ffffff · ink-700 #f3ead9 · ink-600 #e5d9c3
//   neon.caramel #e8a85c · text-gradient #8a5a33 → #c68a4b
//   glass border rgba(43,26,12,0.10) · glass-strong border rgba(43,26,12,0.12)
// Secondary text #77644d is the web's contrast-fixed value (the old pale
// grey #97836a was replaced — do not bring it back).
// ---------------------------------------------------------------------------

/** Warm-white page background (web: body / ink-900). */
val WarmWhite = Color(0xFFFAF6EF)

/** White card surface (web: ink-800). */
val CardWhite = Color(0xFFFFFFFF)

/** Warm cream surface for alt sections / skeletons (web: ink-700). */
val Cream = Color(0xFFF3EAD9)

/** Cream border / divider (web: ink-600). */
val CreamBorder = Color(0xFFE5D9C3)

/** Dark wood-brown ink — headings and primary text (web: ink DEFAULT). */
val Ink = Color(0xFF2B1A0C)

/** Body text brown (web: body color). */
val InkBody = Color(0xFF3A2A18)

/** Caramel accent (web: neon.caramel). */
val Caramel = Color(0xFFE8A85C)

/** Mid caramel — gradient end (web: text-gradient). */
val CaramelMid = Color(0xFFC68A4B)

/** Dark caramel — text on caramel, primary buttons (web: text-gradient). */
val CaramelDark = Color(0xFF8A5A33)

val Green = Color(0xFF34D399)
val Amber = Color(0xFFFBBF24)
val Red = Color(0xFFF87171)

val TextPrimary = Ink
val TextSecondary = Color(0xFF77644D)
val TextMuted = TextSecondary

/** Card border on light surfaces — ink at 12% (web: glass-strong border). */
val CardBorder = Color(0x1F2B1A0C)

/** Faint border — ink at 10% (web: glass border). */
val GlassBorder = Color(0x1A2B1A0C)

/** Card fill — white (kept name for compatibility with older call sites). */
val GlassFill = CardWhite
