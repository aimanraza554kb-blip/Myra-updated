package com.myra.assistant.ui.theme

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * MYRA fur palette — gehra fur background, cream/tan/gold accents (chat screen wala theme, poori app).
 * The old token names are kept (with new values) so every existing
 * reference in the app picks up the premium palette automatically.
 */
val MyraBlack = Color(0xFF14100B)
val MyraSurface = Color(0xFF211910)
val MyraSurfaceHigh = Color(0xFF2E2317)

// Aurora accents
val MyraViolet = Color(0xFFD9A94A)
val MyraMagenta = Color(0xFFC2985F)
val MyraCyan = Color(0xFFF0E2C8)
val MyraPink = Color(0xFFE2BE8F)
val MyraMint = Color(0xFFB7C48A)

// Legacy names, redefined into the aurora palette
val MyraRed = MyraMagenta
val MyraPurple = MyraViolet
val MyraPurpleDeep = Color(0xFF8A6220)

val MyraGlassBorder = Color(0x2EFFFFFF)
val MyraGlassFill = Color(0x0FFFFFFF)
val MyraTextPrimary = Color(0xFFF6EBD8)
val MyraTextSecondary = Color(0xFFD8C6A8)
val MyraTextFaint = Color(0xFFA68F6E)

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
    colors = listOf(Color(0xFF241B12), MyraBlack, Color(0xFF0C0906))
)
