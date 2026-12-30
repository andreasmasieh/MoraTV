package com.moratv.home

import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.moratv.glass.GlassBackdrop
import com.moratv.glass.rememberGlassBackdrop
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity(), SharedPreferences.OnSharedPreferenceChangeListener {
    private lateinit var state: HomeState
    private val resumeWall = Runnable { if (state.started && !state.ambient) state.wall?.resume() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        U.init(this)
        V.init(this)
        state = HomeState(this).apply {
            wall = HeroWall(this@MainActivity).apply { setDriftMs(24000) }
            shade = Shade(this@MainActivity)
            player = ScenePlayer(this@MainActivity)
            configurePlayer()
            applyHomeEffect()
        }
        state.trailer.onPlaying = { state.wall?.pause() }
        state.prefs.registerOnSharedPreferenceChangeListener(this)
        setContent { HomeScreen(state) }
    }

    override fun onStart() {
        super.onStart()
        state.start()
    }

    override fun onResume() {
        super.onResume()
        state.lastInput = System.currentTimeMillis()
        if (System.currentTimeMillis() - state.nuvioAt > 10000) state.loadNuvio()
        if (state.showGetStarted) state.refreshGetStartedDialog()
        Updater.resumePending(this)
        if (state.started) {
            state.wall?.resume()
            state.effect?.resume()
            state.trailer.setActive(true)
        }
        state.requestFocus(state.lastFocusedHomeId)
    }

    override fun onStop() {
        super.onStop()
        state.stop()
    }

    override fun onDestroy() {
        super.onDestroy()
        state.prefs.unregisterOnSharedPreferenceChangeListener(this)
        state.destroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        state.applyIntentExtras(intent)
        if (state.ambient) state.exitAmbient(true)
        state.requestFocus(state.lastFocusedHomeId)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            state.reorder != null -> state.endReorder()
            state.showMem -> state.hideMemPanel()
            state.showPanel -> state.showPanel = false
            state.ambient -> state.exitAmbient(true)
            state.lastFocusedHomeId != "cw-0" -> state.requestFocus("cw-0")
            else -> state.enterAmbient()
        }
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        state.noteInput()
        val code = e.keyCode
        if (e.action == KeyEvent.ACTION_DOWN) {
            state.wall?.pause()
            U.MAIN.removeCallbacks(resumeWall)
            U.MAIN.postDelayed(resumeWall, 1500)
        }
        if (state.showGetStarted && e.action == KeyEvent.ACTION_DOWN &&
            (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE)) {
            state.dismissGetStarted(false)
            return true
        }
        if (state.showPanel && e.action == KeyEvent.ACTION_DOWN &&
            (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE)) {
            state.showPanel = false
            return true
        }
        if (state.showMem && e.action == KeyEvent.ACTION_DOWN &&
            (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE)) {
            state.hideMemPanel()
            return true
        }
        if (state.ambient) {
            if (e.action == KeyEvent.ACTION_DOWN) {
                if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN ||
                    code == KeyEvent.KEYCODE_VOLUME_MUTE) return super.dispatchKeyEvent(e)
                state.exitAmbient(true)
            }
            return true
        }
        val r = state.reorder
        if (r != null && e.action == KeyEvent.ACTION_DOWN) {
            if (code == KeyEvent.KEYCODE_DPAD_LEFT) { state.moveItem(r.first, r.second, -1); return true }
            if (code == KeyEvent.KEYCODE_DPAD_RIGHT) { state.moveItem(r.first, r.second, 1); return true }
            if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER ||
                code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE) {
                state.endReorder()
                return true
            }
        }
        return super.dispatchKeyEvent(e)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_UI_HIDDEN) {
            Img.clear()
            state.cancelTrailer()
        }
    }

    override fun onSharedPreferenceChanged(p: SharedPreferences?, key: String?) {
        if (key == null || key.startsWith("last_") || key.startsWith("count_") || key == "svc") return
        when {
            V.P_UI_THEME == key -> state.reloadTheme()
            U.P_MODE == key || key == "edge" || key == "theme" || key == "art_colours" || key == "accent_on" -> {
                state.reloadTheme()
                state.player?.stop()
                state.configurePlayer()
                if (state.started) state.startBackground()
                state.rebuildLowerRows()
            }
            U.P_SCENE_SECS == key || U.P_SCENES_OFF == key || U.P_LIFT == key || U.P_SOUND == key -> {
                state.player?.stop()
                state.configurePlayer()
                if (state.started) state.startBackground()
            }
            U.P_NAME == key || U.P_GREET == key -> if (state.hero.key == null) state.showGreeting()
            U.P_HERO_FILL == key || key == "tmdb_key" -> state.loadNuvio(force = true)
            key.startsWith("cat_") || key.startsWith("hide_") || key.startsWith("pin_") -> state.loadApps()
            key.startsWith("home_hide_") || key.startsWith("home_row_") || Addons.PREF == key ||
                key == "addon_poster_title" || key == "svc_order" -> state.rebuildLowerRows()
            U.P_EFFECT == key -> state.applyHomeEffect()
            U.P_AMBIENT_CYCLE == key -> if (state.ambient) U.MAIN.post { state.enterAmbient() }
            key == "weather" -> state.loadWeather()
        }
    }
}

