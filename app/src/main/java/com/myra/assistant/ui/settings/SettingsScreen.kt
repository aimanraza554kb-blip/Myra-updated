package com.myra.assistant.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.myra.assistant.data.model.GeminiModel
import com.myra.assistant.data.model.Personality
import com.myra.assistant.data.model.VoiceOption
import com.myra.assistant.util.UpdateChecker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.myra.assistant.ui.components.GlassCard
import com.myra.assistant.ui.components.ParticleBackground
import com.myra.assistant.ui.theme.MyraTextFaint
import com.myra.assistant.ui.theme.MyraTextPrimary
import com.myra.assistant.ui.theme.MyraTextSecondary

@Composable
fun SettingsScreen(viewModel: SettingsViewModel, onBack: () -> Unit) {
    var apiKey by remember { mutableStateOf(viewModel.apiKey()) }
    var userName by remember { mutableStateOf(viewModel.userName()) }
    var userProfile by remember { mutableStateOf(viewModel.userProfile()) }
    var custom by remember { mutableStateOf(viewModel.customPersonality()) }
    var prime by remember { mutableStateOf(viewModel.primeContacts()) }
    var model by remember { mutableStateOf(viewModel.model()) }
    var voice by remember { mutableStateOf(viewModel.voice()) }
    var personality by remember { mutableStateOf(viewModel.personality()) }
    var handsFree by remember { mutableStateOf(viewModel.handsFree()) }
    var wakeWord by remember { mutableStateOf(viewModel.wakeWord()) }
    var continuous by remember { mutableStateOf(viewModel.continuous()) }
    var overlay by remember { mutableStateOf(viewModel.overlay()) }
    var learning by remember { mutableStateOf(viewModel.learningMode()) }
    var debug by remember { mutableStateOf(viewModel.debugLogs()) }
    var showUpdateBuild by remember { mutableStateOf<Int?>(null) }

    val fieldShape = RoundedCornerShape(16.dp)

    Box(modifier = Modifier.fillMaxSize()) {
        ParticleBackground()

        Column(
            modifier = Modifier.fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // ── Header ──────────────────────────────────────────────
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.06f))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                        .clickable { onBack() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = MyraTextPrimary
                    )
                }
                Spacer(Modifier.size(12.dp))
                Column {
                    Text("Settings", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Customize MYRA your way",
                        style = MaterialTheme.typography.bodySmall,
                        color = MyraTextSecondary
                    )
                }
            }

            SectionLabel("CONNECTION")
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Gemini API key", style = MaterialTheme.typography.labelLarge)
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it; viewModel.setApiKey(it) },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("AIza...") },
                        shape = fieldShape,
                        singleLine = true
                    )
                }
            }

            SectionLabel("AI MODEL")
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    GeminiModel.entries.forEach { option ->
                        ChoiceRow(option.displayName, model == option) { model = option; viewModel.setModel(option) }
                    }
                }
            }

            SectionLabel("PERSONALITY")
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Personality.entries.forEach { option ->
                        ChoiceRow(option.displayName, personality == option) { personality = option; viewModel.setPersonality(option) }
                    }
                }
            }

            SectionLabel("VOICE")
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    VoiceOption.entries.forEach { option ->
                        ChoiceRow(option.voiceName, voice == option) { voice = option; viewModel.setVoice(option) }
                    }
                }
            }

            SectionLabel("ABOUT YOU")
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(userName, { userName = it; viewModel.setUserName(it) }, Modifier.fillMaxWidth(), label = { Text("Your name") }, shape = fieldShape)
                    OutlinedTextField(userProfile, { userProfile = it; viewModel.setUserProfile(it) }, Modifier.fillMaxWidth(), label = { Text("About you (profile)") }, shape = fieldShape)
                    OutlinedTextField(custom, { custom = it; viewModel.setCustomPersonality(it) }, Modifier.fillMaxWidth(), label = { Text("Custom personality style") }, shape = fieldShape)
                    OutlinedTextField(prime, { prime = it; viewModel.setPrimeContacts(it) }, Modifier.fillMaxWidth(), label = { Text("Prime contacts (comma separated)") }, shape = fieldShape)
                }
            }

            SectionLabel("MEMORY")
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    var memoryText by remember { mutableStateOf(viewModel.memory()) }
                    Text(
                        if (memoryText.isBlank()) {
                            "MYRA has not remembered anything yet. As you chat, she saves important facts about you here, and remembers them in every new chat."
                        } else {
                            memoryText
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MyraTextSecondary
                    )
                    if (memoryText.isNotBlank()) {
                        androidx.compose.material3.Button(
                            onClick = { viewModel.clearMemory(); memoryText = "" },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Clear memory")
                        }
                    }
                }
            }

            SectionLabel("ADMIN")
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    var adminPw by remember { mutableStateOf("") }
                    var adminSet by remember { mutableStateOf(viewModel.adminPasswordSet()) }
                    var adminOn by remember { mutableStateOf(viewModel.adminMode()) }
                    Text(
                        "Admin mode lowers MYRA's filters to the minimum Google allows. It unlocks only with your password: in chat, write \u201cremove filtration\u201d and then your password.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MyraTextSecondary
                    )
                    Text(
                        if (adminOn) "Admin mode is ON" else "Admin mode is OFF",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MyraTextSecondary
                    )
                    OutlinedTextField(
                        adminPw, { adminPw = it }, Modifier.fillMaxWidth(),
                        label = { Text(if (adminSet) "New admin password" else "Set admin password") },
                        shape = fieldShape,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation()
                    )
                    androidx.compose.material3.Button(
                        onClick = {
                            if (adminPw.isNotBlank()) {
                                viewModel.setAdminPassword(adminPw)
                                adminSet = true
                                adminPw = ""
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (adminSet) "Change password" else "Save password")
                    }
                    if (adminOn) {
                        androidx.compose.material3.Button(
                            onClick = {
                                viewModel.clearAdminMode()
                                adminOn = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Turn admin mode off")
                        }
                    }
                }
            }

            SectionLabel("PREFERENCES")
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ToggleRow("Hands-free mode", handsFree) { handsFree = it; viewModel.setHandsFree(it) }
                    ToggleRow("Wake word (Hey MYRA)", wakeWord) { wakeWord = it; viewModel.setWakeWord(it) }
                    ToggleRow("Continuous listening", continuous) { continuous = it; viewModel.setContinuous(it) }
                    ToggleRow("Floating overlay bubble", overlay) { overlay = it; viewModel.setOverlay(it) }
                    ToggleRow("Learning mode", learning) { learning = it; viewModel.setLearningMode(it) }
                    ToggleRow("Debug logs", debug) { debug = it; viewModel.setDebugLogs(it) }
                }
            }

            SectionLabel("CHAT")
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    var chatCleared by remember { mutableStateOf(false) }
                    Text(
                        "Delete all chat messages. MYRA's memory about you is kept \u2014 clear that from the MEMORY section above.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MyraTextSecondary
                    )
                    androidx.compose.material3.Button(
                        onClick = { viewModel.clearChat(); chatCleared = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (chatCleared) "Chat cleared" else "Clear chat")
                    }
                }
            }

            SectionLabel("APP UPDATE")
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                val ctx = LocalContext.current
                val scope = rememberCoroutineScope()
                var updateStatus by remember { mutableStateOf("") }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.Button(
                        onClick = {
                            updateStatus = "Checking…"
                            scope.launch {
                                val latest = withContext(Dispatchers.IO) {
                                    UpdateChecker.latestBuild()
                                }
                                val installed = UpdateChecker.installedBuild(ctx)
                                when {
                                    latest == null ->
                                        updateStatus = "Couldn't check — please check your connection"
                                    latest > installed -> {
                                        updateStatus = "New version available 🎉"
                                        showUpdateBuild = latest
                                    }
                                    else ->
                                        updateStatus = "You're on the latest version ✅"
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Check for updates") }
                    if (updateStatus.isNotBlank()) {
                        Text(
                            updateStatus,
                            style = MaterialTheme.typography.bodySmall,
                            color = MyraTextSecondary
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Text(
                text = "MYRA · Made by Salman",
                style = MaterialTheme.typography.bodySmall,
                color = MyraTextFaint,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
            Spacer(Modifier.height(4.dp))
        }

        // In-app update flow (download progress + Install button)
        showUpdateBuild?.let { build ->
            com.myra.assistant.ui.components.UpdateDialog(
                latestBuild = build,
                onDismiss = { showUpdateBuild = null }
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MyraTextFaint,
        modifier = Modifier.padding(start = 6.dp, top = 6.dp)
    )
}

@Composable
private fun ChoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) Color.White.copy(alpha = 0.09f) else Color.Transparent
            )
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (selected) MyraTextPrimary else MyraTextSecondary
        )
        androidx.compose.material3.RadioButton(selected = selected, onClick = onClick)
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
