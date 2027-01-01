package com.moratv.home

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.moratv.glass.GlassBackdrop
import com.moratv.glass.GenTvGlassPanel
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
    var pinnedPackages by remember { mutableStateOf<Set<String>>(emptySet()) }
    var menuFor by remember { mutableStateOf<Apps.App?>(null) }
    val firstFocus = remember { FocusRequester() }

    suspend fun reload() {
        apps = withContext(Dispatchers.IO) { Apps.load(context.applicationContext) }
        pinnedPackages = apps.mapNotNull { it.pkg }
            .filter { prefs.getBoolean("pin_$it", false) }
            .toSet()
    }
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
                category.apps.chunked(6).forEachIndexed { rowIndex, rowApps ->
                    item(key = "apps-${category.id}-$rowIndex") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            rowApps.forEach { app ->
                                val appId = appFocusId(app)
                                AllAppsTile(
                                    app = app,
                                    pinned = app.pkg in pinnedPackages,
                                    focusRequester = if (appId == firstAppId) firstFocus else null,
                                    showFocus = menuFor == null,
                                    modifier = Modifier.weight(1f).aspectRatio(16f / 9f),
                                    onClick = { Apps.launch(context, app) },
                                    onLongClick = { menuFor = app },
                                )
                            }
                            repeat(6 - rowApps.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }

        val app = menuFor
        if (app != null) {
            val packageName = app.pkg.orEmpty()
            val pinned = packageName in pinnedPackages
            val moveGroups = listOf(
                "Watch" to Apps.WATCH,
                "Play" to Apps.PLAY,
                "Listen" to Apps.LISTEN,
                "Tools" to Apps.TOOLS,
            )
            var moveExpanded by remember(app.pkg) { mutableStateOf(false) }
            val options = buildList {
                add(AppMenuItem(if (pinned) "Unpin from Home" else "Pin to Home", AppMenuAction.TOGGLE_PIN))
                add(AppMenuItem("Move", AppMenuAction.TOGGLE_MOVE))
                if (moveExpanded) {
                    moveGroups.forEach { (label, category) ->
                        add(AppMenuItem("Move to $label", AppMenuAction.MOVE_TO, category))
                    }
                }
                add(AppMenuItem("Hide", AppMenuAction.HIDE))
                add(AppMenuItem("App info", AppMenuAction.APP_INFO))
            }
            val firstActionFocus = remember(app.pkg) { FocusRequester() }
            var focusedAction by remember(app.pkg) { mutableIntStateOf(-1) }

            LaunchedEffect(app.pkg) {
                withFrameNanos { }
                runCatching { firstActionFocus.requestFocus() }
            }

            Dialog(
                onDismissRequest = { menuFor = null },
                properties = DialogProperties(usePlatformDefaultWidth = false),
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.42f))
                        .padding(horizontal = 24.dp, vertical = 20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val accent = Color(V.accent())
                    val panelFill = Color(U.alpha(U.mix(V.BG, 0xFFFFFFFF.toInt(), 0.1f), 0.46f))
                    GenTvGlassPanel(
                        backdrop = backdrop,
                        modifier = Modifier
                            .widthIn(max = 480.dp)
                            .fillMaxWidth(0.46f)
                            .heightIn(max = 620.dp),
                        radius = 20.dp,
                        style = launcherSurfaceStyle(20.dp, accent, dark = 0.55f).copy(
                            tint = panelFill,
                            blurRadius = 40.dp,
                        ),
                    ) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 18.dp, vertical = 16.dp),
                        ) {
                            Text(
                                app.label ?: app.pkg ?: "App",
                                color = Color.White,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                            )
                            options.forEachIndexed { idx, item ->
                                val focused = focusedAction == idx
                                val rowShape = RoundedCornerShape(14.dp)
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 6.dp)
                                        .height(42.dp)
                                        .then(if (idx == 0) Modifier.focusRequester(firstActionFocus) else Modifier)
                                        .onFocusChanged { if (it.isFocused) focusedAction = idx }
                                        .background(
                                            if (focused) accent.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.08f),
                                            rowShape,
                                        )
                                        .border(
                                            1.dp,
                                            if (focused) accent else Color.White.copy(alpha = 0.08f),
                                            rowShape,
                                        )
                                        .clickable(interactionSource = null, indication = null) {
                                            val e = prefs.edit()
                                            when (item.action) {
                                                AppMenuAction.TOGGLE_PIN -> {
                                                    if (pinned) {
                                                        e.putBoolean("pin_$packageName", false)
                                                            .putBoolean("home_hide_$packageName", true)
                                                        pinnedPackages = pinnedPackages - packageName
                                                    } else {
                                                        e.putBoolean("pin_$packageName", true)
                                                            .remove("home_hide_$packageName")
                                                        pinnedPackages = pinnedPackages + packageName
                                                    }
                                                }
                                                AppMenuAction.TOGGLE_MOVE -> moveExpanded = !moveExpanded
                                                AppMenuAction.MOVE_TO -> e.putString("cat_" + app.pkg, item.category)
                                                AppMenuAction.HIDE -> e.putBoolean("hide_" + app.pkg, true)
                                                AppMenuAction.APP_INFO -> Apps.start(
                                                    context,
                                                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + app.pkg)),
                                                )
                                            }
                                            if (item.action != AppMenuAction.TOGGLE_MOVE) {
                                                if (item.action != AppMenuAction.APP_INFO) e.apply()
                                                menuFor = null
                                                if (item.action != AppMenuAction.APP_INFO) scope.launch { reload() }
                                            }
                                        }
                                        .focusable(),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth().padding(horizontal = if (item.action == AppMenuAction.MOVE_TO) 24.dp else 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            item.label,
                                            color = Color.White,
                                            fontSize = 13.sp,
                                            fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Medium,
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (item.action == AppMenuAction.TOGGLE_MOVE) {
                                            Text(
                                                if (moveExpanded) "▴" else "▾",
                                                color = if (focused) Color.White else Color(0xB3FFFFFF),
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
                                }
                            }
                            var closeFocused by remember(app.pkg) { mutableStateOf(false) }
                            val closeShape = RoundedCornerShape(14.dp)
                            Box(
                                Modifier
                                    .align(Alignment.End)
                                    .padding(top = 5.dp, end = 2.dp)
                                    .background(
                                        if (closeFocused) accent.copy(alpha = 0.25f) else Color.Transparent,
                                        closeShape,
                                    )
                                    .border(
                                        1.dp,
                                        if (closeFocused) accent else Color.Transparent,
                                        closeShape,
                                    )
                                    .onFocusChanged { closeFocused = it.isFocused }
                                    .clickable(interactionSource = null, indication = null) { menuFor = null }
                                    .focusable()
                                    .padding(horizontal = 14.dp, vertical = 9.dp),
                            ) {
                                Text(
                                    "Close",
                                    color = if (closeFocused) Color.White else Color(0xB3FFFFFF),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class AppCategory(val id: String, val title: String, val apps: List<Apps.App>)

private data class AppMenuItem(
    val label: String,
    val action: AppMenuAction,
    val category: String? = null,
)

private enum class AppMenuAction {
    TOGGLE_PIN,
    TOGGLE_MOVE,
    MOVE_TO,
    HIDE,
    APP_INFO,
}

private fun appFocusId(app: Apps.App): String = "app-${app.pkg ?: app.label ?: "unknown"}"

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun AllAppsTile(
    app: Apps.App,
    pinned: Boolean,
    focusRequester: FocusRequester?,
    showFocus: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val radius = 14.dp
    var tileFocused by remember(app.pkg) { mutableStateOf(false) }
    val focusVisible = tileFocused && showFocus
    val tileScale by animateFloatAsState(if (focusVisible && !U.lowMemoryDevice) 1.1f else 1f, label = "allAppsTileScale")
    val tileModifier = modifier
        .graphicsLayer {
            scaleX = tileScale
            scaleY = tileScale
        }
        .zIndex(if (focusVisible) 1f else 0f)
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .onFocusChanged { tileFocused = it.isFocused }
        .dpadLongPress(onLongClick)
        .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    val style = launcherSurfaceStyle(radius, Color(V.accent())).copy(tint = Color(0x66363B46))
    val content: @Composable BoxScope.() -> Unit = {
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
        if (pinned) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(7.dp)
                    .size(20.dp)
                    .background(Color(0xE61B1E28), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text("⌂", color = Color(0xFFFFD166), fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
    ClassicSurface(tileModifier, radius, style, focusVisible, showEdge = false, content = content)
}