@Composable
private fun HomeScreen(state: HomeState) {
    val backdrop = rememberGlassBackdrop()
    val panelFocus = remember { FocusRequester() }
    val memFocus = remember { FocusRequester() }
    val rowScroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val density = LocalDensity.current
    var focused by remember { mutableStateOf("cw-0") }
    var initialFocusSet by remember { mutableStateOf(false) }
    val focusers = remember { mutableMapOf<String, FocusRequester>() }
    val registerFocus: (String) -> FocusRequester = { id -> focusers.getOrPut(id) { FocusRequester() } }

    // Refresh addon rows lazily as the lower scroller moves.
    LaunchedEffect(state.lowerRows, rowScroll.value) {
        val offsetDp = with(density) { rowScroll.value.toDp().value.toInt() }
        state.loadVisibleAddonRows(offsetDp)
    }

    // Default focus on the first Continue Watching tile only during initial home setup.
    LaunchedEffect(state.started, state.showGetStarted, state.cw.size) {
        if (!initialFocusSet && state.started && !state.showGetStarted && state.cw.isNotEmpty() &&
            state.prefs.getBoolean("home_row_enabled_cw", true) &&
            !state.prefs.getString("home_row_hidden", "").orEmpty().contains("cw")) {
            delay(60)
            if (initialFocusSet) return@LaunchedEffect
            try { registerFocus("cw-0").requestFocus() } catch (_: Throwable) {}
            focused = "cw-0"
            state.lastFocusedHomeId = "cw-0"
            initialFocusSet = true
        }
    }

    // Imperative focus requests from menus, reordering and ambient exit.
    LaunchedEffect(state.focusRequestTick) {
        val key = state.focusRequestKey ?: return@LaunchedEffect
        state.focusRequestKey = null
        delay(60)
        val target = when (key) {
            "app-first" -> state.pinnedApps().firstOrNull()?.pkg?.let { "app:$it" }
            else -> key
        }
        val restored = target?.let { runCatching { registerFocus(it).requestFocus() }.isSuccess } ?: false
        if (restored) {
            focused = target!!
        } else {
            val fallback = if (state.cw.isNotEmpty() &&
                state.prefs.getBoolean("home_row_enabled_cw", true) &&
                !state.prefs.getString("home_row_hidden", "").orEmpty().contains("cw")) "cw-0" else "topbar:mora"
            val fallbackRestored = runCatching { registerFocus(fallback).requestFocus() }.isSuccess
            if (fallbackRestored) {
                focused = fallback
                state.lastFocusedHomeId = fallback
            }
        }
    }

    // Move D-pad focus into modal panels when opened.
    LaunchedEffect(state.showPanel) {
        if (state.showPanel) {
            delay(40)
            try { panelFocus.requestFocus() } catch (_: Throwable) {}
        }
    }
    LaunchedEffect(state.showMem) {
        if (state.showMem) {
            delay(40)
            try { memFocus.requestFocus() } catch (_: Throwable) {}
        }
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF090C12))) {
        // Capture the background into the glass backdrop so GlassSurface can blur/refract it.
        GlassBackdrop(backdrop, Modifier.fillMaxSize()) {
            if (state.artMode()) {
                state.wall?.let { w ->
                    key(w) { AndroidView(factory = { w }, modifier = Modifier.fillMaxSize()) }
                }
            } else {
                state.player?.let { p ->
                    key(p) { AndroidView(factory = { p }, modifier = Modifier.fillMaxSize()) }
                }
            }

            // Chromeless YouTube trailer behind the hero; only visible once PLAYING fires.
            AndroidView(
                factory = { state.trailer.ensureView() },
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(state.trailer.alpha)
            )

            state.shade?.let { s -> key(s) { AndroidView(factory = { s }, modifier = Modifier.fillMaxSize()) } }
            state.effect?.let { e -> key(e) { AndroidView(factory = { e }, modifier = Modifier.fillMaxSize()) } }
        }

        if (state.ambient) {
            AmbientCaption(state)
        } else {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(bottom = (12 + (state.edge - 48) / 2).dp),
                verticalArrangement = Arrangement.Bottom
            ) {
                HeroArea(state)
                Spacer(Modifier.height(4.dp))
                ContinueRow(state, backdrop, registerFocus, focused) { focused = it; state.lastFocusedHomeId = it }
                val rows = state.lowerRows
                if (rows.isNotEmpty()) {
                    val firstTwoHasAddon = rows.take(2).any { it.isAddon }
                    val height = when {
                        firstTwoHasAddon -> 152.dp
                        rows.size >= 2 -> 176.dp
                        else -> 100.dp
                    }
                    Spacer(Modifier.height(6.dp))
                    Column(Modifier.height(height).verticalScroll(rowScroll)) {
                        Spacer(Modifier.height(2.dp))
                        LowerRows(state, backdrop, rows, focused, registerFocus) { focused = it; state.lastFocusedHomeId = it }
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }

            // Draw top bar above the full-screen content Column so it is never occluded or blocked.
            HomeTopBar(backdrop, state, registerFocus) { id ->
                focused = id
                state.lastFocusedHomeId = id
            }
        }

        if (state.showPanel) ShortcutPanel(backdrop, state, panelFocus)
        if (state.showMem) MemoryPanel(backdrop, state, memFocus)
        if (state.showGetStarted) GetStartedDialog(backdrop, state, panelFocus)
    }
}

