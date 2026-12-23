package com.example.myapplication.ui.theme

import androidx.compose.ui.graphics.Color

// GABAI brand palette — the single source of truth for every colour in the app.
// Navy and blue are taken from the GABAI logo. Screens read colours from these tokens
// (or MaterialTheme.colorScheme), never raw hex, so the whole app stays on one theme.

// Brand
val Navy = Color(0xFF0F2747)          // headings, primary text, dark header
val Indigo = Color(0xFF1A3D6E)        // header gradient mid-tone
val Brand = Color(0xFF2457C5)         // primary buttons, links, selected states
val BrandSoft = Color(0xFFE8EFFC)     // icon badges, selected tab pill, avatar fill

// Neutrals
val Canvas = Color(0xFFF6F8FB)        // screen background
val Surface = Color(0xFFFFFFFF)       // cards, fields, bars
val Ink = Navy                        // primary text
val InkMuted = Color(0xFF5B6B82)      // secondary text
val InkSubtle = Color(0xFF66748A)     // placeholders, captions; still readable on white (4.8:1)
val Line = Color(0xFFDCE3EE)          // borders and dividers
val OnNavyMuted = Color(0xFFC6D4EA)   // secondary text on navy
val Skeleton = Color(0xFFE7ECF3)      // image / map placeholders

// Status ("success" uses the brand blue so the app has no green)
val Danger = Color(0xFFB91C1C)
val DangerContainer = Color(0xFFFDECEC)
val Success = Brand
val SuccessContainer = BrandSoft
val Warning = Color(0xFFB45309)
val WarningStrong = Color(0xFF92400E)    // behind white text
val WarningContainer = Color(0xFFFEF3C7)
