package com.myra.assistant.ui.theme

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import kotlin.random.Random

// ── Fur theme (poori app) ────────────────────────────────────────
// Chat screen wala fluffy fur look ab poori MYRA par hai: gehra fur
// background, cream/tan fur surfaces, gold accents. Fur texture code
// se banti hai (koi image file nahi), APK size nahi barhta.
val FurCreamText = Color(0xFFF6EBD8)
val FurInk = Color(0xFF2E2417)
val FurGold = Color(0xFFD9A94A)
val FurPanel = Color(0xE62A2118)

private fun makeFurBrush(base: Int, light: Int, dark: Int, seed: Int): ShaderBrush {
    val size = 320
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bitmap)
    canvas.drawColor(base)
    val paint = Paint().apply {
        isAntiAlias = true
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 1.7f
    }
    val rnd = Random(seed)
    repeat(5200) {
        val x = rnd.nextFloat() * size
        val y = rnd.nextFloat() * size
        val len = 6f + rnd.nextFloat() * 9f
        val tilt = (rnd.nextFloat() - 0.5f) * 5f
        val shade = rnd.nextFloat()
        paint.color = when {
            shade < 0.42f -> light
            shade < 0.78f -> base
            else -> dark
        }
        paint.alpha = 70 + rnd.nextInt(120)
        for (dx in intArrayOf(-size, 0, size)) {
            for (dy in intArrayOf(-size, 0, size)) {
                canvas.drawLine(x + dx, y + dy, x + dx + tilt, y + dy + len, paint)
            }
        }
    }
    return ShaderBrush(BitmapShader(bitmap, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT))
}

val FurDarkBrush: ShaderBrush by lazy {
    makeFurBrush(0xFF1B1611.toInt(), 0xFF33291D.toInt(), 0xFF0C0906.toInt(), 11)
}
val FurCreamBrush: ShaderBrush by lazy {
    makeFurBrush(0xFFF0E2C8.toInt(), 0xFFFFF7E6.toInt(), 0xFFD9C29C.toInt(), 23)
}
val FurTanBrush: ShaderBrush by lazy {
    makeFurBrush(0xFFE2BE8F.toInt(), 0xFFF6DDB2.toInt(), 0xFFC2985F.toInt(), 37)
}
val FurPanelBrush: ShaderBrush by lazy {
    makeFurBrush(0xFF2A2118.toInt(), 0xFF453626.toInt(), 0xFF171008.toInt(), 41)
}

/** Phula hua (puffy) dikhane wali halki roshni/saaya parat. */
val FurPuffyBrush: Brush = Brush.verticalGradient(
    listOf(
        Color.White.copy(alpha = 0.38f),
        Color.Transparent,
        Color.Black.copy(alpha = 0.14f)
    )
)
