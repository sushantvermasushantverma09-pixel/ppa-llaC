package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.ChatMessage
import com.example.data.model.UiState
import com.example.ui.theme.LocalQuadCallColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val QuickEmojis = listOf("👍", "❤️", "😂", "🔥", "🎉", "👏", "🙌", "🎧")

@Composable
fun ChatThreadScreen(
    currentUserId: String,
    peerName: String,
    peerPhone: String,
    messagesState: UiState<List<ChatMessage>>,
    wallpaperUriString: String? = null,
    songUriString: String? = null,
    onWallpaperChanged: (String?) -> Unit = {},
    onSongChanged: (String?) -> Unit = {},
    onBack: () -> Unit,
    onVoiceCall: () -> Unit,
    onVideoCall: () -> Unit,
    onSendMessage: (String) -> Unit,
    onShowMessage: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val extraColors = LocalQuadCallColors.current

    val bgDeepNavy = Color(0xFF0B1020)
    val barSurface = Color(0xFF141B2D)
    val bubbleOutgoing = extraColors.outgoingBubble
    val bubbleIncoming = extraColors.incomingBubble
    val cyanAccent = Color(0xFF38BDF8)
    val textWhite = Color(0xFFF8FAFC)
    val textMuted = Color(0xFF94A3B8)
    val borderSlate = Color(0xFF232D4B)

    var draft by remember { mutableStateOf("") }
    var showMenu by remember { mutableStateOf(false) }
    var showThemeSheet by remember { mutableStateOf(false) }
    var showSearchBar by remember { mutableStateOf(false) }
    var showEmojiBar by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var isSongPlaying by remember(songUriString) { mutableStateOf(false) }

    val wallpaperUri = remember(wallpaperUriString) {
        wallpaperUriString?.takeIf { it.isNotBlank() }?.let { runCatching { Uri.parse(it) }.getOrNull() }
    }
    val songUri = remember(songUriString) {
        songUriString?.takeIf { it.isNotBlank() }?.let { runCatching { Uri.parse(it) }.getOrNull() }
    }

    val listState = rememberLazyListState()
    val timeFormat = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }
    val messages = (messagesState as? UiState.Success)?.data.orEmpty()

    val visibleMessages = remember(messages, searchQuery) {
        val q = searchQuery.trim()
        if (q.isBlank()) messages
        else messages.filter { it.text.contains(q, ignoreCase = true) }
    }

    LaunchedEffect(visibleMessages.size) {
        if (visibleMessages.isNotEmpty()) {
            listState.animateScrollToItem(visibleMessages.lastIndex)
        }
    }

    // Background Music Player (safely pauses/releases on screen exit or call launch)
    val mediaPlayer = remember { MediaPlayer() }
    var mediaPlayerReleased by remember { mutableStateOf(false) }

    DisposableEffect(songUri, isSongPlaying) {
        if (!mediaPlayerReleased) {
            runCatching {
                if (songUri != null && isSongPlaying) {
                    mediaPlayer.reset()
                    mediaPlayer.setDataSource(context, songUri)
                    mediaPlayer.isLooping = true
                    mediaPlayer.setVolume(0.35f, 0.35f)
                    mediaPlayer.prepare()
                    mediaPlayer.start()
                } else if (mediaPlayer.isPlaying) {
                    mediaPlayer.pause()
                }
            }.onFailure {
                isSongPlaying = false
            }
        }
        onDispose {
            if (!mediaPlayerReleased) {
                runCatching {
                    if (mediaPlayer.isPlaying) mediaPlayer.pause()
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            mediaPlayerReleased = true
            runCatching {
                if (mediaPlayer.isPlaying) mediaPlayer.stop()
                mediaPlayer.release()
            }
        }
    }

    val wallpaperPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            onWallpaperChanged(uri.toString())
        }
    }

    val animationPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            onWallpaperChanged(uri.toString())
        }
    }

    val songPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            onSongChanged(uri.toString())
            isSongPlaying = true
        }
    }

    val voiceInputLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
            if (!spoken.isNullOrBlank()) {
                draft = if (draft.isBlank()) spoken else "${draft.trimEnd()} $spoken"
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgDeepNavy)
            .imePadding()
    ) {
        // 1. Background Layer (Custom Wallpaper / GIF or Midnight Indigo Lightning Gradient)
        if (wallpaperUri != null) {
            AsyncImage(
                model = wallpaperUri,
                contentDescription = "Chat Wallpaper",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x660B1020))
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF1A1033),
                                Color(0xFF2D163E),
                                bgDeepNavy
                            )
                        )
                    )
            )
        }

        Column(modifier = Modifier.fillMaxSize()) {
            // 2. Top Bar (Back, Avatar, Name, Music Pill, Video Call, Voice Call, 3-Dots Menu)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(barSurface.copy(alpha = 0.94f))
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("chat_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back to Chats",
                        tint = textWhite
                    )
                }

                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(borderSlate),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = peerName.firstOrNull()?.uppercaseChar()?.toString() ?: "Q",
                        color = textWhite,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = peerName,
                            color = textWhite,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSongPlaying) cyanAccent.copy(alpha = 0.25f) else borderSlate,
                            modifier = Modifier
                                .clickable {
                                    if (songUri == null) {
                                        showThemeSheet = true
                                    } else {
                                        isSongPlaying = !isSongPlaying
                                    }
                                }
                                .testTag("chat_music_toggle_pill")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = if (isSongPlaying) "Pause background music" else "Background music",
                                tint = if (isSongPlaying) cyanAccent else textMuted,
                                modifier = Modifier
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                    .size(14.dp)
                            )
                        }
                    }
                    Text(
                        text = peerPhone.takeIf { it.isNotBlank() && it != "QuadCall contact" }
                            ?: "QuadCall • End-to-end encrypted",
                        color = textMuted,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = {
                        isSongPlaying = false
                        onVideoCall()
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("chat_video_call_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Videocam,
                        contentDescription = "Video call $peerName",
                        tint = cyanAccent
                    )
                }

                IconButton(
                    onClick = {
                        isSongPlaying = false
                        onVoiceCall()
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("chat_voice_call_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Call,
                        contentDescription = "Voice call $peerName",
                        tint = cyanAccent
                    )
                }

                Box {
                    IconButton(
                        onClick = { showMenu = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("chat_more_menu_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "Chat options",
                            tint = textWhite
                        )
                    }
                    DropdownMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false },
                        modifier = Modifier.background(barSurface)
                    ) {
                        DropdownMenuItem(
                            text = { Text("New group call (4-person)", color = textWhite, fontSize = 14.sp) },
                            onClick = {
                                showMenu = false
                                isSongPlaying = false
                                onVideoCall()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Search messages", color = textWhite, fontSize = 14.sp) },
                            onClick = {
                                showMenu = false
                                showSearchBar = !showSearchBar
                                if (!showSearchBar) searchQuery = ""
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Chat theme & wallpaper", color = textWhite, fontSize = 14.sp) },
                            onClick = {
                                showMenu = false
                                showThemeSheet = true
                            }
                        )
                        if (songUri != null) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (isSongPlaying) "Pause background song" else "Play background song",
                                        color = textWhite,
                                        fontSize = 14.sp
                                    )
                                },
                                onClick = {
                                    showMenu = false
                                    isSongPlaying = !isSongPlaying
                                }
                            )
                        }
                    }
                }
            }

            // Optional In-Chat Search Bar
            AnimatedVisibility(visible = showSearchBar) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(barSurface)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        textStyle = TextStyle(color = textWhite, fontSize = 14.sp),
                        cursorBrush = SolidColor(cyanAccent),
                        modifier = Modifier
                            .weight(1f)
                            .background(bgDeepNavy, RoundedCornerShape(20.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .testTag("chat_search_input"),
                        decorationBox = { inner ->
                            if (searchQuery.isEmpty()) {
                                Text("Search messages...", color = textMuted, fontSize = 14.sp)
                            }
                            inner()
                        }
                    )
                    IconButton(
                        onClick = {
                            showSearchBar = false
                            searchQuery = ""
                        },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close Search",
                            tint = textMuted
                        )
                    }
                }
            }

            // 3. Real Firestore Messages List
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when (messagesState) {
                    is UiState.Loading -> {
                        CircularProgressIndicator(
                            color = cyanAccent,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                    is UiState.Error -> {
                        Text(
                            text = messagesState.message,
                            color = extraColors.endCallRed,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(20.dp)
                        )
                    }
                    is UiState.Success -> {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(vertical = 12.dp)
                        ) {
                            item {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "Today",
                                        color = textMuted,
                                        fontSize = 12.sp,
                                        modifier = Modifier
                                            .background(barSurface.copy(alpha = 0.85f), RoundedCornerShape(10.dp))
                                            .padding(horizontal = 12.dp, vertical = 4.dp)
                                    )
                                    Row(
                                        modifier = Modifier
                                            .background(barSurface.copy(alpha = 0.78f), RoundedCornerShape(12.dp))
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Lock,
                                            contentDescription = null,
                                            tint = cyanAccent,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = "Calls & chats are end-to-end encrypted",
                                            color = textMuted,
                                            fontSize = 11.5.sp
                                        )
                                    }
                                }
                            }

                            if (visibleMessages.isEmpty()) {
                                item {
                                    Text(
                                        text = if (searchQuery.isNotBlank()) {
                                            "No messages matching \"$searchQuery\"."
                                        } else {
                                            "Say hi to $peerName or tap the Voice or Video icon above to ring directly via LiveKit."
                                        },
                                        color = textMuted,
                                        fontSize = 13.sp,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 24.dp, vertical = 28.dp)
                                    )
                                }
                            } else {
                                items(
                                    visibleMessages,
                                    key = { it.id.ifBlank { "${it.senderUid}_${it.text.hashCode()}" } }
                                ) { msg ->
                                    val isOutgoing = msg.senderUid == currentUserId
                                    val tsMillis = msg.createdAt?.let {
                                        it.seconds * 1000L + (it.nanoseconds / 1_000_000L)
                                    } ?: System.currentTimeMillis()
                                    val timeText = timeFormat.format(Date(tsMillis))

                                    ChatBubbleRow(
                                        text = msg.text,
                                        time = timeText,
                                        isOutgoing = isOutgoing,
                                        outgoingColor = bubbleOutgoing,
                                        incomingColor = bubbleIncoming,
                                        cyanAccent = cyanAccent
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Optional Quick Emoji Strip
            AnimatedVisibility(visible = showEmojiBar) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(barSurface.copy(alpha = 0.96f))
                        .border(1.dp, borderSlate, RoundedCornerShape(18.dp))
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    QuickEmojis.forEach { emoji ->
                        TextButton(
                            onClick = {
                                if (draft.length + emoji.length <= 2000) {
                                    draft += emoji
                                }
                            },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Text(text = emoji, fontSize = 20.sp)
                        }
                    }
                }
            }

            // 4. Bottom Rounded Input Bar (Emoji, Message, Attach Theme, Camera Wallpaper, Cyan Mic/Send)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(28.dp))
                        .background(barSurface.copy(alpha = 0.96f))
                        .border(1.dp, borderSlate, RoundedCornerShape(28.dp))
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { showEmojiBar = !showEmojiBar },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("chat_emoji_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.EmojiEmotions,
                            contentDescription = "Quick emojis",
                            tint = if (showEmojiBar) cyanAccent else textMuted
                        )
                    }
                    BasicTextField(
                        value = draft,
                        onValueChange = { draft = it.take(2000) },
                        textStyle = TextStyle(color = textWhite, fontSize = 15.sp),
                        cursorBrush = SolidColor(cyanAccent),
                        maxLines = 4,
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 8.dp)
                            .testTag("chat_message_input"),
                        decorationBox = { inner ->
                            if (draft.isEmpty()) {
                                Text("Message $peerName", color = textMuted, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            inner()
                        }
                    )
                    IconButton(
                        onClick = { showThemeSheet = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("chat_attach_theme_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AttachFile,
                            contentDescription = "Chat theme and background",
                            tint = textMuted
                        )
                    }
                    IconButton(
                        onClick = {
                            wallpaperPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("chat_wallpaper_picker_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoCamera,
                            contentDescription = "Choose wallpaper photo",
                            tint = textMuted
                        )
                    }
                }

                // Bright Electric Cyan Send / Voice Dictation Button
                IconButton(
                    onClick = {
                        val toSend = draft.trim()
                        if (toSend.isNotEmpty()) {
                            onSendMessage(toSend)
                            draft = ""
                            showEmojiBar = false
                        } else {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(
                                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                                )
                                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak message to $peerName")
                            }
                            runCatching { voiceInputLauncher.launch(intent) }.onFailure {
                                onShowMessage("Type a message to send to $peerName")
                            }
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(cyanAccent)
                        .testTag("chat_send_button")
                ) {
                    Icon(
                        imageVector = if (draft.isNotBlank()) {
                            Icons.AutoMirrored.Rounded.Send
                        } else {
                            Icons.Rounded.Mic
                        },
                        contentDescription = if (draft.isNotBlank()) "Send message" else "Voice to text message",
                        tint = bgDeepNavy
                    )
                }
            }
        }

        // 5. Chat Theme Picker Dialog (Wallpaper, Animation/GIF, Background Song)
        if (showThemeSheet) {
            AlertDialog(
                onDismissRequest = { showThemeSheet = false },
                containerColor = barSurface,
                title = {
                    Text("Chat Theme & Background", color = textWhite, fontWeight = FontWeight.Bold)
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                wallpaperPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                                showThemeSheet = false
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = bubbleOutgoing),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Icon(Icons.Rounded.Wallpaper, contentDescription = null, tint = textWhite)
                            Spacer(Modifier.width(8.dp))
                            Text("Choose Wallpaper (Photo)", color = textWhite)
                        }

                        Button(
                            onClick = {
                                animationPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                )
                                showThemeSheet = false
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = bubbleIncoming),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Icon(Icons.Rounded.Animation, contentDescription = null, tint = cyanAccent)
                            Spacer(Modifier.width(8.dp))
                            Text("Choose Animation / GIF", color = textWhite)
                        }

                        Button(
                            onClick = {
                                songPicker.launch(arrayOf("audio/*"))
                                showThemeSheet = false
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = bubbleIncoming),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = cyanAccent)
                            Spacer(Modifier.width(8.dp))
                            Text("Choose Background Song (MP3)", color = textWhite)
                        }

                        TextButton(
                            onClick = {
                                onWallpaperChanged(null)
                                onSongChanged(null)
                                isSongPlaying = false
                                showThemeSheet = false
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Text("Reset to Default Theme", color = textMuted)
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showThemeSheet = false }) {
                        Text("Close", color = cyanAccent)
                    }
                }
            )
        }
    }
}

@Composable
private fun ChatBubbleRow(
    text: String,
    time: String,
    isOutgoing: Boolean,
    outgoingColor: Color,
    incomingColor: Color,
    cyanAccent: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isOutgoing) Arrangement.End else Arrangement.Start
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 285.dp)
                .clip(
                    RoundedCornerShape(
                        topStart = 16.dp,
                        topEnd = 16.dp,
                        bottomStart = if (isOutgoing) 16.dp else 4.dp,
                        bottomEnd = if (isOutgoing) 4.dp else 16.dp
                    )
                )
                .background(if (isOutgoing) outgoingColor else incomingColor)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Text(
                text = text,
                color = if (isOutgoing) Color.White else MaterialTheme.colorScheme.onSurface,
                fontSize = 14.5.sp,
                lineHeight = 20.sp
            )

            Spacer(modifier = Modifier.height(3.dp))
            Row(
                modifier = Modifier.align(Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = time,
                    color = if (isOutgoing) Color(0xFFCBD5E1) else LocalQuadCallColors.current.mutedText,
                    fontSize = 10.5.sp
                )
                if (isOutgoing) {
                    Text(
                        text = "✓✓",
                        color = cyanAccent,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
