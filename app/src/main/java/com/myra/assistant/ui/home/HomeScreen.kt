package com.myra.assistant.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.myra.assistant.data.model.ConnectionState
import com.myra.assistant.ui.components.AnimatedOrb
import com.myra.assistant.ui.components.AudioWaveform
import com.myra.assistant.ui.components.GlassCard
import com.myra.assistant.ui.components.ParticleBackground
import com.myra.assistant.ui.theme.AuroraBrush
import com.myra.assistant.ui.theme.AuroraBrushVertical
import com.myra.assistant.ui.theme.MyraMint
import com.myra.assistant.ui.theme.MyraTextFaint
import com.myra.assistant.ui.theme.MyraTextPrimary
import com.myra.assistant.ui.theme.MyraTextSecondary
import com.myra.assistant.util.UpdateChecker

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onOpenChat: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val state by viewModel.connectionState.collectAsStateWithLifecycle()
    val amplitude by viewModel.amplitude.collectAsStateWithLifecycle()
    val input by viewModel.inputTranscript.collectAsStateWithLifecycle()
    val output by viewModel.outputTranscript.collectAsStateWithLifecycle()
    val micMuted by viewModel.micMuted.collectAsStateWithLifecycle()
    val playbackMuted by viewModel.playbackMuted.collectAsStateWithLifecycle()
    val active by viewModel.active.collectAsStateWithLifecycle()
    val lastError by viewModel.lastError.collectAsStateWithLifecycle()

    // Smoothed amplitude: the raw mic level jumps frame to frame, which
    // made the orb and waveform jitter. A short tween turns it into a
    // fluid, premium motion.
    val smoothAmp by animateFloatAsState(
        targetValue = amplitude,
        animationSpec = tween(140),
        label = "ampSmooth"
    )

    // Cloud update check: if a newer build was published by GitHub
    // Actions, offer it right here — one tap downloads and installs.
    val appContext = LocalContext.current.applicationContext
    var availableBuild by remember { mutableStateOf<Int?>(null) }
    var updateDismissed by remember { mutableStateOf(false) }
    // Re-check on EVERY resume, not just first composition: if the app
    // was sitting in the background when a new build was published, the
    // old one-shot check never ran again and no update was offered.
    var checkTick by remember { mutableStateOf(0) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) checkTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(checkTick) {
        if (checkTick == 0) return@LaunchedEffect
        val latest = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            UpdateChecker.latestBuild()
        }
        if (latest != null && latest > UpdateChecker.installedBuild(appContext)) {
            availableBuild = latest
        }
    }
    if (availableBuild != null && !updateDismissed) {
        AlertDialog(
            onDismissRequest = { updateDismissed = true },
            title = { Text("New version available 🎉") },
            text = { Text("MYRA build $availableBuild is ready. The app won't close — the new version will simply download and install.") },
            confirmButton = {
                TextButton(onClick = {
                    UpdateChecker.downloadUpdate(appContext)
                    updateDismissed = true
                }) { Text("Update now") }
            },
            dismissButton = {
                TextButton(onClick = { updateDismissed = true }) { Text("Later") }
            }
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        ParticleBackground()

        Column(
            modifier = Modifier.fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // ── Top bar ─────────────────────────────────────────────
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "MYRA",
                        style = MaterialTheme.typography.headlineMedium.copy(brush = AuroraBrush)
                    )
                    Text(
                        text = "AI ASSISTANT",
                        style = MaterialTheme.typography.labelSmall,
                        color = MyraTextFaint
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassIconButton(onClick = onOpenChat) {
                        Icon(Icons.Filled.Chat, contentDescription = "Chat", tint = MyraTextPrimary)
                    }
                    GlassIconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = MyraTextPrimary)
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            // ── Greeting ────────────────────────────────────────────
            Text(
                text = "Hello! I'm MYRA 👋",
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center
            )
            Text(
                text = "Your AI companion — just talk, type, or send a photo",
                style = MaterialTheme.typography.bodyMedium,
                color = MyraTextSecondary,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.weight(1f))

            // ── Orb ─────────────────────────────────────────────────
            AnimatedOrb(
                amplitude = smoothAmp,
                speaking = state == ConnectionState.SPEAKING,
                modifier = Modifier.fillMaxWidth(0.66f).aspectRatio(1f)
            )

            Spacer(Modifier.height(10.dp))

            // ── Status pill ─────────────────────────────────────────
            StatusPill(state = state)

            Spacer(Modifier.height(14.dp))

            AudioWaveform(
                amplitude = smoothAmp,
                modifier = Modifier.fillMaxWidth(0.8f).height(46.dp)
            )

            Spacer(Modifier.height(14.dp))

            // ── Transcript ──────────────────────────────────────────
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column {
                    Text(
                        text = "YOU",
                        style = MaterialTheme.typography.labelSmall,
                        color = MyraTextFaint
                    )
                    Text(
                        text = if (input.isBlank()) "…" else input,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MyraTextSecondary
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "MYRA",
                        style = MaterialTheme.typography.labelSmall,
                        color = MyraTextFaint
                    )
                    Text(
                        text = when {
                            lastError.isNotBlank() -> "⚠ " + lastError
                            output.isBlank() -> "MYRA is ready."
                            else -> output
                        },
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }

            Spacer(Modifier.weight(1f))

            // ── Control dock ────────────────────────────────────────
            val talkInteraction = remember { MutableInteractionSource() }
            val talkPressed by talkInteraction.collectIsPressedAsState()
            val talkScale by animateFloatAsState(
                targetValue = if (talkPressed) 0.92f else 1f,
                animationSpec = tween(120),
                label = "talkScale"
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassIconButton(onClick = viewModel::toggleMic, size = 54) {
                    Icon(
                        if (micMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                        contentDescription = "Toggle mic",
                        tint = if (micMuted) MyraTextFaint else MyraTextPrimary
                    )
                }
                // Main talk button — big aurora circle
                Box(
                    modifier = Modifier
                        .size(78.dp)
                        .scale(talkScale)
                        .shadow(18.dp, CircleShape)
                        .clip(CircleShape)
                        .background(AuroraBrushVertical)
                        .clickable(
                            interactionSource = talkInteraction,
                            indication = null
                        ) { viewModel.toggleSession() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (active) Icons.Filled.Stop else Icons.Filled.Mic,
                        contentDescription = if (active) "Stop" else "Start MYRA",
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                }
                GlassIconButton(onClick = viewModel::togglePlayback, size = 54) {
                    Icon(
                        if (playbackMuted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                        contentDescription = "Toggle playback",
                        tint = if (playbackMuted) MyraTextFaint else MyraTextPrimary
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            // ── Chat CTA ────────────────────────────────────────────
            val ctaInteraction = remember { MutableInteractionSource() }
            val ctaPressed by ctaInteraction.collectIsPressedAsState()
            val ctaScale by animateFloatAsState(
                targetValue = if (ctaPressed) 0.97f else 1f,
                animationSpec = tween(120),
                label = "ctaScale"
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp)
                    .scale(ctaScale)
                    .shadow(12.dp, RoundedCornerShape(20.dp))
                    .clip(RoundedCornerShape(20.dp))
                    .background(AuroraBrush)
                    .clickable(
                        interactionSource = ctaInteraction,
                        indication = null
                    ) { onOpenChat() },
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Chat, contentDescription = null, tint = Color.White)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Chat with MYRA",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White
                        )
                        Text(
                            text = "Type a message or send a photo",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusPill(state: ConnectionState) {
    val targetDot = when (state) {
        ConnectionState.CONNECTED, ConnectionState.LISTENING -> MyraMint
        ConnectionState.SPEAKING -> com.myra.assistant.ui.theme.MyraMagenta
        ConnectionState.CONNECTING, ConnectionState.RECONNECTING ->
            com.myra.assistant.ui.theme.MyraCyan
        else -> MyraTextFaint
    }
    val dotColor by animateColorAsState(
        targetValue = targetDot,
        animationSpec = tween(300),
        label = "dotColor"
    )
    Surface(
        color = Color.White.copy(alpha = 0.06f),
        shape = RoundedCornerShape(50),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(8.dp).clip(CircleShape).background(dotColor)
            )
            Spacer(Modifier.width(8.dp))
            AnimatedContent(
                targetState = statusText(state),
                transitionSpec = {
                    fadeIn(tween(220)) togetherWith fadeOut(tween(160))
                },
                label = "statusText"
            ) { text ->
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MyraTextPrimary
                )
            }
        }
    }
}

@Composable
private fun GlassIconButton(
    onClick: () -> Unit,
    size: Int = 46,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.06f))
            .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) { content() }
}

private fun statusText(state: ConnectionState): String = when (state) {
    ConnectionState.IDLE -> "Tap the mic to talk to MYRA"
    ConnectionState.CONNECTING -> "Connecting…"
    ConnectionState.CONNECTED -> "Connected"
    ConnectionState.LISTENING -> "Listening…"
    ConnectionState.SPEAKING -> "MYRA is speaking"
    ConnectionState.RECONNECTING -> "Reconnecting…"
    ConnectionState.ERROR -> "Something went wrong — check your API key"
}
