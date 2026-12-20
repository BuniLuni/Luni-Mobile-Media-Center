package com.luni.vr

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row as LayoutRow
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush

class MainActivity : ComponentActivity() {
    private val vm: AppVM by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            LuniTheme {
                var tab by rememberSaveable { mutableIntStateOf(0) }
                val web = remember { createWeb(this@MainActivity) }
                val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { vm.addLocals(it) }
                CompositionLocalProvider(LocalContentColor provides C.Text) {
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(C.Bg1, C.Bg2)))) {
                        LayoutRow(Modifier.fillMaxSize()) {
                            Rail(tab) { tab = it }
                            Box(Modifier.fillMaxSize()) {
                                when (tab) {
                                    0 -> HomeScreen(vm) { tab = it }
                                    1 -> LiveScreen(vm)
                                    2 -> WebScreen(web)
                                    3 -> LibraryScreen(vm) { picker.launch(arrayOf("video/*", "audio/*")) }
                                    else -> SettingsScreen(vm)
                                }
                            }
                        }
                        if (vm.nowPlaying != null) PlayerScreen(vm)
                    }
                }
            }
        }
    }
}
