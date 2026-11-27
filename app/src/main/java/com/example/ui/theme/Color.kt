package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// ================================================================
//  THE DARK ATELIER
//  A warm charcoal ground, one ember accent, and a small set of
//  signal hues that only ever report machine state.
//
//  The neutral family carries brown and umber undertones on purpose:
//  a cool slate-navy ground reads as generic and machine-generated.
//  Nothing here is blue-family except the signal cyan, which stays
//  the one cool note in a warm room.
//
//  Saturated fills carry INK, not white (the Ink-on-Pigment Rule).
// ================================================================

// ---- Accent: the one acting colour --------------------------------
// ---- Blender Ember is canonical Blender orange. It is unchanged. --
val BlenderOrange = Color(0xFFF57921)
val BlenderOrangeDark = Color(0xFFD6600B)
val BlenderOrangeLight = Color(0xFFFF9E59)

/**
 * The foreground for every saturated fill. Near-black with a warm
 * undertone, so a filled button reads as pigment stamped with ink.
 * On Blender Ember this measures 7.04:1 — the old white-on-ember
 * pairing measured 2.75:1 and failed WCAG AA.
 */
val InkOnPigment = Color(0xFF140C06)

// ---- Neutrals: warm charcoal and umber ----------------------------
val ObsidianGround = Color(0xFF100D0A)
val PanelCharcoal = Color(0xFF1D1813)
val PanelRaised = Color(0xFF2E241B)

/** A deeper panel for grouped content that needs to sit below the surface. */
val PanelDeep = Color(0xFF120F0C)
val HairlineUmber = Color(0xFF4A3E32)
val EditorBackground = Color(0xFF090807)
val EditorLineNumber = Color(0xFF8A7C6C)

// ---- Text: warm off-white through warm muted ----------------------
val TextPrimary = Color(0xFFF6F1E9)
val TextSecondary = Color(0xFFB3A695)
val TextMuted = Color(0xFF9E9180)

// ---- Signals: machine state only ----------------------------------
// ---- Muted enough to read as instrumentation, not as a game HUD. --
val SignalCyan = Color(0xFF5CC8D6)
val SignalCyanDeep = Color(0xFF358C99)
val ElectricIndigo = Color(0xFF9A8ED6)

val SuccessGreen = Color(0xFF5FBE8E)
val WarningAmber = Color(0xFFD9A13B)
val ErrorRed = Color(0xFFE15B4E)
