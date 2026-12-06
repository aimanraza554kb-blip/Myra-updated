package com.myra.assistant.ui.chat

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.myra.assistant.data.model.ChatMessage
import com.myra.assistant.data.model.ConnectionState
import com.myra.assistant.ui.home.HomeViewModel
import com.myra.assistant.ui.theme.MyraPurpleDeep
import com.myra.assistant.ui.theme.MyraRed
import com.myra.assistant.ui.theme.MyraTextSecondary
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ChatScreen(viewModel: HomeViewModel, onBack: () -> Unit) {
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val state by viewModel.connectionState.collectAsStateWithLifecycle()
    val active by viewModel.active.collectAsStateWithLifecycle()
    var draft by remember { mutableStateOf("") }
    var pickedImage by remember { mutableStateOf<Uri?>(null) }

    val listState = rememberLazyListState()
    // Only follow new messages when the user is already at the bottom —
    // while they are scrolled up reading, never yank the list down
    // (voice transcripts landing used to do exactly that).
    val atBottom by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            if (total == 0) true
            else (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= total - 2
        }
    }
    var initialScrollDone by remember { mutableStateOf(false) }
    LaunchedEffect(messages.size) {
        if (messages.isEmpty()) return@LaunchedEffect
        if (!initialScrollDone) {
            // Chat khulte hi sab se aakhri message par — purani chat
            // parhne ke liye upar scroll karna pare, ulta nahi.
            initialScrollDone = true
            listState.scrollToItem(messages.lastIndex)
        } else if (atBottom) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) pickedImage = uri }

    // Direct camera: the photo is written to a cache file through
    // FileProvider, then flows into the same preview + send path as a
    // gallery pick. No CAMERA permission needed — the camera app itself
    // takes the picture.
    val context = androidx.compose.ui.platform.LocalContext.current
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        if (success) pendingCameraUri?.let { pickedImage = it }
        pendingCameraUri = null
    }
    fun launchCamera() {
        try {
            val dir = File(context.cacheDir, "camera").apply { mkdirs() }
            val file = File(dir, "cap_${System.currentTimeMillis()}.jpg")
            val uri = androidx.core.content.FileProvider.getUriForFile(
                context, "${context.packageName}.fileprovider", file
            )
            pendingCameraUri = uri
            cameraLauncher.launch(uri)
        } catch (e: Exception) {
            // No camera app / provider issue — silently stay in chat.
        }
    }

    Column(
        modifier = Modifier.fillMaxSize()
            .statusBarsPadding()
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        // Header
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Chat with MYRA", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = if (active) statusLabel(state) else "Offline chat — likh kar ya photo bhej kar poochho",
                    style = MaterialTheme.typography.bodySmall,
                    color = MyraTextSecondary
                )
            }
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(if (active) Color(0xFF4CAF50) else Color(0xFF9E9E9E))
            )
        }

        // Messages / empty state
        if (messages.isEmpty()) {
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text("👋", style = MaterialTheme.typography.displayMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    "MYRA se kuch bhi poochho",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    "Likho, ya 📷 photo bhej kar us ke baare mein sawal karo",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MyraTextSecondary
                )
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(
                        onClick = { viewModel.sendChatText("Aaj ka din kaisa guzrega? Ek achha sa mashwara do") },
                        label = { Text("💡 Mashwara do") }
                    )
                    AssistChip(
                        onClick = { viewModel.sendChatText("Ek mazay ki kahani sunao") },
                        label = { Text("📖 Kahani sunao") }
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                items(messages, key = { it.id }) { message -> MessageBubble(message) }
            }
        }

        // Selected photo preview
        if (pickedImage != null) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PickedImagePreview(uri = pickedImage)
                Spacer(Modifier.width(8.dp))
                Text(
                    "Photo tayyar hai — sawal likh kar bhejo",
                    style = MaterialTheme.typography.bodySmall,
                    color = MyraTextSecondary,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { pickedImage = null }) {
                    Icon(Icons.Filled.Close, contentDescription = "Remove photo")
                }
            }
        }

        // Input row
        Row(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            IconButton(onClick = { launchCamera() }) {
                Icon(Icons.Filled.PhotoCamera, contentDescription = "Take photo")
            }
            IconButton(onClick = {
                photoPicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            }) {
                Icon(Icons.Filled.AddPhotoAlternate, contentDescription = "Attach photo")
            }
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text(if (pickedImage != null) "Photo ke baare mein sawal…" else "Message likho…") },
                shape = RoundedCornerShape(24.dp),
                maxLines = 4
            )
            Spacer(Modifier.width(8.dp))
            FilledIconButton(onClick = {
                val img = pickedImage
                if (img != null) {
                    viewModel.sendPhotoQuestion(img, draft)
                    pickedImage = null
                    draft = ""
                } else if (draft.isNotBlank()) {
                    viewModel.sendChatText(draft)
                    draft = ""
                }
            }) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send")
            }
        }
    }
}

@Composable
private fun PickedImagePreview(uri: Uri?) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val bitmap = remember(uri) {
        try {
            uri?.let {
                context.contentResolver.openInputStream(it)?.use { stream ->
                    BitmapFactory.decodeStream(stream)?.asImageBitmap()
                }
            }
        } catch (e: Exception) {
            null
        }
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = "Selected photo",
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(12.dp))
        )
    }
}

private fun statusLabel(state: ConnectionState): String = when (state) {
    ConnectionState.IDLE -> "Voice band hai — chat chal raha hai"
    ConnectionState.CONNECTING -> "Connect ho rahi hai…"
    ConnectionState.CONNECTED -> "Online"
    ConnectionState.LISTENING -> "Sun rahi hai…"
    ConnectionState.SPEAKING -> "Bol rahi hai…"
    ConnectionState.RECONNECTING -> "Dobara connect ho rahi hai…"
    ConnectionState.ERROR -> "Voice mein masla hai — chat chal raha hai"
}

@Composable
private fun MessageBubble(message: ChatMessage) {
    val isUser = message.role == ChatMessage.Role.USER
    val time = remember(message.timestamp) {
        SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(message.timestamp))
    }
    Box(modifier = Modifier.fillMaxWidth()) {
        Surface(
            color = if (isUser) MyraPurpleDeep.copy(alpha = 0.45f) else MyraRed.copy(alpha = 0.22f),
            shape = RoundedCornerShape(
                topStart = 18.dp, topEnd = 18.dp,
                bottomStart = if (isUser) 18.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 18.dp
            ),
            modifier = Modifier
                .align(if (isUser) Alignment.CenterEnd else Alignment.CenterStart)
                .widthIn(max = 300.dp)
        ) {
            Column(modifier = Modifier.padding(10.dp)) {
                message.imagePath?.let { path ->
                    val bitmap = remember(path) {
                        try {
                            BitmapFactory.decodeFile(path)?.asImageBitmap()
                        } catch (e: Exception) {
                            null
                        }
                    }
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap,
                            contentDescription = "Attached photo",
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                }
                if (message.text.isNotBlank()) {
                    Text(text = message.text, color = Color.White)
                }
                Text(
                    text = time,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.6f),
                    modifier = Modifier.align(Alignment.End).padding(top = 2.dp)
                )
            }
        }
    }
}
