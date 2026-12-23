package com.example.myapplication.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.myapplication.models.ConversationDto
import com.example.myapplication.models.MessageDto
import com.example.myapplication.models.MessageRequest
import com.example.myapplication.api_service.RetrofitClient
import com.example.myapplication.ui.*
import com.example.myapplication.ui.components.*
import com.example.myapplication.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What a conversation is about. Each person, trip and alert has its own thread. */
enum class ChatKind {
    Person, Trip, Alert;

    companion object {
        fun from(value: String?): ChatKind = entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: Person
    }
}

private const val POLL_MS = 4_000L

/** Tapping one fills the box, so it can still be changed before sending. */
private val QUICK_MESSAGES get() = listOf(tr("Where are you?"), tr("Are you okay?"), tr("I'm on my way."), tr("Stay where you are."), tr("Call me when you can."))

@Composable
fun ChatScreen(kind: ChatKind, targetId: Int, onBack: () -> Unit) {
    val conversation = rememberLoader(kind, targetId) {
        when (kind) {
            ChatKind.Person -> RetrofitClient.api.personConversation(targetId)
            ChatKind.Trip -> RetrofitClient.api.tripConversation(targetId)
            ChatKind.Alert -> RetrofitClient.api.alertConversation(targetId)
        }
    }

    AppScaffold(title = conversation.data?.title?.replace("Emergency", tr("Emergency")) ?: tr("Messages"), onBack = onBack) { padding ->
        LoadContent(conversation, Modifier.padding(padding)) { convo ->
            ChatThread(
                convo,
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .consumeWindowInsets(padding)
                    .imePadding()
            )
        }
    }
}

@Composable
private fun ChatThread(convo: ConversationDto, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    val messages = remember(convo.id) { mutableStateListOf<MessageDto>() }
    var loaded by remember(convo.id) { mutableStateOf(false) }
    var loadError by remember(convo.id) { mutableStateOf<String?>(null) }
    var draft by rememberSaveable_(convo.id)
    var sending by remember { mutableStateOf(false) }
    var sendError by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()

    // Initial load, then only what is new or has changed.
    LaunchedEffect(convo.id) {
        while (true) {
            try {
                // From the first one that wasn't heard yet, to learn when the glasses read it aloud.
                val waiting = messages.firstOrNull { it.isMine && it.heardAt == null }?.id
                val after = waiting?.minus(1) ?: messages.lastOrNull()?.id
                RetrofitClient.api.getMessages(convo.id, after).forEach { new ->
                    val at = messages.indexOfFirst { it.id == new.id }
                    if (at < 0) messages.add(new) else if (messages[at] != new) messages[at] = new
                }
                loaded = true
                loadError = null
            } catch (e: Exception) {
                if (!loaded) loadError = friendlyError(e)
            }
            delay(POLL_MS)
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    fun send() {
        val text = draft.trim()
        if (text.isEmpty() || sending) return
        sending = true
        sendError = null
        scope.launch {
            try {
                val sent = RetrofitClient.api.sendMessage(convo.id, MessageRequest(text))
                if (messages.none { it.id == sent.id }) messages.add(sent)
                draft = ""
            } catch (e: Exception) {
                sendError = friendlyError(e)
            } finally {
                sending = false
            }
        }
    }

    Column(modifier) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                !loaded && loadError != null -> EmptyState(
                    icon = Icons.Default.ChatBubbleOutline,
                    title = tr("Couldn't load messages"),
                    message = loadError!!
                )
                !loaded -> CircularProgressIndicator(color = Brand, modifier = Modifier.align(Alignment.Center))
                messages.isEmpty() -> EmptyState(
                    icon = Icons.Default.ChatBubbleOutline,
                    title = tr("No messages yet"),
                    message = tr("The glasses announce your message and read it when asked. Replies show up here.")
                )
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().padding(horizontal = Dimens.ScreenPadding),
                    contentPadding = PaddingValues(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(messages, key = { it.id }) { ChatMessageBubble(it) }
                }
            }
        }

        if (sendError != null) {
            Text(
                sendError!!,
                style = MaterialTheme.typography.bodySmall,
                color = Danger,
                modifier = Modifier.padding(horizontal = Dimens.ScreenPadding, vertical = 4.dp)
            )
        }

        if (loaded && draft.isEmpty()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = Dimens.ScreenPadding, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QUICK_MESSAGES.forEach { text ->
                    SuggestionChip(
                        onClick = { draft = text },
                        label = { Text(text, style = MaterialTheme.typography.labelMedium) },
                        shape = CircleShape,
                        colors = SuggestionChipDefaults.suggestionChipColors(containerColor = Surface, labelColor = Brand),
                        border = BorderStroke(1.dp, Line)
                    )
                }
            }
        }

        Surface(color = Surface, shadowElevation = 8.dp, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = Dimens.ScreenPadding, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { if (it.length <= 2000) draft = it },
                    placeholder = { Text(tr("Message for the glasses to read"), color = InkSubtle, style = MaterialTheme.typography.bodyMedium) },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    shape = RoundedCornerShape(24.dp),
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Default),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Brand,
                        unfocusedBorderColor = Line,
                        focusedContainerColor = Surface,
                        unfocusedContainerColor = Surface,
                        cursorColor = Brand
                    )
                )
                Spacer(Modifier.width(8.dp))
                val canSend = draft.isNotBlank() && !sending
                IconButton(
                    onClick = ::send,
                    enabled = canSend,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(if (canSend) Brand else Brand.copy(alpha = 0.4f))
                ) {
                    if (sending) {
                        CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = tr("Send"), tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberSaveable_(key: Any): MutableState<String> =
    androidx.compose.runtime.saveable.rememberSaveable(key) { mutableStateOf("") }

@Composable
private fun ChatMessageBubble(message: MessageDto) {
    val mine = message.isMine
    val shape = if (mine) RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp) else RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
        if (!mine) {
            Text(
                message.senderName,
                style = MaterialTheme.typography.labelSmall,
                color = InkSubtle,
                modifier = Modifier.padding(start = 4.dp, bottom = 2.dp)
            )
        }
        Surface(
            color = if (mine) Brand else BrandSoft,
            shape = shape,
            modifier = Modifier.widthIn(max = 300.dp)
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                RetrofitClient.absoluteUrl(message.mediaUrl)?.let { url ->
                    AsyncImage(
                        model = url,
                        contentDescription = tr("Photo"),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 200.dp)
                            .clip(RoundedCornerShape(10.dp))
                    )
                    if (message.content.isNotBlank()) Spacer(Modifier.height(6.dp))
                }
                if (message.content.isNotBlank()) {
                    Text(message.content, style = MaterialTheme.typography.bodyMedium, color = if (mine) Color.White else Ink)
                }
            }
        }
        Spacer(Modifier.height(2.dp))
        val heard = message.heardAt?.let { formatServerTime(it) }
        Text(
            when {
                !mine -> formatServerTime(message.createdAt)
                heard == null -> tr("{0}, not heard yet", formatServerTime(message.createdAt))
                else -> tr("Heard {0}", heard.midSentence())
            },
            style = MaterialTheme.typography.labelSmall,
            color = if (heard != null && mine) Brand else InkSubtle
        )
    }
}
