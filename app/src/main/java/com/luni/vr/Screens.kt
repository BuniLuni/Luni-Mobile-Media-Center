package com.luni.vr

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import java.util.Calendar

val CardShape = RoundedCornerShape(26.dp)

@Composable
fun Rail(selected: Int, onSelect: (Int) -> Unit) {
    val tabs: List<Pair<String, ImageVector>> = listOf(
        "Home" to Icons.Rounded.Home,
        "Live TV" to Icons.Rounded.LiveTv,
        "YouTube" to Icons.Rounded.SmartDisplay,
        "Library" to Icons.Rounded.VideoLibrary,
        "Settings" to Icons.Rounded.Settings
    )
    Column(
        Modifier.width(250.dp).fillMaxHeight().padding(20.dp)
            .clip(RoundedCornerShape(32.dp)).background(C.Glass).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Luni", fontSize = 40.sp, fontWeight = FontWeight.Bold, color = C.Accent)
        Text("Quest media", fontSize = 16.sp, color = C.Muted)
        Spacer(Modifier.height(24.dp))
        tabs.forEachIndexed { i, (label, icon) ->
            val on = i == selected
            Row(
                Modifier.fillMaxWidth()
                    .vr(RoundedCornerShape(20.dp)) { onSelect(i) }
                    .background(if (on) C.GlassHi else Color.Transparent)
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Icon(icon, null, tint = if (on) C.Accent else C.Muted, modifier = Modifier.size(28.dp))
                Text(label, fontSize = 22.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (on) C.Text else C.Muted)
            }
        }
    }
}

@Composable
fun MediaCard(m: Media, vm: AppVM, onPlay: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.vr(CardShape, onPlay).background(C.Glass).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            Modifier.fillMaxWidth().height(118.dp).clip(RoundedCornerShape(18.dp)).background(C.GlassHi),
            contentAlignment = Alignment.Center
        ) {
            if (m.logo != null) {
                AsyncImage(m.logo, null, Modifier.fillMaxSize().padding(14.dp), contentScale = ContentScale.Fit)
            } else {
                Text(m.title.take(1).uppercase(), fontSize = 44.sp, fontWeight = FontWeight.Bold, color = C.Peach)
            }
            if (!m.local) {
                val fav = vm.isFav(m)
                Box(
                    Modifier.align(Alignment.TopEnd).padding(6.dp).size(40.dp)
                        .vr(CircleShape) { vm.toggleFav(m) }.background(Color(0x66000000)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Favorite",
                        tint = if (fav) C.Peach else C.Text, modifier = Modifier.size(22.dp))
                }
            }
        }
        Text(m.title, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(m.group.ifBlank { "Stream" }, fontSize = 15.sp, color = C.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun Shelf(title: String, items: List<Media>, vm: AppVM, empty: String) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(title, fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
        if (items.isEmpty()) {
            Text(empty, fontSize = 18.sp, color = C.Muted)
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(vertical = 6.dp, horizontal = 6.dp)) {
                items(items) { m ->
                    MediaCard(m, vm, { vm.play(items, items.indexOf(m)) }, Modifier.width(230.dp))
                }
            }
        }
    }
}

@Composable
fun BigAction(title: String, sub: String, icon: ImageVector, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.vr(CardShape, onClick).background(C.Glass).padding(26.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Box(Modifier.size(72.dp).clip(CircleShape).background(tint), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = C.Bg1, modifier = Modifier.size(38.dp))
        }
        Column {
            Text(title, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
            Text(sub, fontSize = 18.sp, color = C.Muted)
        }
    }
}

@Composable
fun LiveScreen(vm: AppVM) {
    Column(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Live TV", fontSize = 40.sp, fontWeight = FontWeight.Bold)
                Text("${vm.filtered.size} channels", fontSize = 18.sp, color = C.Muted)
            }
            OutlinedTextField(
                value = vm.query, onValueChange = { vm.query = it },
                placeholder = { Text("Search channels", fontSize = 20.sp) },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                singleLine = true, shape = RoundedCornerShape(24.dp),
                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 20.sp),
                modifier = Modifier.width(420.dp)
            )
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 4.dp, horizontal = 4.dp)) {
            items(vm.groups) { g ->
                val on = g == vm.group
                Text(g, fontSize = 18.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (on) C.Bg1 else C.Text,
                    modifier = Modifier.vr(RoundedCornerShape(50)) { vm.group = g }
                        .background(if (on) C.Accent else C.Glass).padding(horizontal = 20.dp, vertical = 10.dp))
            }
        }
        when {
            vm.loading -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    CircularProgressIndicator(color = C.Accent)
                    Text("Loading channels…", fontSize = 20.sp, color = C.Muted)
                }
            }
            vm.error != null -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(vm.error!!, fontSize = 20.sp, color = C.Peach)
                    PillButton("Try again", Icons.Rounded.Refresh) { vm.loadPlaylist() }
                }
            }
            vm.filtered.isEmpty() -> Text("No channels match. Try a different search or category.", fontSize = 20.sp, color = C.Muted)
            else -> LazyVerticalGrid(
                columns = GridCells.Adaptive(230.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(6.dp)
            ) {
                val list = vm.filtered
                items(list) { m -> MediaCard(m, vm, { vm.play(list, list.indexOf(m)) }) }
            }
        }
    }
}

@Composable
fun PillButton(label: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        Modifier.vr(RoundedCornerShape(50), onClick).background(C.Accent).padding(horizontal = 26.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(icon, null, tint = C.Bg1)
        Text(label, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = C.Bg1)
    }
}

