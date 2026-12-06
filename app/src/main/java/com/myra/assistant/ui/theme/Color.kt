package com.myra.assistant.ui.theme

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * MYRA "Aurora Luxe" palette — deep-space background, aurora accents.
 * The old token names are kept (with new values) so every existing
 * reference in the app picks up the premium palette automatically.
 */
val MyraBlack = Color(0xFF06040F)
val MyraSurface = Color(0xFF100C1E)
val MyraSurfaceHigh = Color(0xFF171130)

// Aurora accents
val MyraViolet = Color(0xFF8B5CF6)
val MyraMagenta = Color(0xFFD946EF)
val MyraCyan = Color(0xFF22D3EE)
val MyraPink = Color(0xFFF472B6)
val MyraMint = Color(0xFF34D399)

// Legacy names, redefined into the aurora palette
val MyraRed = MyraMagenta
val MyraPurple = MyraViolet
val MyraPurpleDeep = Color(0xFF6D28D9)

val MyraGlassBorder = Color(0x2EFFFFFF)
val MyraGlassFill = Color(0x0FFFFFFF)
val MyraTextPrimary = Color(0xFFF7F5FF)
val MyraTextSecondary = Color(0xFFB9B3D1)
val MyraTextFaint = Color(0xFF7E7799)

/** Signature aurora gradient — violet → magenta → cyan. */
val AuroraBrush: Brush = Brush.linearGradient(
    colors = listOf(MyraViolet, MyraMagenta, MyraCyan)
)

/** Vertical aurora for buttons and the user chat bubble. */
val AuroraBrushVertical: Brush = Brush.linearGradient(
    colors = listOf(MyraViolet, MyraMagenta),
    start = Offset(0f, 0f),
    end = Offset(0f, Float.POSITIVE_INFINITY)
)

/** Page background — deep violet-black with a whisper of lift at top. */
val BackgroundBrush: Brush = Brush.verticalGradient(
    colors = listOf(Color(0xFF0C0819), MyraBlack, Color(0xFF050310))
)
