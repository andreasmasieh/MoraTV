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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moratv.glass.GlassBackdrop
import com.moratv.glass.rememberGlassBackdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AllAppsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        U.init(this); V.init(this)
        setContent { AllAppsScreen() }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AllAppsScreen() {
    val context = LocalContext.current
    val prefs = remember { U.prefs(context) }
    val scope = rememberCoroutineScope()
    val backdrop = rememberGlassBackdrop()
    var apps by remember { mutableStateOf<List<Apps.App>>(emptyList()) }
    var focused by remember { mutableStateOf<String?>(null) }
    var menuFor by remember { mutableStateOf<Apps.App?>(null) }
    val firstFocus = remember { FocusRequester() }

    suspend fun reload() { apps = withContext(Dispatchers.IO) { Apps.load(context.applicationContext) } }
    LaunchedEffect(Unit) { reload() }
    val categories = remember(apps) {
        listOf(
            Apps.WATCH to "Watch",
            Apps.PLAY to "Play",
            Apps.LISTEN to "Listen",
            Apps.TOOLS to "Tools",
            Apps.OTHER to "Everything else",
        ).mapNotNull { (id, title) ->
            Apps.inCategory(apps, id).takeIf { it.isNotEmpty() }?.let { AppCategory(id, title, it) }
        }
    }
    val firstApp = categories.firstOrNull()?.apps?.firstOrNull()
    val firstAppId = firstApp?.let(::appFocusId)

    LaunchedEffect(firstAppId) {
        if (firstAppId != null) {
            withFrameNanos { }
            runCatching { firstFocus.requestFocus() }
            focused = firstAppId
        }
    }

    Box(Modifier.fillMaxSize()) {
        GlassBackdrop(backdrop, Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(V.BG))
                    .drawWithCache {
                        val glow = Brush.linearGradient(
                            colors = listOf(Color(V.accent()).copy(alpha = 0.10f), Color.Transparent),
                            start = Offset(0f, size.height),
                            end = Offset(size.width, 0f),
                        )
                        onDrawBehind { drawRect(glow) }
                    }
            )
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 48.dp, top = 34.dp, end = 48.dp, bottom = 40.dp),
        ) {
            item(key = "all-apps-title") {
                Text("All apps", color = Color(V.TEXT), fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
            }
            categories.forEach { category ->
                item(key = "category-${category.id}") {
                    Text(
                        category.title.uppercase(),
                        color = Color(V.accent()),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.4.sp,
                        modifier = Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 10.dp),
                    )
                }
                category.apps.chunked(5).forEachIndexed { rowIndex, rowApps ->
                    item(key = "apps-${category.id}-$rowIndex") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            rowApps.forEach { app ->
                                val appId = appFocusId(app)
                                AllAppsTile(
                                    app = app,
                                    backdrop = backdrop,
                                    focused = focused == appId,
                                    focusRequester = if (appId == firstAppId) firstFocus else null,
                                    modifier = Modifier.weight(1f).aspectRatio(16f / 9f),
                                    onFocused = { focused = appId },
                                    onClick = { Apps.launch(context, app) },
                                    onLongClick = { menuFor = app },
                                )
                            }
                            repeat(5 - rowApps.size) { Spacer(Modifier.weight(1f)) }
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
                                    6 -> Apps.start(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + app.pkg)))
                                }
                                e.apply()
                                menuFor = null
                                if (idx != 6) scope.launch { reload() }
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

private data class AppCategory(val id: String, val title: String, val apps: List<Apps.App>)

private fun appFocusId(app: Apps.App): String = "app-${app.pkg ?: app.label ?: "unknown"}"

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun AllAppsTile(
    app: Apps.App,
    backdrop: androidx.compose.ui.graphics.layer.GraphicsLayer,
    focused: Boolean,
    focusRequester: FocusRequester?,
    modifier: Modifier,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val radius = 14.dp
    val tileModifier = modifier
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .onFocusChanged { if (it.isFocused) onFocused() }
        .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    GenTvOrTile(
        backdrop = backdrop,
        radius = radius,
        style = themeGlassStyle(radius, Color(V.accent())).copy(tint = Color(0x66363B46)),
        focused = focused,
        showEdge = false,
        modifier = tileModifier,
    ) {
        if (app.banner != null) {
            AsyncDrawable(app.banner, ContentScale.Crop, Modifier.fillMaxSize())
        } else {
            BoxWithConstraints(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            listOf(
                                Color(U.mix(app.color, 0xFFFFFFFF.toInt(), 0.1f)),
                                Color(U.mix(app.color, 0xFF000000.toInt(), 0.5f)),
                            )
                        )
                    )
            ) {
                val iconSize = maxHeight * 0.42f
                if (app.icon != null) {
                    AsyncDrawable(
                        app.icon,
                        ContentScale.Fit,
                        Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = maxHeight * 0.14f)
                            .size(iconSize),
                    )
                }
                Text(
                    app.label ?: app.pkg ?: "App",
                    color = Color(V.TEXT),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(start = 8.dp, end = 8.dp, bottom = 9.dp),
                )
            }
        }
    }
}
