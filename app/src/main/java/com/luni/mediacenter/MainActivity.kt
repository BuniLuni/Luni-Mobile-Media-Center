package com.luni.mediacenter

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val TerminalBackground = Color(0xFF080D0B)
private val PanelBackground = Color(0xFF101A15)
private val TerminalGreen = Color(0xFF70F0A0)
private val MutedGreen = Color(0xFF8BAA96)
private val BorderGreen = Color(0xFF294B37)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                background = TerminalBackground,
                surface = PanelBackground,
                primary = TerminalGreen,
                onBackground = TerminalGreen,
                onSurface = TerminalGreen
            )) {
                LuniMediaCenter()
            }
        }
    }
}

private data class Section(
    val label: String,
    val title: String,
    val description: String
)

private val sections = listOf(
    Section("HOME", "SYSTEM OVERVIEW", "Your media, one terminal."),
    Section("IPTV", "LIVE TELEVISION", "M3U playlist support is coming first."),
    Section("RSS", "FEED READER", "Follow headlines and read articles."),
    Section("YOUTUBE", "VIDEO SEARCH", "Search and organize video content."),
    Section("MUSIC", "MUSIC LIBRARY", "Find music and build listening queues."),
    Section("NEWS", "NEWS DESK", "Search news sources and topics.")
)

@Composable
private fun LuniMediaCenter() {
    var activeSection by rememberSaveable { mutableStateOf("HOME") }
    var searchText by rememberSaveable { mutableStateOf("") }
    val section = sections.first { it.label == activeSection }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = TerminalBackground
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp, vertical = 16.dp)
        ) {
            Header()
            Spacer(Modifier.height(18.dp))
            SearchBox(
                value = searchText,
                onValueChange = { searchText = it }
            )
            Spacer(Modifier.height(16.dp))
            SectionNavigation(
                activeSection = activeSection,
                onSelect = { activeSection = it }
            )
            Spacer(Modifier.height(18.dp))
            Text(
                text = section.title,
                color = TerminalGreen,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 19.sp
            )
            Spacer(Modifier.height(5.dp))
            Text(
                text = section.description,
                color = MutedGreen,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(16.dp))
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(contentFor(activeSection, searchText)) { item ->
                    InfoPanel(title = item.first, detail = item.second)
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "LUNI MEDIA CENTER  //  BUILD 0.1.0",
                color = MutedGreen,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }
    }
}

@Composable
private fun Header() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "LUNI://MEDIA",
                color = TerminalGreen,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Black,
                fontSize = 24.sp
            )
            Text(
                text = "MOBILE MEDIA CENTER",
                color = MutedGreen,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                letterSpacing = 2.sp
            )
        }
        Text(
            text = "● ONLINE",
            color = TerminalGreen,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp
        )
    }
}

@Composable
private fun SearchBox(value: String, onValueChange: (String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(PanelBackground, RoundedCornerShape(8.dp))
            .border(1.dp, BorderGreen, RoundedCornerShape(8.dp))
            .padding(horizontal = 13.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(">", color = TerminalGreen, fontFamily = FontFamily.Monospace)
        Spacer(Modifier.padding(horizontal = 4.dp))
        Box(modifier = Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(
                    "Search all services...",
                    color = MutedGreen,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(
                    color = TerminalGreen,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }
        Text("⌕", color = TerminalGreen, fontSize = 18.sp)
    }
}

@Composable
private fun SectionNavigation(activeSection: String, onSelect: (String) -> Unit) {
    LazyColumn(
        modifier = Modifier.height(46.dp),
        verticalArrangement = Arrangement.Center
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                sections.forEach { section ->
                    val selected = activeSection == section.label
                    Box(
                        modifier = Modifier
                            .background(
                                if (selected) TerminalGreen else PanelBackground,
                                RoundedCornerShape(5.dp)
                            )
                            .border(1.dp, BorderGreen, RoundedCornerShape(5.dp))
                            .clickable { onSelect(section.label) }
                            .padding(horizontal = 10.dp, vertical = 9.dp)
                    ) {
                        Text(
                            text = section.label,
                            color = if (selected) TerminalBackground else MutedGreen,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoPanel(title: String, detail: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(PanelBackground, RoundedCornerShape(8.dp))
            .border(1.dp, BorderGreen, RoundedCornerShape(8.dp))
            .padding(15.dp)
    ) {
        Text(
            text = title,
            color = TerminalGreen,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = detail,
            color = MutedGreen,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            lineHeight = 18.sp
        )
    }
}

private fun contentFor(section: String, search: String): List<Pair<String, String>> {
    val query = search.trim()
    if (query.isNotEmpty()) {
        return listOf(
            "SEARCH REQUEST" to "Universal search is being wired up. Your query: $query",
            "COMING NEXT" to "Results from IPTV, RSS, YouTube, Music and News will appear here."
        )
    }

    return when (section) {
        "IPTV" -> listOf(
            "PLAYLISTS" to "No playlists imported yet.",
            "NEXT FEATURE" to "Import an M3U or M3U8 playlist, browse channel groups and save favorites."
        )
        "RSS" -> listOf(
            "SUBSCRIPTIONS" to "No feeds added yet.",
            "NEXT FEATURE" to "Add RSS or Atom feed URLs and browse the latest headlines."
        )
        "YOUTUBE" -> listOf(
            "VIDEO SEARCH" to "YouTube search integration is not connected yet.",
            "NOTE" to "Playback and search options will be implemented after the core app foundation."
        )
        "MUSIC" -> listOf(
            "MUSIC SEARCH" to "Music discovery will have its own search and queue.",
            "NOTE" to "External service support depends on each provider's available interfaces."
        )
        "NEWS" -> listOf(
            "NEWS SEARCH" to "Search topics and discover RSS-based news sources.",
            "NEXT FEATURE" to "Google News RSS search and saved topics."
        )
        else -> listOf(
            "WELCOME" to "Luni Mobile Media Center is starting up.",
            "IPTV" to "Import and organize live TV playlists.",
            "RSS READER" to "Read feeds in a clean, distraction-free layout.",
            "DISCOVERY" to "Search video, music and news from one place.",
            "STATUS" to "Native Android foundation created. Feature modules are next."
        )
    }
}
