package com.myra.assistant.ui.chat

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import kotlin.math.PI
import kotlin.math.sin
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.delay
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.myra.assistant.data.model.ChatMessage
import com.myra.assistant.data.model.ConnectionState
import com.myra.assistant.ui.home.HomeViewModel
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ── Web chat (MYRA web) ke exact design tokens ──────────────────
// App ka chat section bilkul web jaisa dikhe, is liye rang, gradient
// aur size web wale hi rakhe hain.
private val WebBg = Color(0xFF0B0A12)
private val WebViolet = Color(0xFF8B5CF6)
private val WebMagenta = Color(0xFFD946EF)
private val WebCyan = Color(0xFF22D3EE)
private val WebText = Color(0xFFF4F2FA)
private val WebDim = Color(0x9EF4F2FA)
private val WebFaint = Color(0x61F4F2FA)
private val WebAvatarBrush = Brush.linearGradient(
    0f to WebViolet, 0.55f to WebMagenta, 1f to WebCyan
)
private val WebUserBrush = Brush.linearGradient(listOf(WebViolet, WebMagenta))

/** Web wala background: gehra rang + teen naram rang-birange glow. */
@Composable
private fun WebGlowBackground() {
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier = Modifier.fillMaxSize().background(WebBg)
    ) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        Box(
            Modifier.fillMaxSize().background(
                Brush.radialGradient(
                    listOf(Color(0x478B5CF6), Color.Transparent),
                    center = Offset(w * 0.15f, -h * 0.05f), radius = w * 0.85f
                )
            )
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.radialGradient(
                    listOf(Color(0x2922D3EE), Color.Transparent),
                    center = Offset(w * 0.90f, 0f), radius = w * 0.80f
                )
            )
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.radialGradient(
                    listOf(Color(0x24D946EF), Color.Transparent),
                    center = Offset(w * 0.50f, h * 1.15f), radius = w * 1.0f
                )
            )
        )
    }
}

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
@Composable
fun ChatScreen(viewModel: HomeViewModel, onBack: () -> Unit) {
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val state by viewModel.connectionState.collectAsStateWithLifecycle()
    val active by viewModel.active.collectAsStateWithLifecycle()
    val chatBusy by viewModel.chatBusy.collectAsStateWithLifecycle()
    val streamingText by viewModel.streamingText.collectAsStateWithLifecycle()
    var draft by remember { mutableStateOf("") }
    var pickedImages by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var pickedDocs by remember { mutableStateOf<List<Pair<Uri, String>>>(emptyList()) }
    var showAttachSheet by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }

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
    LaunchedEffect(messages.size, chatBusy, streamingText) {
        if (messages.isEmpty()) return@LaunchedEffect
        // The typing bubble sits one past the last message.
        val target = if (chatBusy) messages.size else messages.lastIndex
        val lastIsMine = messages.lastOrNull()?.role == ChatMessage.Role.USER
        if (!initialScrollDone) {
            // Open the chat at the very latest message.
            initialScrollDone = true
            listState.scrollToItem(target)
        } else if (atBottom || lastIsMine) {
            // My own sends always pin to the bottom (WhatsApp behaviour);
            // incoming replies only follow when I am already at the bottom.
            listState.animateScrollToItem(target)
            if (messages.lastOrNull()?.imagePath != null) {
                // A photo bubble settles a beat later — re-pin so the
                // photo lands fully in view without a manual scroll.
                delay(350)
                listState.animateScrollToItem(target)
            }
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(6)
    ) { uris ->
        if (uris.isNotEmpty()) {
            pickedImages = (pickedImages + uris).distinct().take(6)
            pickedDocs = emptyList()
        }
    }

    // Direct camera: the photo is written to a cache file through
    // FileProvider, then flows into the same preview + send path as a
    // gallery pick. No CAMERA permission needed — the camera app itself
    // takes the picture.
    val context = androidx.compose.ui.platform.LocalContext.current
    fun displayName(uri: Uri): String = try {
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
        }
    } catch (e: Exception) {
        null
    } ?: "Document"
    val docPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            pickedDocs = (pickedDocs + uris.map { it to displayName(it) }).take(5)
            pickedImages = emptyList()
        }
    }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        if (success) pendingCameraUri?.let { uri ->
            pickedImages = (pickedImages + uri).take(6)
            pickedDocs = emptyList()
        }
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

    Box(modifier = Modifier.fillMaxSize()) {
        WebGlowBackground()

        Column(
            modifier = Modifier.fillMaxSize()
                .statusBarsPadding()
                .imePadding()
        ) {
            // ── Header (web jaisa) ──────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xB80B0A12))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.06f))
                        .border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                        .clickable { onBack() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = WebText,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Spacer(Modifier.width(11.dp))
                // Avatar
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .shadow(8.dp, CircleShape)
                        .clip(CircleShape)
                        .background(WebAvatarBrush),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "M",
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 19.sp
                    )
                }
                Spacer(Modifier.width(11.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "MYRA",
                        color = WebText,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 2.6.sp
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF34D399))
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (active) statusLabel(state) else "Online",
                            fontSize = 12.sp,
                            color = WebDim,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.06f))
                        .border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                        .clickable { confirmClear = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = "Clear chat",
                        tint = WebText,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
            Box(
                Modifier.fillMaxWidth().height(1.dp)
                    .background(Color.White.copy(alpha = 0.07f))
            )

            if (confirmClear) {
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { confirmClear = false },
                    title = { Text("Clear this chat?") },
                    text = {
                        Text("All messages in this chat will be deleted. MYRA's memory of you stays — clear that separately in Settings.")
                    },
                    confirmButton = {
                        androidx.compose.material3.TextButton(
                            onClick = {
                                viewModel.clearChat()
                                confirmClear = false
                            }
                        ) { Text("Clear") }
                    },
                    dismissButton = {
                        androidx.compose.material3.TextButton(
                            onClick = { confirmClear = false }
                        ) { Text("Cancel") }
                    }
                )
            }

            // ── Messages / empty state ──────────────────────────────
            if (messages.isEmpty()) {
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth()
                        .padding(horizontal = 30.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        "MYRA",
                        fontSize = 30.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 3.sp,
                        style = TextStyle(
                            brush = Brush.horizontalGradient(
                                listOf(WebViolet, WebMagenta, WebCyan)
                            )
                        )
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Assalam o alaikum. Main MYRA hoon — kuch bhi poochein, " +
                            "photo ya document bhejein, ya koi email likhwana ho " +
                            "to bas keh dein.",
                        fontSize = 14.sp,
                        lineHeight = 21.sp,
                        color = WebDim,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 8.dp)
                ) {
                    itemsIndexed(messages, key = { _, m -> m.id }) { index, message ->
                        val prev = messages.getOrNull(index - 1)
                        val next = messages.getOrNull(index + 1)
                        val groupEnd = next?.role != message.role
                        Column {
                            if (index > 0) {
                                Spacer(
                                    Modifier.height(
                                        if (prev?.role == message.role) 3.dp else 12.dp
                                    )
                                )
                            }
                            MessageBubble(message = message, showTail = groupEnd)
                        }
                    }
                    val streamNow = streamingText
                    if (streamNow != null) {
                        item {
                            MessageBubble(
                                message = ChatMessage(
                                    role = ChatMessage.Role.ASSISTANT,
                                    text = streamNow
                                ),
                                showTail = false
                            )
                        }
                    } else if (chatBusy) {
                        item { TypingBubble() }
                    }
                }
            }

            // ── Selected photos preview ─────────────────────────
            if (pickedImages.isNotEmpty()) {
                Surface(
                    color = Color.White.copy(alpha = 0.06f),
                    shape = RoundedCornerShape(16.dp),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp, Color.White.copy(alpha = 0.12f)
                    ),
                    modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            pickedImages.forEach { uri ->
                                Box {
                                    PickedImagePreview(uri = uri)
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .size(18.dp)
                                            .clip(CircleShape)
                                            .background(Color.Black.copy(alpha = 0.65f))
                                            .clickable {
                                                pickedImages = pickedImages.filterNot { it == uri }
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Filled.Close,
                                            contentDescription = "Remove photo",
                                            tint = Color.White,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.width(6.dp))
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (pickedImages.size > 1) {
                                    "${pickedImages.size} photos ready \u2014 type your question and send"
                                } else {
                                    "Photo ready \u2014 type your question and send"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = WebDim,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { pickedImages = emptyList() }) {
                                Icon(Icons.Filled.Close, contentDescription = "Remove all photos")
                            }
                        }
                    }
                }
            }

            // ── Selected documents preview ──────────────────────
            if (pickedDocs.isNotEmpty()) {
                Surface(
                    color = Color.White.copy(alpha = 0.06f),
                    shape = RoundedCornerShape(16.dp),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp, Color.White.copy(alpha = 0.12f)
                    ),
                    modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        pickedDocs.forEach { (uri, name) ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Filled.Description,
                                    contentDescription = "Document",
                                    tint = WebCyan,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    name,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = WebDim,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                IconButton(
                                    onClick = {
                                        pickedDocs = pickedDocs.filterNot { it.first == uri }
                                    }
                                ) {
                                    Icon(
                                        Icons.Filled.Close,
                                        contentDescription = "Remove document",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            if (pickedDocs.size > 1) {
                                "${pickedDocs.size} documents ready \u2014 type your question and send"
                            } else {
                                "Document ready \u2014 type your question and send"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = WebFaint
                        )
                    }
                }
            }

            // ── Input bar (glass pill) ──────────────────────────────
            Surface(
                color = Color.White.copy(alpha = 0.06f),
                shape = RoundedCornerShape(28.dp),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp, Color.White.copy(alpha = 0.13f)
                ),
                shadowElevation = 8.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)
            ) {
                Row(
                    modifier = Modifier.padding(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.08f))
                            .border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                            .clickable { showAttachSheet = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.Add,
                            contentDescription = "Attach",
                            tint = Color.White.copy(alpha = 0.9f),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    TextField(
                        value = draft,
                        onValueChange = { draft = it },
                        modifier = Modifier.weight(1f),
                        placeholder = {
                            Text(
                                if (pickedDocs.isNotEmpty()) "Ask about the documents…"
                                else if (pickedImages.isNotEmpty()) "Ask about the photos…"
                                else "Type a message…",
                                color = WebFaint
                            )
                        },
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            focusedTextColor = WebText,
                            unfocusedTextColor = WebText,
                            cursorColor = WebCyan
                        ),
                        maxLines = 4
                    )
                    // Send — aurora circle
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .shadow(8.dp, CircleShape)
                            .clip(CircleShape)
                            .background(WebUserBrush)
                            .clickable {
                                if (pickedDocs.isNotEmpty()) {
                                    viewModel.sendDocumentQuestion(pickedDocs, draft)
                                    pickedDocs = emptyList()
                                    draft = ""
                                } else if (pickedImages.isNotEmpty()) {
                                    viewModel.sendPhotoQuestion(pickedImages, draft)
                                    pickedImages = emptyList()
                                    draft = ""
                                } else if (draft.isNotBlank()) {
                                    viewModel.sendChatText(draft)
                                    draft = ""
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // ── Attach sheet (ChatGPT style) ──────────────────────
            if (showAttachSheet) {
                Dialog(
                    onDismissRequest = { showAttachSheet = false },
                    properties = DialogProperties(usePlatformDefaultWidth = false)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(
                                indication = null,
                                interactionSource = remember { MutableInteractionSource() }
                            ) { showAttachSheet = false },
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Surface(
                            color = Color(0xFF1E1C26),
                            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(
                                    indication = null,
                                    interactionSource = remember { MutableInteractionSource() }
                                ) {}
                        ) {
                            Column(
                                modifier = Modifier
                                    .navigationBarsPadding()
                                    .padding(horizontal = 10.dp, vertical = 14.dp)
                            ) {
                                AttachRow(Icons.Filled.PhotoCamera, "Take a photo") {
                                    showAttachSheet = false
                                    launchCamera()
                                }
                                AttachRow(Icons.Filled.AddPhotoAlternate, "Choose from gallery") {
                                    showAttachSheet = false
                                    photoPicker.launch(
                                        PickVisualMediaRequest(
                                            ActivityResultContracts.PickVisualMedia.ImageOnly
                                        )
                                    )
                                }
                                AttachRow(Icons.Filled.Description, "Attach documents") {
                                    showAttachSheet = false
                                    docPicker.launch(arrayOf("application/pdf", "text/*"))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
@Composable
private fun AttachRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.08f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = label,
                tint = Color.White.copy(alpha = 0.9f),
                modifier = Modifier.size(21.dp)
            )
        }
        Spacer(Modifier.width(14.dp))
        Text(label, color = WebText, fontSize = 16.sp)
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
            modifier = Modifier.size(54.dp).clip(RoundedCornerShape(12.dp))
        )
    }
}

private fun statusLabel(state: ConnectionState): String = when (state) {
    ConnectionState.IDLE -> "Voice is off — chat is on"
    ConnectionState.CONNECTING -> "Connecting…"
    ConnectionState.CONNECTED -> "Online"
    ConnectionState.LISTENING -> "Listening…"
    ConnectionState.SPEAKING -> "Speaking…"
    ConnectionState.RECONNECTING -> "Reconnecting…"
    ConnectionState.ERROR -> "Voice issue — chat is on"
}

@Composable
private fun MiniAvatar() {
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(WebAvatarBrush),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "M",
            color = Color.White,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 12.sp
        )
    }
}

/** Web wala bubble: gol konay, neeche wala ek kona chhota (6dp). */
private fun webBubbleShape(isUser: Boolean): RoundedCornerShape =
    if (isUser) {
        RoundedCornerShape(
            topStart = 20.dp, topEnd = 20.dp,
            bottomEnd = 6.dp, bottomStart = 20.dp
        )
    } else {
        RoundedCornerShape(
            topStart = 20.dp, topEnd = 20.dp,
            bottomEnd = 20.dp, bottomStart = 6.dp
        )
    }

@Composable
private fun TypingBubble() {
    val transition = rememberInfiniteTransition(label = "typing")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = LinearEasing)
        ),
        label = "typingPhase"
    )
    Column {
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            MiniAvatar()
            Spacer(Modifier.width(7.dp))
            Box(
                modifier = Modifier
                    .background(Color.White.copy(alpha = 0.07f), webBubbleShape(false))
                    .border(1.dp, Color.White.copy(alpha = 0.09f), webBubbleShape(false))
                    .padding(horizontal = 15.dp, vertical = 14.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(3) { i ->
                        val lift = (sin(phase - i * 0.55f) + 1f) / 2f
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .graphicsLayer { translationY = -lift * 5f }
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.75f))
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(message: ChatMessage, showTail: Boolean = true) {
    val isUser = message.role == ChatMessage.Role.USER
    val time = remember(message.timestamp) {
        SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(message.timestamp))
    }
    val shape = webBubbleShape(isUser)
    val maxBubbleWidth = (LocalConfiguration.current.screenWidthDp * 0.78f).dp
    val bubbleContext = androidx.compose.ui.platform.LocalContext.current
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    fun openDocument(path: String) {
        try {
            val file = File(path)
            val uri = androidx.core.content.FileProvider.getUriForFile(
                bubbleContext, "${bubbleContext.packageName}.fileprovider", file
            )
            val mime = when (file.extension.lowercase()) {
                "pdf" -> "application/pdf"
                "txt", "md" -> "text/plain"
                "csv" -> "text/csv"
                "json" -> "application/json"
                else -> "*/*"
            }
            val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            bubbleContext.startActivity(
                android.content.Intent.createChooser(intent, "Open document")
            )
        } catch (e: Exception) {
            android.widget.Toast.makeText(
                bubbleContext, "Couldn't open the document", android.widget.Toast.LENGTH_SHORT
            ).show()
        }
    }
    // Soft entrance: each bubble fades and rises into place.
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val enter by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(260),
        label = "bubbleIn"
    )
    val docPaths = remember(message.docPath) {
        message.docPath?.split("\n")?.filter { it.isNotBlank() } ?: emptyList()
    }
    val docNames = remember(message.docName) {
        message.docName?.split("\n") ?: emptyList()
    }
    // Decode the photos up here so the bubble can hug a single photo's
    // width (WhatsApp style); several photos render as an album grid.
    val bitmaps = remember(message.imagePath) {
        message.imagePath?.split("\n")?.filter { it.isNotBlank() }?.mapNotNull { path ->
            try {
                BitmapFactory.decodeFile(path)?.asImageBitmap()
            } catch (e: Exception) {
                null
            }
        } ?: emptyList()
    }
    val bitmap = bitmaps.firstOrNull()
    val photoSize: Pair<Float, Float>? = if (bitmaps.size == 1) {
        bitmap?.let { bmp ->
            val aspect = bmp.width.toFloat() / bmp.height.toFloat()
            if (aspect >= 262f / 340f) {
                262f to (262f / aspect)
            } else {
                (340f * aspect) to 340f
            }
        }
    } else {
        null
    }
    val hasPhoto = bitmaps.isNotEmpty()
    var fullIndex by remember { mutableStateOf<Int?>(null) }

    @Composable
    fun TimePill() {
        Box(
            modifier = Modifier
                .padding(6.dp)
                .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            Text(
                text = time,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
                color = Color.White
            )
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().graphicsLayer {
                alpha = enter
                translationY = (1f - enter) * 26f
            },
            horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
            verticalAlignment = Alignment.Bottom
        ) {
            if (!isUser) {
                MiniAvatar()
                Spacer(Modifier.width(7.dp))
            }
            Box(
                modifier = Modifier
                    .then(
                        when {
                            photoSize != null -> Modifier.width((photoSize.first + 8f).dp)
                            bitmaps.size > 1 -> Modifier.width(296.dp)
                            else -> Modifier.widthIn(max = maxBubbleWidth)
                        }
                    )
                    .then(
                        if (isUser) {
                            Modifier.shadow(6.dp, shape)
                                .background(WebUserBrush, shape)
                        } else {
                            Modifier.background(Color.White.copy(alpha = 0.07f), shape)
                                .border(1.dp, Color.White.copy(alpha = 0.09f), shape)
                        }
                    )
                    .pointerInput(message.id) {
                        detectTapGestures(
                            onLongPress = {
                                if (message.text.isNotBlank()) {
                                    clipboard.setText(
                                        androidx.compose.ui.text.AnnotatedString(message.text)
                                    )
                                    android.widget.Toast.makeText(
                                        bubbleContext, "Copied",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        )
                    }
            ) {
                Column(
                    modifier = Modifier.padding(
                        horizontal = if (hasPhoto) 4.dp else 13.dp,
                        vertical = if (hasPhoto) 4.dp else 10.dp
                    )
                ) {
                    if (bitmap != null && photoSize != null) {
                        Box(
                            modifier = Modifier
                                .size(photoSize.first.dp, photoSize.second.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .border(
                                    1.dp,
                                    Color.White.copy(alpha = 0.14f),
                                    RoundedCornerShape(16.dp)
                                )
                                .clickable { fullIndex = 0 }
                        ) {
                            Image(
                                bitmap = bitmap,
                                contentDescription = "Attached photo",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(modifier = Modifier.align(Alignment.BottomEnd)) {
                                TimePill()
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                    if (bitmaps.size > 1) {
                        Box {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                bitmaps.chunked(2).forEach { rowBitmaps ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        rowBitmaps.forEach { bmp ->
                                            val idx = bitmaps.indexOf(bmp)
                                            Image(
                                                bitmap = bmp,
                                                contentDescription = "Attached photo",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(142.dp)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .border(
                                                        1.dp,
                                                        Color.White.copy(alpha = 0.14f),
                                                        RoundedCornerShape(12.dp)
                                                    )
                                                    .clickable { fullIndex = idx }
                                            )
                                        }
                                    }
                                }
                            }
                            Box(modifier = Modifier.align(Alignment.BottomEnd)) {
                                TimePill()
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                    if (docPaths.isNotEmpty()) {
                        docPaths.forEachIndexed { i, path ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.Black.copy(alpha = 0.25f))
                                    .clickable { openDocument(path) }
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Filled.Description,
                                    contentDescription = "Document",
                                    tint = Color.White,
                                    modifier = Modifier.size(28.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(
                                        docNames.getOrNull(i) ?: "Document",
                                        color = Color.White,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "Tap to open",
                                        color = Color.White.copy(alpha = 0.7f),
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                        }
                    }
                    if (message.text.isNotBlank()) {
                        MarkdownText(
                            text = message.text,
                            color = WebText,
                            style = TextStyle(fontSize = 16.sp, lineHeight = 23.sp),
                            modifier = if (hasPhoto) {
                                Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            } else {
                                Modifier
                            }
                        )
                    }
                    if (!hasPhoto) {
                        Text(
                            text = time,
                            fontSize = 10.sp,
                            color = if (isUser) Color.White.copy(alpha = 0.55f) else WebFaint,
                            modifier = Modifier.align(Alignment.End).padding(top = 4.dp)
                        )
                    }
                }
            }
        }
        if (!isUser && message.text.isNotBlank()) {
            Row(
                modifier = Modifier.padding(start = 35.dp, top = 1.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        clipboard.setText(
                            androidx.compose.ui.text.AnnotatedString(message.text)
                        )
                        android.widget.Toast.makeText(
                            bubbleContext, "Copied", android.widget.Toast.LENGTH_SHORT
                        ).show()
                    },
                    modifier = Modifier.size(29.dp)
                ) {
                    Icon(
                        Icons.Filled.ContentCopy,
                        contentDescription = "Copy",
                        tint = Color.White.copy(alpha = 0.55f),
                        modifier = Modifier.size(15.dp)
                    )
                }
                IconButton(
                    onClick = {
                        val shareIntent = android.content.Intent(
                            android.content.Intent.ACTION_SEND
                        ).apply {
                            type = "text/plain"
                            putExtra(android.content.Intent.EXTRA_TEXT, message.text)
                        }
                        bubbleContext.startActivity(
                            android.content.Intent.createChooser(shareIntent, "Share")
                        )
                    },
                    modifier = Modifier.size(29.dp)
                ) {
                    Icon(
                        Icons.Filled.Share,
                        contentDescription = "Share",
                        tint = Color.White.copy(alpha = 0.55f),
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }

    fullIndex?.let { idx ->
        val fullBitmap = bitmaps.getOrNull(idx)
        if (fullBitmap != null) {
            Dialog(
                onDismissRequest = { fullIndex = null },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                        .clickable { fullIndex = null },
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = fullBitmap,
                        contentDescription = "Photo, full screen",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                    IconButton(
                        onClick = { fullIndex = null },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(14.dp)
                    ) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = "Close",
                            tint = Color.White
                        )
                    }
                }
            }
        }
    }
}