@Composable
private fun HeroArea(state: HomeState) {
    val h = state.hero
    val classic = !V.isGlass
    val heroLabel = if (classic && h.label.startsWith("Continue", ignoreCase = true)) "Continue" else h.label
    val alpha by animateFloatAsState(targetValue = if (state.ambient) 0f else 1f, label = "heroAlpha")
    Column(
        Modifier
            .fillMaxWidth()
            .height(150.dp)
            .alpha(alpha)
            .padding(start = state.edge.dp, end = state.edge.dp),
        verticalArrangement = Arrangement.Bottom
    ) {
        Text(
            heroLabel.uppercase(),
            color = Color(state.accent),
            fontSize = if (classic) 11.sp else 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = if (classic) 1.1.sp else 0.8.sp,
        )
        if (!classic && !h.logo.isNullOrEmpty()) {
            Spacer(Modifier.height(8.dp))
            AsyncBmp(h.logo, 420, "w500", androidx.compose.ui.layout.ContentScale.Fit,
                Modifier.heightIn(max = 64.dp).widthIn(max = 420.dp))
        } else {
            Spacer(Modifier.height(6.dp))
            Text(
                h.title,
                color = TEXT,
                fontSize = if (classic) 42.sp else 31.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.9).sp,
                lineHeight = if (classic) 44.sp else 31.sp,
                maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = if (classic) 760.dp else 520.dp),
            )
        }
        if (h.line.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(
                h.line,
                color = Color(0xD9F4F5F7),
                fontSize = if (classic) 15.sp else 14.sp,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 560.dp),
            )
        }
        if (h.progress > 0f || h.remaining.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(width = if (classic) 128.dp else 120.dp, height = if (classic) 3.dp else 2.5.dp).background(Color(0x40FFFFFF),
                    androidx.compose.foundation.shape.RoundedCornerShape(2.dp))) {
                    if (h.progress > 0f) {
                        Box(Modifier.fillMaxWidth(h.progress.coerceIn(0.01f, 1f)).fillMaxHeight()
                            .background(Color(state.accent), androidx.compose.foundation.shape.RoundedCornerShape(2.dp)))
                    }
                }
                if (h.remaining.isNotEmpty()) {
                    Spacer(Modifier.width(9.dp))
                    Text(h.remaining, color = Color(0xCCF4F5F7), fontSize = if (classic) 12.sp else 11.sp)
                }
            }
        }
    }
}

@Composable
private fun ContinueRow(
    state: HomeState,
    backdrop: GraphicsLayer,
    registerFocus: (String) -> FocusRequester,
    focused: String,
    onFocused: (String) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val hidden = state.prefs.getBoolean("home_row_enabled_cw", true).not() ||
        state.prefs.getString("home_row_hidden", "").orEmpty().contains("cw")
    if (hidden || state.cw.isEmpty()) return
    SectionHeader("Continue Watching", if (state.cwFocusIndex >= 0 && state.cw.size > 1)
        "${state.cwFocusIndex + 1} of ${state.cw.size}" else "", state.cwTonight, edge = state.edge)
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(start = state.edge.dp, end = state.edge.dp, top = 6.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(11.dp)
    ) {
        state.cw.forEachIndexed { i, it ->
            val id = "cw-$i"
            ContinueTile(
                backdrop, state, it, focused == id,
                focusRequester = registerFocus("cw-$i"),
                onFocus = {
                    onFocused(id)
                    state.cwFocusIndex = i
                    state.showItem(it, "Continue")
                    state.scheduleTrailer(it)
                },
                onClick = { ContinueWatchlist.open(context, it) },
                onLongClick = { state.startReorder("cw", it.key()) },
            )
        }
    }
}

