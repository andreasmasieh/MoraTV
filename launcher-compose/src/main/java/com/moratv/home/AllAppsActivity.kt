package com.moratv.home

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moratv.glass.GenTvGlassTile
import com.moratv.glass.GenTvGlassPanel
import com.moratv.glass.GlassBackdrop
import com.moratv.glass.GlassStyle
import com.moratv.glass.rememberGlassBackdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AllAppsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        U.init(this); V.init(this)
        setContent { AllAppsScreen(onBack = { finish() }) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AllAppsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { U.prefs(context) }
    val backdrop = rememberGlassBackdrop()
    var apps by remember { mutableStateOf<List<Apps.App>>(emptyList()) }
    var focused by remember { mutableStateOf("back") }
    var menuFor by remember { mutableStateOf<Apps.App?>(null) }

    suspend fun reload() { apps = withContext(Dispatchers.IO) { Apps.load(context.applicationContext) } }
    LaunchedEffect(Unit) { reload() }

    Box(Modifier.fillMaxSize()) {
        GlassBackdrop(backdrop, Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().background(Color(0xFF14121A)))
        }
        Column(Modifier.fillMaxSize().padding(48.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GenTvGlassPanel(backdrop, radius = 14.dp, focused = focused == "back", style = GlassStyle(cornerRadius = 14.dp),
                    modifier = Modifier.onFocusChanged { if (it.isFocused) focused = "back" }.clickable { onBack() }) {
                    Text("Back", color = Color.White, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
                }
                Spacer(Modifier.width(16.dp))
                Text("All Apps", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(20.dp))
            LazyVerticalGrid(columns = GridCells.Adaptive(180.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                itemsIndexed(apps, key = { _, a -> a.pkg ?: a.label ?: "app" }) { i, app ->
                    val id = "app-$i"
                    GenTvGlassTile(
                        backdrop = backdrop,
                        focused = focused == id,
                        radius = 14.dp,
                        style = GlassStyle(cornerRadius = 14.dp, tint = Color(0x66363B46)),
                        showEdge = false,
                        modifier = Modifier.height(72.dp)
                            .onFocusChanged { if (it.isFocused) focused = id }
                            .combinedClickable(onClick = { Apps.launch(context, app) }, onLongClick = { menuFor = app }),
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                            Text(app.label ?: app.pkg ?: "App", color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 16.dp), maxLines = 1)
                        }
                    }
                }
            }
        }

        val app = menuFor
        if (app != null) {
            val pinned = prefs.getBoolean("pin_" + app.pkg, false)
            val options = listOf(
                (if (pinned) "Unpin from Home" else "Pin to Home"),
                "Move to Watch", "Move to Play", "Move to Listen", "Move to Tools", "Hide", "App info"
            )
            AlertDialog(
                onDismissRequest = { menuFor = null },
                title = { Text(app.label ?: app.pkg ?: "App") },
                text = {
                    Column {
                        options.forEachIndexed { idx, label ->
                            TextButton(onClick = {
                                val e = prefs.edit()
                                when (idx) {
                                    0 -> {
                                        if (!pinned) e.remove("home_hide_" + app.pkg)
                                        e.putBoolean("pin_" + app.pkg, !pinned)
                                    }
                                    1 -> e.putString("cat_" + app.pkg, Apps.WATCH)
                                    2 -> e.putString("cat_" + app.pkg, Apps.PLAY)
                                    3 -> e.putString("cat_" + app.pkg, Apps.LISTEN)
                                    4 -> e.putString("cat_" + app.pkg, Apps.TOOLS)
                                    5 -> e.putBoolean("hide_" + app.pkg, true)
                                    6 -> context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + app.pkg)))
                                }
                                e.apply()
                                menuFor = null
                                U.MAIN.post { apps = Apps.load(context.applicationContext) }
                            }) { Text(label) }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = { TextButton(onClick = { menuFor = null }) { Text("Close") } }
            )
        }
    }
}
