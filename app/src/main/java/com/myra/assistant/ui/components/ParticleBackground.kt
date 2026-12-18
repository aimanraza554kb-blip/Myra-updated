package com.myra.assistant.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.myra.assistant.ui.theme.BackgroundBrush
import com.myra.assistant.ui.theme.FurDarkBrush
import com.myra.assistant.ui.theme.MyraCyan
import com.myra.assistant.ui.theme.MyraMagenta
import com.myra.assistant.ui.theme.MyraViolet
import kotlin.math.sin
import kotlin.random.Random

private data class Particle(val x: Float, val y: Float, val radius: Float, val speed: Float, val tint: Int)

/**
 * Premium backdrop: deep gradient, two slow-drifting aurora glows and a
 * sparse field of tiny stars/particles floating upward.
 */
@Composable
fun ParticleBackground(modifier: Modifier = Modifier, count: Int = 34) {
    val particles = remember {
        List(count) {
            Particle(
                x = Random.nextFloat(),
                y = Random.nextFloat(),
                radius = Random.nextFloat() * 2.2f + 0.7f,
                speed = Random.nextFloat() * 0.35f + 0.08f,
                tint = Random.nextInt(3)
            )
        }
    }
    val transition = rememberInfiniteTransition(label = "bg")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(14000, easing = LinearEasing)
        ),
        label = "progress"
    )
    val drift by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(16000, easing = LinearEasing)
        ),
        label = "drift"
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        // Base: gehra fur texture + halka gradient
        drawRect(brush = FurDarkBrush)
        drawRect(brush = BackgroundBrush, alpha = 0.55f)

        // Aurora glows drifting slowly
        val gx = sin(drift) * size.width * 0.05f
        val gy = sin(drift * 0.7f) * size.height * 0.04f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(MyraViolet.copy(alpha = 0.20f), Color.Transparent),
                center = Offset(size.width * 0.15f + gx, size.height * 0.08f + gy),
                radius = size.width * 0.75f
            ),
            radius = size.width * 0.75f,
            center = Offset(size.width * 0.15f + gx, size.height * 0.08f + gy)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(MyraMagenta.copy(alpha = 0.13f), Color.Transparent),
                center = Offset(size.width * 0.95f - gx, size.height * 0.85f - gy),
                radius = size.width * 0.8f
            ),
            radius = size.width * 0.8f,
            center = Offset(size.width * 0.95f - gx, size.height * 0.85f - gy)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(MyraCyan.copy(alpha = 0.07f), Color.Transparent),
                center = Offset(size.width * 0.8f, size.height * 0.3f),
                radius = size.width * 0.55f
            ),
            radius = size.width * 0.55f,
            center = Offset(size.width * 0.8f, size.height * 0.3f)
        )

        // Particles
        particles.forEach { p ->
            val y = (p.y - progress * p.speed).mod(1f)
            val color = when (p.tint) {
                0 -> MyraViolet
                1 -> MyraMagenta
                else -> Color.White
            }
            drawCircle(
                color = color.copy(alpha = 0.35f),
                radius = p.radius,
                center = Offset(p.x * size.width, y * size.height)
            )
        }
    }
}
