package com.luni.mediacenter

import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private data class ChatMsg(val fromUser: Boolean, val text: String, val results: List<MediaResult> = emptyList())

private val SUGGESTIONS = listOf(
    "find me a lofi mix",
    "what's in the news about space?",
    "recommend something to watch",
    "play some synthwave"
)

@Composable
fun RexaScreen(modifier: Modifier = Modifier, onPlay: (Playable) -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("rexa", Context.MODE_PRIVATE) }
    var apiKey by remember { mutableStateOf(prefs.getString("groq_key", "") ?: "") }
    var persona by remember { mutableStateOf(prefs.getString("persona", "sassy") ?: "sassy") }
    val agent = remember { RexaAgent() }
    val msgs = remember { mutableStateListOf<ChatMsg>() }
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("thinking...") }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    LaunchedEffect(msgs.size, busy) {
        val count = msgs.size + if (busy) 1 else 0
        if (count > 0) listState.animateScrollToItem(count - 1)
    }

    fun send(text: String) {
        val t = text.trim()
        if (t.isEmpty() || busy) return
        input = ""
        msgs += ChatMsg(true, t)
        busy = true
        scope.launch {
            val found = mutableListOf<MediaResult>()
            val reply = agent.ask(
                apiKey, persona, t,
                onStatus = { status = it },
                onResults = { found.clear(); found += it },
                onOpen = { url -> playableForUrl(url)?.let(onPlay) ?: openExternal(ctx, url) }
            )
            msgs += ChatMsg(false, reply, found.toList())
            busy = false
        }
    }

    Column(modifier) {
        if (apiKey.isBlank()) {
            KeySetup { key ->
                prefs.edit().putString("groq_key", key.trim()).apply()
                apiKey = key.trim()
            }
            return@Column
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("MOOD: ${persona.uppercase()}") {
                val names = REXA_PERSONAS.keys.toList()
                persona = names[(names.indexOf(persona) + 1) % names.size]
                prefs.edit().putString("persona", persona).apply()
            }
            Chip("CLEAR") { agent.reset(); msgs.clear() }
            Chip("KEY") {
                prefs.edit().remove("groq_key").apply()
                apiKey = ""
            }
        }
        Spacer(Modifier.height(10.dp))

        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (msgs.isEmpty() && !busy) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("ask me to find something.", color = Muted, fontFamily = Mono, fontSize = 13.sp)
                    SUGGESTIONS.forEach { s -> Chip(s) { send(s) } }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(msgs) { m -> Bubble(m, onPlay) }
                    if (busy) item {
                        Text("● $status", color = Muted, fontFamily = Mono, fontSize = 12.sp)
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        ChatInput(input, "message rexa...", { input = it }, { send(input) }, enabled = !busy)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun Bubble(m: ChatMsg, onPlay: (Playable) -> Unit) {
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = if (m.fromUser) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            Modifier
                .widthIn(max = 300.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (m.fromUser) Green else Panel)
                .border(1.dp, if (m.fromUser) Green else Border, RoundedCornerShape(14.dp))
                .padding(horizontal = 13.dp, vertical = 10.dp)
        ) {
            Text(m.text, color = if (m.fromUser) Bg else Green, fontFamily = Mono, fontSize = 13.sp, lineHeight = 19.sp)
        }
        m.results.forEach { ResultCard(it, onPlay) }
    }
}

@Composable
private fun Chip(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Panel)
            .border(1.dp, Border, RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) { Text(label, color = Muted, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 10.sp) }
}

@Composable
private fun KeySetup(onSave: (String) -> Unit) {
    var key by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("rexa needs a groq api key to think.", color = Green, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Text(
            "get a free one at console.groq.com, paste it below. it's saved only on this phone and sent only to Groq.",
            color = Muted, fontFamily = Mono, fontSize = 12.sp, lineHeight = 18.sp
        )
        ChatInput(key, "gsk_...", { key = it }, { if (key.isNotBlank()) onSave(key) }, secret = true)
        Chip("SAVE KEY") { if (key.isNotBlank()) onSave(key) }
    }
}

@Composable
private fun ChatInput(
    value: String, placeholder: String, onChange: (String) -> Unit, onSend: () -> Unit,
    enabled: Boolean = true, secret: Boolean = false
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Panel)
            .border(1.dp, Border, RoundedCornerShape(10.dp))
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(placeholder, color = Muted, fontFamily = Mono, fontSize = 14.sp)
            BasicTextField(
                value = value,
                onValueChange = onChange,
                enabled = enabled,
                singleLine = true,
                textStyle = TextStyle(color = Green, fontFamily = Mono, fontSize = 14.sp),
                cursorBrush = SolidColor(Green),
                visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSend() }),
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(if (enabled) Green else Border)
                .clickable(enabled = enabled) { onSend() }
                .padding(horizontal = 10.dp, vertical = 5.dp)
        ) { Text("↑", color = Bg, fontFamily = Mono, fontWeight = FontWeight.Black, fontSize = 14.sp) }
    }
}