@Composable
private fun LowerRows(
    state: HomeState,
    backdrop: GraphicsLayer,
    rows: List<LowerRow>,
    focused: String,
    registerFocus: (String) -> FocusRequester,
    onFocused: (String) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    rows.forEachIndexed { idx, row ->
        if (idx > 0) Spacer(Modifier.height(8.dp))
        SectionHeader(row.title, row.extra, edge = state.edge)
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(start = state.edge.dp, end = state.edge.dp, top = 6.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(when (row.key) {
                "svc" -> 12.dp
                "apps" -> 10.dp
                else -> 8.dp
            })
        ) {
            when (row.key) {
                "svc" -> {
                    for (key in state.serviceOrder()) {
                        val id = "svc:$key"
                        if (key == "live") {
                            LiveTile(backdrop, state, focused == id,
                                focusRequester = registerFocus(id),
                                onFocus = {
                                    onFocused(id)
                                    state.showHero(HeroState("svc:live", "Live TV", "TV Guide", null,
                                        "Channels with a full TV guide · watch here or in Nuvio"))
                                    state.cancelTrailer()
                                },
                                onClick = { state.activity.startActivity(Intent(state.activity, GuideActivity::class.java)) },
                                onLongClick = { state.startReorder("svc", "live") },
                            )
                        } else {
                            val svc = Streaming.find(key) ?: continue
                            ServiceTile(backdrop, state, svc, focused == id,
                                focusRequester = registerFocus(id),
                                onFocus = {
                                    onFocused(id)
                                    val on = if (state.prefs.getInt("open_player", 0) == 1) "Streaming on Stremio" else "Streaming on Nuvio"
                                    state.showHero(HeroState("svc:${svc.key}", on, svc.name ?: "", svc.logo,
                                        "Top 10 movies · Popular series · New releases", art = svc.hero))
                                    state.cancelTrailer()
                                },
                                onClick = { state.openService(svc.key) },
                                onLongClick = { state.startReorder("svc", svc.key) },
                            )
                        }
                    }
                }
                "apps" -> {
                    val pinned = state.pinnedApps()
                    for (app in pinned) {
                        val id = "app:${app.pkg}"
                        AppTile(backdrop, state, app, focused == id,
                            focusRequester = registerFocus(id),
                            onFocus = { onFocused(id); state.showApp(app) },
                            onClick = { Apps.launch(state.activity, app) },
                            onLongClick = { state.startReorder("apps", app.pkg ?: "") },
                        )
                    }
                    val allId = "allapps-row"
                    AllAppsTile(backdrop, state, focused == allId,
                        focusRequester = registerFocus(allId),
                        onFocus = { onFocused(allId); state.cancelTrailer(); state.showHero(com.moratv.home.HeroState("allapps", "Apps", "All apps", null, "Browse installed apps")) },
                        onClick = { state.activity.startActivity(Intent(state.activity, AllAppsActivity::class.java)) },
                        onLongClick = { state.showHiddenApps() },
                    )
                }
                else -> {
                    val items = state.addonItems[row.key] ?: emptyList()
                    if (items.isEmpty() && row.key in state.addonLoading) {
                        Text("Loading…", color = MUTED, fontSize = 11.sp,
                            modifier = Modifier.align(Alignment.CenterVertically).padding(vertical = 40.dp))
                    } else if (items.isEmpty()) {
                        Text("No items in this category", color = MUTED, fontSize = 11.sp,
                            modifier = Modifier.align(Alignment.CenterVertically).padding(vertical = 40.dp))
                    } else {
                        items.forEach { item ->
                            val id = "addon:${row.key}:${item.key()}"
                            AddonPosterTile(backdrop, state, item, row.addon?.name, focused == id,
                                focusRequester = registerFocus(id),
                                onFocus = {
                                    onFocused(id)
                                    state.showItem(item, row.addon?.name ?: row.title)
                                    state.scheduleTrailer(item)
                                },
                                onClick = { Streaming.open(state.activity, item) },
                            )
                        }
                    }
                }
            }
        }
    }
}
