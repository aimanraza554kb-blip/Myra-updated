package com.myra.assistant.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import com.myra.assistant.ui.theme.MyraCyan
import com.myra.assistant.ui.theme.MyraMagenta
import com.myra.assistant.ui.theme.MyraViolet
import kotlin.math.min

/**
 * The aurora orb: a living glass sphere wrapped in two counter-rotating
 * aurora rings. It breathes on its own and swells with the live audio
 * amplitude while MYRA listens or speaks.
 */
@Composable
fun AnimatedOrb(
    amplitude: Float,
    speaking: Boolean,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "orb")
    val breathe by transition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(2400, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breathe"
    )
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(14000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rotation"
    )
    val rotationBack by transition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(20000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rotationBack"
    )

    Canvas(modifier = modifier) {
        val base = min(size.width, size.height) / 2f
        val pulse = base * (0.52f + amplitude * 0.30f) * breathe
        val center = Offset(size.width / 2f, size.height / 2f)
        val aurora = listOf(MyraViolet, MyraMagenta, MyraCyan, MyraViolet)

        // Ambient glow
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(MyraViolet.copy(alpha = 0.30f), Color.Transparent),
                center = center,
                radius = pulse * 2.1f
            ),
            radius = pulse * 2.1f,
            center = center
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(MyraMagenta.copy(alpha = 0.18f), Color.Transparent),
                center = center,
                radius = pulse * 1.6f
            ),
            radius = pulse * 1.6f,
            center = center
        )

        // Outer segmented ring (rotating)
        rotate(degrees = rotation, pivot = center) {
            drawArc(
                brush = Brush.sweepGradient(aurora, center),
                startAngle = 0f,
                sweepAngle = 100f,
                useCenter = false,
                topLeft = Offset(center.x - pulse * 1.28f, center.y - pulse * 1.28f),
                size = Size(pulse * 2.56f, pulse * 2.56f),
                style = Stroke(width = pulse * 0.045f)
            )
            drawArc(
                brush = Brush.sweepGradient(aurora, center),
                startAngle = 180f,
                sweepAngle = 100f,
                useCenter = false,
                topLeft = Offset(center.x - pulse * 1.28f, center.y - pulse * 1.28f),
                size = Size(pulse * 2.56f, pulse * 2.56f),
                style = Stroke(width = pulse * 0.045f)
            )
        }
        // Inner full ring (counter-rotating, thinner)
        rotate(degrees = rotationBack, pivot = center) {
            drawArc(
                brush = Brush.sweepGradient(aurora, center),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(center.x - pulse * 1.13f, center.y - pulse * 1.13f),
                size = Size(pulse * 2.26f, pulse * 2.26f),
                style = Stroke(width = pulse * 0.02f),
                alpha = 0.7f
            )
        }

        // Glass core with aurora sweep
        rotate(degrees = rotation * 0.6f, pivot = center) {
            drawCircle(
                brush = Brush.sweepGradient(aurora, center),
                radius = pulse,
                center = center,
                alpha = if (speaking) 1f else 0.92f
            )
        }
        // Inner depth — darker heart
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF1B1040).copy(alpha = 0.55f), Color.Transparent),
                center = center,
                radius = pulse * 0.95f
            ),
            radius = pulse * 0.95f,
            center = center
        )
        // Specular highlight, top-left — the "glass" tell
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = 0.55f), Color.Transparent),
                center = Offset(center.x - pulse * 0.34f, center.y - pulse * 0.38f),
                radius = pulse * 0.75f
            ),
            radius = pulse * 0.75f,
            center = Offset(center.x - pulse * 0.30f, center.y - pulse * 0.34f)
        )
    }
}
