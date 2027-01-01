package com.moratv.home

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moratv.glass.GenTvGlassPanel
import com.moratv.glass.GlassStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val SETTINGS_ROW_CORNER_RADIUS = 14.dp

class SettingsActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Settings is an in-process overlay on Home so its Frosted Glass panel can reuse
        // Home's captured backdrop blur even on TVs where window blur is unavailable.
        startActivity(
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(MainActivity.EXTRA_OPEN_SETTINGS, true)
            }
        )
        finish()
    }
}

@Composable
internal fun SettingsScreen(
    onBack: () -> Unit,
    startAddonServer: (Boolean, AddonServer.Callback) -> String,
    stopAddonServer: () -> Unit,
    startTmdbServer: (AddonServer.TmdbCallback) -> String,
    stopTmdbServer: () -> Unit,
    backdrop: androidx.compose.ui.graphics.layer.GraphicsLayer? = null,
    firstFocus: FocusRequester,
) {
    val context = LocalContext.current
    val prefs = remember { U.prefs(context) }
    val accentPickerFocus = remember { FocusRequester() }

    var uiTheme by remember { mutableStateOf(V.uiThemeId(context)) }
    var accentId by remember { mutableStateOf(prefs.getString("theme", "haze") ?: "haze") }
    var edge by remember { mutableIntStateOf(prefs.getInt("edge", 64)) }
    var artColours by remember { mutableStateOf(prefs.getBoolean("art_colours", true)) }
    var accentOn by remember { mutableStateOf(prefs.getBoolean("accent_on", true)) }
    var accentPickerExpanded by remember { mutableStateOf(false) }
    var homeEffect by remember { mutableIntStateOf(prefs.getInt(U.P_EFFECT, 0)) }
    var weather by remember { mutableStateOf(prefs.getBoolean("weather", true)) }
    var greet by remember { mutableStateOf(prefs.getBoolean(U.P_GREET, true)) }
    var name by remember { mutableStateOf(prefs.getString(U.P_NAME, "") ?: "") }
    var editName by remember { mutableStateOf(false) }
    var rowsExpanded by remember { mutableStateOf(false) }

    var heroSecs by remember { mutableIntStateOf(prefs.getInt(U.P_HERO_SECS, 12)) }
    var trailerDelay by remember { mutableIntStateOf(prefs.getInt(U.P_TRAILER_DELAY, 5)) }
    var player by remember { mutableIntStateOf(prefs.getInt("open_player", 0)) }
    var posterTitle by remember { mutableStateOf(prefs.getBoolean("addon_poster_title", true)) }

    var ambient by remember { mutableIntStateOf(prefs.getInt(U.P_AMBIENT_MIN, 3)) }
    var ambientCycle by remember { mutableIntStateOf(prefs.getInt(U.P_AMBIENT_CYCLE, 20)) }

    var showCw by remember { mutableStateOf(prefs.getBoolean("home_row_enabled_cw", true)) }
    var showSvc by remember { mutableStateOf(prefs.getBoolean("home_row_enabled_svc", true)) }
    var showApps by remember { mutableStateOf(prefs.getBoolean("home_row_enabled_apps", true)) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var showHiddenApps by remember { mutableStateOf(false) }

    val addons = remember {
        mutableStateListOf<Addons.Addon>().also {
            it.addAll(try { Addons.load(context) } catch (_: Throwable) { emptyList() })
        }
    }
    var qrUrl by remember { mutableStateOf<String?>(null) }
    var qrTitle by remember { mutableStateOf("") }
    var qrBmp by remember { mutableStateOf<Bitmap?>(null) }
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }

    var accentTick by remember { mutableIntStateOf(0) }
    val accent = remember(accentId, accentOn, accentTick) { Color(if (accentOn) V.themeAccent else V.TEXT) }
    val toggleColor = if (!accentOn || accentId == "mono") Color(0xFF34C759) else accent
    val panelBg = remember(accentId, accentTick) {
        Color(U.alpha(U.mix(V.BG, 0xFFFFFFFF.toInt(), 0.1f), 0.72f))
    }
    val frosted = uiTheme == V.UI_CLASSIC2

    fun reloadAddons() {
        addons.clear()
        addons.addAll(try { Addons.load(context) } catch (_: Throwable) { emptyList() })
    }

    DisposableEffect(Unit) {
        onDispose {
            stopAddonServer()
            stopTmdbServer()
        }
    }

    LaunchedEffect(qrUrl) {
        val u = qrUrl ?: run { qrBmp = null; return@LaunchedEffect }
        qrBmp = withContext(Dispatchers.IO) {
            try {
                val qrApi = "https://api.qrserver.com/v1/create-qr-code/?size=400x400&data=" + Uri.encode(u)
                Img.loadSync(context.applicationContext, qrApi, 400)
            } catch (_: Throwable) { null }
        }
    }

    val versionName = remember {
        try { context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "" } catch (_: Throwable) { "" }
    }

    Box(Modifier.fillMaxSize()) {
        // Right-to-left dark gradient scrim over the live Home screen. In Frosted Glass
        // keep the panel area clear so the blurred Home backdrop shows through, matching
        // the quick-settings panel on the homepage.
        Box(
            Modifier
                .fillMaxSize()
                .then(
                    if (frosted) {
                        Modifier.drawBehind {
                            val panelWidth = 440.dp.toPx()
                            val endPad = 18.dp.toPx()
                            val vPad = 12.dp.toPx()
                            val right = (size.width - endPad).coerceAtMost(size.width)
                            val left = (right - panelWidth).coerceAtLeast(0f)
                            val panel = Rect(left, vPad, right, (size.height - vPad).coerceAtLeast(vPad))
                            val scrimPath = Path().apply {
                                fillType = PathFillType.EvenOdd
                                addRect(Rect(0f, 0f, size.width, size.height))
                                addRoundRect(RoundRect(panel, CornerRadius(22.dp.toPx(), 22.dp.toPx())))
                            }
                            drawPath(scrimPath, Color(0x66000000))
                        }
                    } else {
                        Modifier.background(
                            Brush.horizontalGradient(
                                0f to Color(0x33000000),
                                0.5f to Color(0x8C000000),
                                1f to Color(0xCC000000),
                            )
                        )
                    }
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onBack,
                )
        )

        // Right-side drawer panel.
        val panelColumn: @Composable () -> Unit = {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 20.dp)
            ) {
                Text("MoraTV", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                Spacer(Modifier.height(3.dp))
                Text("A personalized home for stream enthusiasts", color = Color(0x99FFFFFF), fontSize = 12.sp)

                SectionHeaderRow("APPEARANCE & DISPLAY", Icon.PALETTE, accent)
                ChoiceSettingRow(
                    title = "Theme",
                    value = V.UI_THEMES.first { it[0] == uiTheme }[1],
                    accent = accent,
                    modifier = Modifier
                        .focusRequester(firstFocus)
                        .focusProperties { down = accentPickerFocus },
                ) { dir ->
                    val current = V.UI_THEMES.indexOfFirst { it[0] == uiTheme }.coerceAtLeast(0)
                    uiTheme = V.UI_THEMES[(current + dir).mod(V.UI_THEMES.size)][0]
                    prefs.edit().putString(V.P_UI_THEME, uiTheme).apply()
                    V.loadTheme(context)
                }
                ColorAccentSetting(
                    accentId = accentId,
                    enabled = accentOn,
                    expanded = accentPickerExpanded,
                    accent = accent,
                    toggleColor = toggleColor,
                    modifier = Modifier.focusRequester(accentPickerFocus),
                    onExpand = { accentPickerExpanded = !accentPickerExpanded },
                    onSelect = { selectedId ->
                        if (selectedId == null) {
                            accentOn = false
                            prefs.edit().putBoolean("accent_on", false).apply()
                        } else {
                            accentId = selectedId
                            accentOn = true
                            prefs.edit()
                                .putString("theme", selectedId)
                                .putBoolean("accent_on", true)
                                .apply()
                        }
                        V.loadTheme(context)
                        accentTick++
                    },
                )
                ChoiceSettingRow(
                    title = "Screen edge margin",
                    value = edgeLabel(edge),
                    accent = accent,
                ) { dir ->
                    val opts = listOf(48, 64, 80, 96)
                    val cur = opts.indexOf(edge).let { if (it < 0) 1 else it }
                    edge = opts[(cur + dir).mod(opts.size)]
                    prefs.edit().putInt("edge", edge).apply()
                }
                ToggleSettingRow(
                    title = "Colours from artwork",
                    subtitle = "The accent glows in the colours of what's on screen",
                    checked = artColours,
                    accent = accent,
                    toggleColor = toggleColor,
                ) {
                    artColours = !artColours
                    prefs.edit().putBoolean("art_colours", artColours).apply()
                }
                ChoiceSettingRow("Home effect", homeEffectName(homeEffect), accent) { dir ->
                    homeEffect = (homeEffect + dir).mod(5)
                    prefs.edit().putInt(U.P_EFFECT, homeEffect).apply()
                }
                val enabledCatalogCount = addons.filter { it.enabled }.sumOf { a -> a.catalogs.count { it.enabled } }
                val rowNames = buildList {
                    if (showCw) add("Continue watching")
                    if (showSvc) add("Streaming services")
                    if (showApps) add("Apps")
                }
                val summary = if (enabledCatalogCount > 0) {
                    val head = rowNames.take(2).joinToString(" · ")
                    val more = (rowNames.size - 2).coerceAtLeast(0) + enabledCatalogCount
                    "$head · … +$more more " + if (rowsExpanded) "▲" else "▼"
                } else {
                    rowNames.joinToString(" · ").ifEmpty { "None" } + if (rowsExpanded) " ▲" else " ▼"
                }
                ActionSettingRow("Home page row", null, summary, accent) {
                    rowsExpanded = !rowsExpanded
                }
                val defaultRowKeys = listOf("cw", "svc", "apps")
                var rowOrder by remember {
                    mutableStateOf(
                        prefs.getString("home_row_order", "cw,svc,apps")
                            ?.split(",")
                            ?.map { it.trim() }
                            ?.filter { it.isNotEmpty() }
                            .let { list ->
                                if (list.isNullOrEmpty()) defaultRowKeys
                                else {
                                    val res = list.toMutableList()
                                    defaultRowKeys.forEach { k -> if (!res.contains(k)) res.add(k) }
                                    res
                                }
                            }
                    )
                }
                // Keep addon parent rows in order (addon:<id>) for enabled addons.
                val addonParentKeys = addons.filter { it.enabled }.mapNotNull { a -> (a.id ?: a.name ?: a.url)?.let { "addon:$it" } }
                val mergedOrder = run {
                    val res = rowOrder.toMutableList()
                    addonParentKeys.forEach { k -> if (!res.contains(k)) res.add(k) }
                    res.filter { k -> !k.startsWith("addon:") || addonParentKeys.contains(k) }
                }
                if (mergedOrder != rowOrder) rowOrder = mergedOrder
                var reorderKey by remember { mutableStateOf<String?>(null) }
                val rowFocus = remember { mutableMapOf<String, FocusRequester>() }
                fun focusRow(key: String) = rowFocus.getOrPut(key) { FocusRequester() }
                fun saveRowOrder() {
                    prefs.edit().putString("home_row_order", rowOrder.joinToString(",")).apply()
                }
                fun toggleReorder(key: String) {
                    if (reorderKey == key) {
                        reorderKey = null
                        saveRowOrder()
                    } else {
                        reorderKey = key
                    }
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        try { focusRow(key).requestFocus() } catch (_: Throwable) {}
                    }
                }

                fun moveRow(key: String, dir: Int) {
                    val current = rowOrder.toMutableList()
                    val index = current.indexOf(key)
                    if (index < 0) return
                    val targetIndex = index + dir
                    if (targetIndex in 0 until current.size) {
                        val temp = current[index]
                        current[index] = current[targetIndex]
                        current[targetIndex] = temp
                        rowOrder = current
                        android.os.Handler(android.os.Looper.getMainLooper()).post {
                            try { focusRow(key).requestFocus() } catch (_: Throwable) {}
                        }
                    }
                }

                val expandedAddons = remember { mutableStateMapOf<String, Boolean>() }
                if (rowsExpanded) {
                    Column(Modifier.padding(start = 12.dp, bottom = 6.dp)) {
                        rowOrder.forEach { rowKey ->
                            androidx.compose.runtime.key(rowKey) {
                                val isReordering = reorderKey == rowKey
                                when {
                                    rowKey == "cw" -> {
                                        ReorderableToggleSettingRow(
                                            title = "Continue Watching",
                                            subtitle = null,
                                            checked = showCw,
                                            isReordering = isReordering,
                                            accent = accent,
                                            toggleColor = toggleColor,
                                            leadingIcon = Icon.GRID4,
                                            modifier = Modifier.focusRequester(focusRow("cw")),
                                            onMoveUp = { moveRow("cw", -1) },
                                            onMoveDown = { moveRow("cw", 1) },
                                            onToggleReorder = { toggleReorder("cw") },
                                        ) {
                                            showCw = !showCw
                                            prefs.edit().putBoolean("home_row_enabled_cw", showCw).apply()
                                        }
                                    }
                                    rowKey == "svc" -> {
                                        ReorderableToggleSettingRow(
                                            title = "Streaming Services",
                                            subtitle = null,
                                            checked = showSvc,
                                            isReordering = isReordering,
                                            accent = accent,
                                            toggleColor = toggleColor,
                                            leadingIcon = Icon.GRID4,
                                            modifier = Modifier.focusRequester(focusRow("svc")),
                                            onMoveUp = { moveRow("svc", -1) },
                                            onMoveDown = { moveRow("svc", 1) },
                                            onToggleReorder = { toggleReorder("svc") },
                                        ) {
                                            showSvc = !showSvc
                                            prefs.edit().putBoolean("home_row_enabled_svc", showSvc).apply()
                                        }
                                    }
                                    rowKey == "apps" -> {
                                        ReorderableToggleSettingRow(
                                            title = "Apps",
                                            subtitle = null,
                                            checked = showApps,
                                            isReordering = isReordering,
                                            accent = accent,
                                            toggleColor = toggleColor,
                                            leadingIcon = Icon.GRID4,
                                            modifier = Modifier.focusRequester(focusRow("apps")),
                                            onMoveUp = { moveRow("apps", -1) },
                                            onMoveDown = { moveRow("apps", 1) },
                                            onToggleReorder = { toggleReorder("apps") },
                                        ) {
                                            showApps = !showApps
                                            prefs.edit().putBoolean("home_row_enabled_apps", showApps).apply()
                                        }
                                    }
                                    rowKey.startsWith("addon:") -> {
                                        val aid = rowKey.removePrefix("addon:")
                                        val addon = addons.firstOrNull { (it.id ?: it.name ?: it.url) == aid }
                                        if (addon != null && addon.enabled && addon.catalogs.isNotEmpty()) {
                                        val isExp = expandedAddons[aid] == true
                                        val onCount = addon.catalogs.count { it.enabled }
                                        ReorderableToggleSettingRow(
                                            title = addon.name ?: "Addon",
                                            subtitle = "$onCount of ${addon.catalogs.size} catalogues shown",
                                            checked = onCount > 0,
                                            isReordering = isReordering,
                                            accent = accent,
                                            toggleColor = toggleColor,
                                            leadingIcon = Icon.GRID4,
                                            modifier = Modifier.focusRequester(focusRow(rowKey)),
                                            onMoveUp = { moveRow(rowKey, -1) },
                                            onMoveDown = { moveRow(rowKey, 1) },
                                            onToggleReorder = { toggleReorder(rowKey) },
                                        ) {
                                            expandedAddons[aid] = !isExp
                                        }
                                        if (isExp) {
                                            Column(Modifier.padding(start = 14.dp, bottom = 4.dp)) {
                                                addon.catalogs.forEach { cat ->
                                                    val catLabel = try { addon.catalogTitle(cat) } catch (_: Throwable) { null }
                                                        ?: cat.name ?: "Catalog"
                                                    val sub = cat.type?.takeIf { it.isNotBlank() }?.replaceFirstChar { it.uppercase() }
                                                    val catKey = cat.rowKey(addon.id)
                                                    val isCatReorder = reorderKey == catKey
                                                    androidx.compose.runtime.key(catKey) {
                                                        ReorderableToggleSettingRow(
                                                            title = catLabel,
                                                            subtitle = sub,
                                                            checked = cat.enabled,
                                                            isReordering = isCatReorder,
                                                            accent = accent,
                                                            toggleColor = toggleColor,
                                                            leadingIcon = Icon.GRID4,
                                                            modifier = Modifier.focusRequester(focusRow(catKey)),
                                                            onMoveUp = {
                                                                val idx = addon.catalogs.indexOf(cat)
                                                                if (idx > 0) {
                                                                    java.util.Collections.swap(addon.catalogs, idx, idx - 1)
                                                                    Addons.save(context, addons)
                                                                    reloadAddons()
                                                                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                                                                        try { focusRow(catKey).requestFocus() } catch (_: Throwable) {}
                                                                    }, 80)
                                                                }
                                                            },
                                                            onMoveDown = {
                                                                val idx = addon.catalogs.indexOf(cat)
                                                                if (idx >= 0 && idx < addon.catalogs.size - 1) {
                                                                    java.util.Collections.swap(addon.catalogs, idx, idx + 1)
                                                                    Addons.save(context, addons)
                                                                    reloadAddons()
                                                                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                                                                        try { focusRow(catKey).requestFocus() } catch (_: Throwable) {}
                                                                    }, 80)
                                                                }
                                                            },
                                                            onToggleReorder = {
                                                                if (reorderKey == catKey) {
                                                                    reorderKey = null
                                                                    Addons.save(context, addons)
                                                                    reloadAddons()
                                                                } else {
                                                                    reorderKey = catKey
                                                                }
                                                                android.os.Handler(android.os.Looper.getMainLooper()).post {
                                                                    try { focusRow(catKey).requestFocus() } catch (_: Throwable) {}
                                                                }
                                                            },
                                                        ) {
                                                            cat.enabled = !cat.enabled
                                                            Addons.save(context, addons)
                                                            reloadAddons()
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                ToggleSettingRow(
                    title = "Weather",
                    subtitle = "Temperature next to the clock (Open-Meteo, no account)",
                    checked = weather,
                    accent = accent,
                    toggleColor = toggleColor,
                ) {
                    weather = !weather
                    prefs.edit().putBoolean("weather", weather).apply()
                }
                ToggleSettingRow("Show greeting", null, greet, accent, toggleColor) {
                    greet = !greet
                    prefs.edit().putBoolean(U.P_GREET, greet).apply()
                }
                ActionSettingRow("Your name", null, name.ifBlank { "Not set" }, accent) {
                    editName = true
                }

                SectionHeaderRow("ARTWORK & WATCHLIST", Icon.PICTURE, accent)
                ChoiceSettingRow("Change artwork every", secondsLabel(heroSecs), accent) { dir ->
                    val opts = listOf(8, 12, 20, 30, 60)
                    val cur = opts.indexOf(heroSecs).let { if (it < 0) 1 else it }
                    heroSecs = opts[(cur + dir).mod(opts.size)]
                    prefs.edit().putInt(U.P_HERO_SECS, heroSecs).apply()
                }
                ChoiceSettingRow("Trailer delay on artwork", if (trailerDelay == 0) "Off" else secondsLabel(trailerDelay), accent) { dir ->
                    val opts = listOf(0, 1, 2, 3, 5)
                    val cur = opts.indexOf(trailerDelay).let { if (it < 0) 4 else it }
                    trailerDelay = opts[(cur + dir).mod(opts.size)]
                    prefs.edit().putInt(U.P_TRAILER_DELAY, trailerDelay).apply()
                }
                ChoiceSettingRow("Streaming services player", if (player == 1) "Stremio" else "Nuvio", accent) { dir ->
                    player = (player + dir).mod(2)
                    prefs.edit().putInt("open_player", player).apply()
                }
                ToggleSettingRow(
                    title = "Display title in addon poster",
                    subtitle = "Show title text over addon catalog posters",
                    checked = posterTitle,
                    accent = accent,
                    toggleColor = toggleColor,
                ) {
                    posterTitle = !posterTitle
                    prefs.edit().putBoolean("addon_poster_title", posterTitle).apply()
                }
                ActionSettingRow("Open All Apps", null, "", accent) {
                    context.startActivity(Intent(context, AllAppsActivity::class.java))
                }
                ActionSettingRow("Show hidden app in homepage", null, "${hiddenHomeCount(context)} hidden", accent) {
                    showHiddenApps = true
                }

                SectionHeaderRow("AMBIENT DISPLAY & SCREENSAVER", Icon.MOON, accent)
                ChoiceSettingRow("Ambient mode after", if (ambient <= 0) "Never" else "$ambient min", accent) { dir ->
                    val opts = listOf(0, 1, 3, 5, 10, 20)
                    val cur = opts.indexOf(ambient).let { if (it < 0) 2 else it }
                    ambient = opts[(cur + dir).mod(opts.size)]
                    prefs.edit().putInt(U.P_AMBIENT_MIN, ambient).apply()
                }
                ChoiceSettingRow("Ambient artwork cycle", secondsLabel(ambientCycle), accent) { dir ->
                    val opts = listOf(10, 20, 30, 60)
                    val cur = opts.indexOf(ambientCycle).let { if (it < 0) 1 else it }
                    ambientCycle = opts[(cur + dir).mod(opts.size)]
                    prefs.edit().putInt(U.P_AMBIENT_CYCLE, ambientCycle).apply()
                }

                SectionHeaderRow("ADDONS", Icon.GRID4, accent)
                ActionSettingRow("Install addon", "Scan QR code on your phone", "", accent) {
                    qrTitle = "Install addon"
                    qrUrl = startAddonServer(false, object : AddonServer.Callback {
                        override fun onInstalled(addon: Addons.Addon?) {
                            U.MAIN.post { reloadAddons(); qrUrl = null; stopAddonServer() }
                        }
                        override fun onError(msg: String?) {
                            U.MAIN.post { qrTitle = msg ?: "Install failed" }
                        }
                    })
                }
                ActionSettingRow("Install poster source addon", "Optional artwork provider", "", accent) {
                    qrTitle = "Install poster source addon"
                    qrUrl = startAddonServer(true, object : AddonServer.Callback {
                        override fun onInstalled(addon: Addons.Addon?) {
                            U.MAIN.post { reloadAddons(); qrUrl = null; stopAddonServer() }
                        }
                        override fun onError(msg: String?) {
                            U.MAIN.post { qrTitle = msg ?: "Install failed" }
                        }
                    })
                }
                addons.forEach { addon ->
                    Row(Modifier.fillMaxWidth().padding(bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            ToggleSettingRow(
                                title = addon.name ?: addon.url ?: "Addon",
                                subtitle = if (addon.posterSource) "Poster source" else null,
                                checked = addon.enabled,
                                accent = accent,
                                toggleColor = toggleColor,
                                bottomPad = 0.dp,
                            ) {
                                addon.enabled = !addon.enabled
                                Addons.save(context, addons)
                                reloadAddons()
                            }
                        }
                        Spacer(Modifier.width(6.dp))
                        DeleteChip(accent) {
                            Addons.remove(context, addon.id)
                            reloadAddons()
                        }
                    }
                }
                if (addons.isEmpty()) {
                    Text("No addons installed.", color = Color(0x99FFFFFF), fontSize = 11.sp,
                        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
                }

                SectionHeaderRow("LIVE TV & INTEGRATION", Icon.TV, accent)
                ActionSettingRow("Open TV guide", "Channels and listings from your live TV addon", "", accent) {
                    context.startActivity(Intent(context, GuideActivity::class.java))
                }
                ActionSettingRow("Install Live TV in Nuvio", "Adds the addon with the TV Guide link to the Nuvio profile in use", "", accent) {
                    installLiveTv(context)
                }
                val tmdbKey = try { Streaming.tmdbKey(context) } catch (_: Throwable) { "" }
                ActionSettingRow(
                    title = "TMDB API key",
                    subtitle = if (tmdbKey.isNullOrEmpty()) "Not set — tap to enter via phone QR" else "Configured",
                    value = "",
                    accent = accent,
                ) {
                    qrTitle = "TMDB API key"
                    qrUrl = startTmdbServer(object : AddonServer.TmdbCallback {
                        override fun onSaved(key: String?) { U.MAIN.post { qrUrl = null; stopTmdbServer() } }
                        override fun onError(msg: String?) { U.MAIN.post { qrTitle = msg ?: "Save failed" } }
                    })
                }

                SectionHeaderRow("SYSTEM TWEAKS", Icon.SLIDERS, accent)
                refreshTick.let { _ ->
                    val dnsOn = dnsOn(context)
                    val fullOff = fullOff(context)
                    val fastAnim = fastAnim(context)
                    val recsOn = pkgEnabled(context, HomeSetup.TV_RECOMMENDATIONS)
                    ActionSettingRow("Home screen", null, if (HomeSetup.isMoraTvHome(context)) "MoraTV" else "Google TV", accent) {
                        if (HomeSetup.isMoraTvHome(context)) {
                            confirm = "Go back to the Google TV home screen?" to {
                                runAdbCmd(context, HomeSetup.restoreGoogleTvCmd(context)) { refreshTick++ }
                            }
                        } else {
                            confirm = "Make MoraTV your home screen?" to {
                                runAdbCmd(context, HomeSetup.makeHomeCmd(context)) { refreshTick++ }
                            }
                        }
                    }
                    ActionSettingRow("Default launcher", null, if (HomeSetup.isMoraTvHome(context)) "MoraTV (default)" else "Not set to MoraTV", accent) {
                        confirm = "Set MoraTV as default launcher?" to {
                            runAdbCmd(context, HomeSetup.defaultLauncherCmd(context)) { refreshTick++ }
                        }
                    }
                    ActionSettingRow("Home button service", null, if (HomeSetup.isHomeButtonEnabled(context)) "On" else "Off", accent) {
                        val enable = !HomeSetup.isHomeButtonEnabled(context)
                        confirm = (if (enable) "Enable home button service?" else "Turn off home button service?") to {
                            runAdbCmd(context, if (enable) HomeSetup.enableHomeButtonCmd(context) else HomeSetup.disableHomeButtonCmd(context)) { refreshTick++ }
                        }
                    }
                    ActionSettingRow("Ad & tracker blocking", null, if (dnsOn) "On · NextDNS" else "Off", accent) {
                        val on = dnsOn
                        confirm = (if (on) "Turn off ad & tracker blocking?" else "Turn ad & tracker blocking back on?") to {
                            val cmd = if (on) "settings delete global private_dns_mode; settings delete global private_dns_specifier"
                            else "settings put global private_dns_specifier ${NextDnsStats.profile(context)}.dns.nextdns.io; settings put global private_dns_mode hostname"
                            runAdbCmd(context, cmd) { refreshTick++ }
                        }
                    }
                    ActionSettingRow("Power button", null, if (fullOff) "Full shutdown · logo on every start" else "Quick standby", accent) {
                        val full = fullOff
                        confirm = (if (full) "Switch power off to quick standby?" else "Make power off a full shutdown?") to {
                            val cmd = if (full) "settings delete system power_key_definition" else "settings put system power_key_definition 1"
                            runAdbCmd(context, cmd) { refreshTick++ }
                        }
                    }
                    ActionSettingRow("Animation speed", null, if (fastAnim) "Fast (0.5×)" else "Normal", accent) {
                        val fast = fastAnim
                        confirm = (if (fast) "Back to normal animation speed?" else "Use fast animations?") to {
                            val cmd = if (fast)
                                "settings put global window_animation_scale 1.0; settings put global transition_animation_scale 1.0; settings delete global animator_duration_scale"
                            else
                                "settings put global window_animation_scale 0.5; settings put global transition_animation_scale 0.5; settings put global animator_duration_scale 0.5"
                            runAdbCmd(context, cmd) { refreshTick++ }
                        }
                    }
                    ActionSettingRow("Google TV recommendations", null, if (recsOn) "On" else "Off", accent) {
                        val on = recsOn
                        confirm = (if (on) "Turn off Google TV recommendations?" else "Turn Google TV recommendations back on?") to {
                            val cmd = (if (on) "pm disable-user --user 0 " else "pm enable ") + HomeSetup.TV_RECOMMENDATIONS
                            runAdbCmd(context, cmd) { refreshTick++ }
                        }
                    }
                }
                ActionSettingRow("Projector settings", null, "", accent) {
                    Apps.start(context, Intent(Settings.ACTION_SETTINGS))
                }

                SectionHeaderRow("ABOUT", Icon.GEAR, accent)
                ActionSettingRow("About", null, "Version $versionName", accent) { }
                ActionSettingRow("Check for updates", null, versionName, accent) {
                    val ver = prefs.getString("pending_version", "") ?: ""
                    val url = prefs.getString("pending_url", "") ?: ""
                    if (url.isNotEmpty() && Updater.isNewerVersion(ver, versionName)) {
                        (context as? Activity)?.let { Updater.downloadAndInstall(it, url, ver) }
                    } else {
                        Toast.makeText(context, "No update available (current $versionName)", Toast.LENGTH_SHORT).show()
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
        val panelModifier = Modifier
            .align(Alignment.CenterEnd)
            .padding(top = 12.dp, bottom = 12.dp, end = 18.dp)
            .width(440.dp)
            .fillMaxHeight()
        val panelStyle = launcherSurfaceStyle(20.dp, accent, dark = 0.55f).let { style ->
            if (frosted) style.copy(tint = Color(0xFF1B1E28).copy(alpha = 0.35f))
            else style.copy(tint = panelBg, blurRadius = 30.dp)
        }
        SettingsPanelSurface(
            modifier = panelModifier,
            style = panelStyle,
            radius = if (frosted) 22.dp else 20.dp,
            frosted = frosted,
            backdrop = if (frosted) backdrop else null,
        ) {
            panelColumn()
        }

        if (showHiddenApps) {
            val hidden = remember(showHiddenApps, refreshTick) { hiddenHomeApps(context) }
            AlertDialog(
                onDismissRequest = { showHiddenApps = false },
                title = { Text("Hidden apps") },
                text = {
                    if (hidden.isEmpty()) {
                        Text("No hidden apps.")
                    } else {
                        Column {
                            hidden.forEach { app ->
                                TextButton(onClick = {
                                    U.prefs(context).edit().putBoolean("home_hide_" + app.pkg, false).apply()
                                    refreshTick++
                                    showHiddenApps = false
                                }) {
                                    Text((app.label ?: app.pkg ?: "App") + "  (tap to unhide)")
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showHiddenApps = false }) { Text("Close") } },
            )
        }

        // Centered QR modal dialog (always visible without scrolling).
        val qUrl = qrUrl
        if (qUrl != null) {
            AlertDialog(
                onDismissRequest = { qrUrl = null; stopAddonServer(); stopTmdbServer() },
                containerColor = Color(0xFF1A1F2B),
                titleContentColor = Color.White,
                textContentColor = Color(0xCCFFFFFF),
                shape = RoundedCornerShape(18.dp),
                title = { Text(qrTitle, fontWeight = FontWeight.Bold) },
                text = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                        Text("Scan with your phone", color = Color(0x99FFFFFF), fontSize = 12.sp)
                        Spacer(Modifier.height(12.dp))
                        val b = qrBmp
                        if (b != null) {
                            Box(
                                Modifier
                                    .background(Color.White, RoundedCornerShape(12.dp))
                                    .padding(10.dp)
                            ) {
                                Image(bitmap = b.asImageBitmap(), contentDescription = "QR", modifier = Modifier.size(200.dp))
                            }
                            Spacer(Modifier.height(12.dp))
                        }
                        Text(qUrl, fontSize = 11.sp, color = Color(0xB3FFFFFF), lineHeight = 14.sp)
                    }
                },
                confirmButton = {
                    TextButton(onClick = { qrUrl = null; stopAddonServer(); stopTmdbServer() }) {
                        Text("Close", color = accent)
                    }
                },
            )
        }

        if (editName) {
            AlertDialog(
                onDismissRequest = { editName = false },
                title = { Text("Your name") },
                text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true) },
                confirmButton = {
                    TextButton(onClick = { prefs.edit().putString(U.P_NAME, name.trim()).apply(); editName = false }) { Text("Save") }
                },
                dismissButton = { TextButton(onClick = { editName = false }) { Text("Cancel") } },
            )
        }

        val c = confirm
        if (c != null) {
            AlertDialog(
                onDismissRequest = { confirm = null },
                title = { Text("Confirm") },
                text = { Text(c.first) },
                confirmButton = { TextButton(onClick = { c.second(); confirm = null }) { Text("Yes") } },
                dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
            )
        }
    }
}

private fun lerpColor(a: Color, b: Color, t: Float): Color {
    val f = t.coerceIn(0f, 1f)
    return Color(
        red = a.red + (b.red - a.red) * f,
        green = a.green + (b.green - a.green) * f,
        blue = a.blue + (b.blue - a.blue) * f,
        alpha = a.alpha + (b.alpha - a.alpha) * f,
    )
}

private fun accentLabel(id: String): String = V.ACCENTS.firstOrNull { it[0] == id }?.getOrNull(1) ?: id
private fun edgeLabel(v: Int) = when (v) { 48 -> "Small"; 64 -> "Medium"; 80 -> "Large"; 96 -> "Extra large"; else -> "$v" }
private fun homeEffectName(v: Int) = when (v) { 1 -> "Snow"; 2 -> "Rain"; 3 -> "Fireflies"; 4 -> "Stars"; else -> "Off" }
private fun secondsLabel(v: Int) = if (v >= 60) "1 minute" else "$v seconds"

@Composable
private fun SettingsPanelSurface(
    modifier: Modifier,
    style: GlassStyle,
    radius: androidx.compose.ui.unit.Dp = 20.dp,
    frosted: Boolean = false,
    backdrop: androidx.compose.ui.graphics.layer.GraphicsLayer? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    // Keep a single GenTvGlassPanel call for both themes so switching themes does not
    // replace the panel's composition and drop D-pad focus on the Theme row.
    // In Frosted Glass, blur Home's captured backdrop in-process so the frosted panel
    // works even when the TV disables system window blur.
    GenTvGlassPanel(
        backdrop = backdrop,
        modifier = modifier,
        radius = radius,
        style = style,
        showGleam = !frosted,
        edgeWidth = if (frosted) 1.dp else 1.5.dp,
        content = content,
    )
}

@Composable
private fun SettingsRowSurface(
    modifier: Modifier,
    focused: Boolean,
    accent: Color,
    classicFill: Color,
    classicBorder: Color,
    radius: androidx.compose.ui.unit.Dp = SETTINGS_ROW_CORNER_RADIUS,
    content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit,
) {
    GenTvGlassPanel(
        backdrop = null,
        modifier = modifier,
        radius = radius,
        focused = focused,
        lit = 0f,
        style = launcherSurfaceStyle(radius, accent).copy(
            tint = classicFill,
            edge = Color.White.copy(alpha = 0.18f),
            focusedEdge = if (classicBorder.alpha > 0f) classicBorder else accent,
        ),
        showEdge = true,
        showGleam = false,
        focusScale = 0f,
        content = content,
    )
}

private data class AccentChoice(val id: String?, val label: String, val color: Color?)

@Composable
private fun ColorAccentSetting(
    accentId: String,
    enabled: Boolean,
    expanded: Boolean,
    accent: Color,
    toggleColor: Color,
    modifier: Modifier = Modifier,
    onExpand: () -> Unit,
    onSelect: (String?) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val fill = if (focused) accent.copy(alpha = 0.25f) else Color(0x1AFFFFFF)
    val border = if (focused) accent else Color.Transparent
    val choices = remember {
        listOf(AccentChoice(null, "None", null)) + V.ACCENTS.map { palette ->
            AccentChoice(
                id = palette[0],
                label = palette[1],
                color = Color(android.graphics.Color.parseColor(palette[3])),
            )
        }
    }
    val activeChoice = if (enabled) choices.firstOrNull { it.id == accentId } else choices.first()

    Column(Modifier.fillMaxWidth().padding(bottom = 7.dp)) {
        SettingsRowSurface(
            modifier = Modifier
                .then(modifier)
                .fillMaxWidth()
                .onFocusChanged { focused = it.isFocused }
                .clip(RoundedCornerShape(SETTINGS_ROW_CORNER_RADIUS))
                .clickable(interactionSource = null, indication = null, onClick = onExpand),
            focused = focused,
            accent = accent,
            classicFill = fill,
            classicBorder = border,
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 15.dp, end = 12.dp, top = 9.dp, bottom = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Color Accent", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        if (enabled) "${activeChoice?.label ?: accentLabel(accentId)} accent" else "Off · neutral selections",
                        color = Color(0x99FFFFFF),
                        fontSize = 10.sp,
                    )
                }
                Box(
                    Modifier.padding(4.dp),
                ) {
                    SettingsToggleSwitch(checked = enabled, onColor = toggleColor)
                }
                Spacer(Modifier.width(7.dp))
                Row(
                    Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(if (expanded) "▲" else "▼", color = Color(0xB3FFFFFF), fontSize = 9.sp)
                }
            }
        }

        if (expanded) {
            Spacer(Modifier.height(8.dp))
            SettingsRowSurface(
                modifier = Modifier.fillMaxWidth(),
                focused = false,
                accent = accent,
                classicFill = Color(0x1AFFFFFF),
                classicBorder = Color.Transparent,
            ) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 9.dp, vertical = 10.dp)) {
                    Text("Choose a color", color = Color(0xB3FFFFFF), fontSize = 10.sp)
                    Spacer(Modifier.height(5.dp))
                    choices.chunked(4).forEach { rowChoices ->
                        Row(Modifier.fillMaxWidth()) {
                            rowChoices.forEach { choice ->
                                AccentColorOption(
                                    choice = choice,
                                    selected = if (enabled) choice.id == accentId else choice.id == null,
                                    accent = accent,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onSelect(choice.id) },
                                )
                            }
                            repeat(4 - rowChoices.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AccentColorOption(
    choice: AccentChoice,
    selected: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Column(
        modifier
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = null, indication = null, onClick = onClick)
            .padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AccentSwatch(choice.color, accent, selected || focused, 38.dp, selected)
        Spacer(Modifier.height(3.dp))
        Text(
            choice.label,
            color = if (selected || focused) Color.White else Color(0xB3FFFFFF),
            fontSize = 9.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun AccentSwatch(
    color: Color?,
    accent: Color,
    selected: Boolean,
    size: androidx.compose.ui.unit.Dp,
    showCheck: Boolean = false,
) {
    val innerSize = size - if (selected) 8.dp else 0.dp
    Box(
        Modifier
            .size(size)
            .then(if (selected) Modifier.border(2.dp, accent, CircleShape) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(innerSize)
                .then(
                    if (color == null) {
                        Modifier.border(1.dp, Color(0x99FFFFFF), CircleShape)
                    } else {
                        Modifier.background(color, CircleShape)
                    }
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (showCheck) {
                Text(
                    "✓",
                    color = if (color == null) Color.White else accentCheckColor(color),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

private fun accentCheckColor(color: Color): Color {
    val luminance = 0.299f * color.red + 0.587f * color.green + 0.114f * color.blue
    return if (luminance > 0.58f) Color(0xFF111318) else Color.White
}

@Composable
private fun SectionHeaderRow(title: String, iconType: Int, accent: Color) {
    Spacer(Modifier.height(16.dp))
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 2.dp, bottom = 7.dp)) {
        Box(
            Modifier
                .size(22.dp)
                .background(accent.copy(alpha = 0.18f), RoundedCornerShape(7.dp)),
            contentAlignment = Alignment.Center,
        ) {
            IconGlyph(iconType, accent, Modifier.size(13.dp))
        }
        Spacer(Modifier.width(8.dp))
        Text(
            title,
            color = accent,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.6.sp,
        )
    }
}

@Composable
private fun ChoiceSettingRow(
    title: String,
    value: String,
    accent: Color,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onStep: (Int) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val activeFocus = enabled && focused
    val bg = if (activeFocus) accent.copy(alpha = 0.25f) else Color(0x1AFFFFFF)
    val border = if (activeFocus) accent else Color.Transparent
    val rowModifier = modifier
        .fillMaxWidth()
        .padding(bottom = 7.dp)
        .clip(RoundedCornerShape(SETTINGS_ROW_CORNER_RADIUS))
        .then(
            if (enabled) {
                Modifier
                    .onFocusChanged { focused = it.isFocused }
                    .onPreviewKeyEvent { e ->
                        val native = e.nativeKeyEvent
                        if (native.action == KeyEvent.ACTION_DOWN) {
                            when (native.keyCode) {
                                KeyEvent.KEYCODE_DPAD_LEFT -> { onStep(-1); true }
                                KeyEvent.KEYCODE_DPAD_RIGHT -> { onStep(1); true }
                                else -> false
                            }
                        } else false
                    }
                    .clickable(interactionSource = null, indication = null) { onStep(1) }
            } else Modifier
        )
    SettingsRowSurface(rowModifier, activeFocus, accent, bg, border, SETTINGS_ROW_CORNER_RADIUS) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 11.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                title,
                color = when {
                    !enabled -> Color(0x66FFFFFF)
                    else -> Color.White
                },
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                if (activeFocus) "‹  $value  ›" else value,
                color = when {
                    !enabled -> Color(0x55FFFFFF)
                    activeFocus -> Color.White
                    else -> Color(0xB3FFFFFF)
                },
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ToggleSettingRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    accent: Color,
    toggleColor: Color,
    offToggleColor: Color = Color(0x33FFFFFF),
    leadingIcon: Int? = null,
    bottomPad: androidx.compose.ui.unit.Dp = 7.dp,
    onLongClick: (() -> Unit)? = null,
    onToggle: () -> Unit,
) {
    ReorderableToggleSettingRow(
        title = title,
        subtitle = subtitle,
        checked = checked,
        isReordering = false,
        accent = accent,
        toggleColor = toggleColor,
        offToggleColor = offToggleColor,
        leadingIcon = leadingIcon,
        bottomPad = bottomPad,
        onToggleReorder = onLongClick,
        onToggle = onToggle,
    )
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ReorderableToggleSettingRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    isReordering: Boolean = false,
    accent: Color,
    toggleColor: Color,
    offToggleColor: Color = Color(0x33FFFFFF),
    leadingIcon: Int? = null,
    bottomPad: androidx.compose.ui.unit.Dp = 7.dp,
    modifier: Modifier = Modifier,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
    onToggleReorder: (() -> Unit)? = null,
    onToggle: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val longPressHandled = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    val focus by animateFloatAsState(
        targetValue = if (focused && !isReordering) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 430f),
        label = "settingRowFocus",
    )

    val highlightColor = Color(0xFFF2C94C)
    val ink = if (isReordering) highlightColor else Color.White
    val softInk = if (isReordering) highlightColor.copy(alpha = 0.85f) else Color(0xCCFFFFFF)
    val iconInk = if (isReordering) highlightColor else Color(0xCCFFFFFF)
    val bg = when {
        isReordering && focused -> highlightColor.copy(alpha = 0.35f)
        isReordering -> highlightColor.copy(alpha = 0.20f)
        else -> lerpColor(Color(0x14FFFFFF), accent.copy(alpha = 0.25f), focus)
    }
    val border = when {
        isReordering -> highlightColor
        else -> Color.Transparent
    }

    val clickModifier = if (onToggleReorder != null) {
        Modifier.combinedClickable(
            onClick = {
                if (isReordering) {
                    onToggleReorder()
                } else if (!longPressHandled.getAndSet(false)) {
                    onToggle()
                }
            },
            onLongClick = {
                if (longPressHandled.compareAndSet(false, true)) {
                    onToggleReorder()
                }
            }
        )
    } else {
        Modifier.clickable(onClick = onToggle)
    }

    val rowModifier = modifier
        .fillMaxWidth()
        .padding(bottom = bottomPad)
        .onFocusChanged { focused = it.isFocused }
        .then(clickModifier)
        .onPreviewKeyEvent { keyEvent ->
            val native = keyEvent.nativeKeyEvent
            val code = native.keyCode
            val isCenter = code == android.view.KeyEvent.KEYCODE_DPAD_CENTER ||
                    code == android.view.KeyEvent.KEYCODE_ENTER ||
                    code == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER

            if (native.action == android.view.KeyEvent.ACTION_DOWN) {
                if (isReordering) {
                    when (code) {
                        android.view.KeyEvent.KEYCODE_DPAD_UP -> {
                            onMoveUp?.invoke()
                            return@onPreviewKeyEvent true
                        }
                        android.view.KeyEvent.KEYCODE_DPAD_DOWN -> {
                            onMoveDown?.invoke()
                            return@onPreviewKeyEvent true
                        }
                        android.view.KeyEvent.KEYCODE_BACK, android.view.KeyEvent.KEYCODE_ESCAPE -> {
                            onToggleReorder?.invoke()
                            return@onPreviewKeyEvent true
                        }
                    }
                }
                if (isCenter && onToggleReorder != null) {
                    if (native.isLongPress || native.repeatCount >= 1) {
                        if (longPressHandled.compareAndSet(false, true)) {
                            onToggleReorder()
                        }
                        return@onPreviewKeyEvent true
                    }
                }
            } else if (native.action == android.view.KeyEvent.ACTION_UP && isCenter) {
                if (longPressHandled.getAndSet(false)) {
                    return@onPreviewKeyEvent true
                }
            }
            false
        }
    SettingsRowSurface(
        modifier = rowModifier,
        focused = focused,
        accent = accent,
        classicFill = bg,
        classicBorder = border,
        radius = SETTINGS_ROW_CORNER_RADIUS,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingIcon != null) {
                IconGlyph(
                    leadingIcon,
                    iconInk,
                    Modifier.size(16.dp)
                )
                Spacer(Modifier.width(10.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    color = ink,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subText = if (isReordering) "Up/Down to move · OK to place" else subtitle
                if (!subText.isNullOrEmpty()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        subText,
                        color = softInk,
                        fontSize = 10.sp,
                        lineHeight = 13.sp
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            SettingsToggleSwitch(
                checked = checked,
                onColor = toggleColor,
                offColor = lerpColor(offToggleColor, Color(0x33000000), focus),
            )
        }
    }
}

@Composable
private fun SettingsToggleSwitch(checked: Boolean, onColor: Color, offColor: Color = Color(0x33FFFFFF)) {
    val trackColor by animateColorAsState(if (checked) onColor else offColor, label = "toggleTrack")
    val knobOffset by animateDpAsState(if (checked) 18.dp else 2.dp, label = "toggleKnob")
    Box(
        Modifier
            .size(width = 38.dp, height = 22.dp)
            .background(trackColor, CircleShape)
    ) {
        Box(
            Modifier
                .offset(x = knobOffset, y = 2.dp)
                .size(18.dp)
                .background(Color.White, CircleShape)
        )
    }
}

@Composable
private fun ActionSettingRow(
    title: String,
    subtitle: String? = null,
    value: String,
    accent: Color,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val bg = if (focused) accent.copy(alpha = 0.25f) else Color(0x1AFFFFFF)
    val border = if (focused) accent else Color.Transparent
    val rowModifier = Modifier
        .fillMaxWidth()
        .padding(bottom = 7.dp)
        .onFocusChanged { focused = it.isFocused }
        .clickable(onClick = onClick)
    SettingsRowSurface(rowModifier, focused, accent, bg, border, SETTINGS_ROW_CORNER_RADIUS) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 11.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
                if (!subtitle.isNullOrEmpty()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        subtitle,
                        color = Color(0x99FFFFFF),
                        fontSize = 10.sp,
                    )
                }
            }
            if (value.isNotEmpty()) {
                Spacer(Modifier.width(10.dp))
                Text(
                    value,
                    color = if (focused) Color.White else Color(0xB3FFFFFF),
                    fontSize = 11.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 180.dp),
                )
            } else {
                Spacer(Modifier.width(10.dp))
                Text(
                    "›",
                    color = Color(0x99FFFFFF),
                    fontSize = 18.sp,
                )
            }
        }
    }
}

@Composable
private fun DeleteChip(
    @Suppress("UNUSED_PARAMETER") accent: Color,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(50)
    val fill by animateColorAsState(
        targetValue = if (focused) Color(0xFFD3261D) else Color(0x55A03333),
        label = "deleteChipFill",
    )
    Box(
        Modifier
            .onFocusChanged { focused = it.isFocused }
            .background(fill, shape)
            .border(1.5.dp, if (focused) Color.White.copy(alpha = 0.55f) else Color.Transparent, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text("Delete", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

private fun hiddenHomeCount(context: android.content.Context): Int {
    return try {
        val apps = Apps.load(context)
        val p = U.prefs(context)
        apps.count { p.getBoolean("home_hide_" + it.pkg, false) }
    } catch (_: Throwable) { 0 }
}

private fun hiddenHomeApps(context: android.content.Context): List<Apps.App> {
    return try {
        val apps = Apps.load(context)
        val p = U.prefs(context)
        apps.filter { p.getBoolean("home_hide_" + it.pkg, false) }
    } catch (_: Throwable) { emptyList() }
}

private fun installLiveTv(context: android.content.Context) {
    val src = try { U.prefs(context).getString(GuideActivity.P_SRC, "") ?: "" } catch (_: Throwable) { "" }
    if (src.isBlank()) {
        Toast.makeText(context, "Set your live TV addon link first (see the setup guide)", Toast.LENGTH_LONG).show()
        return
    }
    val manifest = src.trim().trimEnd('/') + "/manifest.json"
    try {
        val i = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(manifest.replaceFirst("^https".toRegex(), "stremio")))
        i.setPackage(U.NUVIO)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(i)
    } catch (_: Throwable) {
        Toast.makeText(context, "Nuvio isn't installed", Toast.LENGTH_SHORT).show()
    }
}

private fun dnsOn(context: android.content.Context): Boolean {
    return try { android.provider.Settings.Global.getString(context.contentResolver, "private_dns_mode") == "hostname" } catch (_: Throwable) { false }
}

private fun fullOff(context: android.content.Context): Boolean {
    return try { android.provider.Settings.System.getInt(context.contentResolver, "power_key_definition", 0) == 1 } catch (_: Throwable) { false }
}

private fun fastAnim(context: android.content.Context): Boolean {
    return try { android.provider.Settings.Global.getFloat(context.contentResolver, "window_animation_scale", 1f) < 0.9f } catch (_: Throwable) { false }
}

private fun pkgEnabled(context: android.content.Context, pkg: String): Boolean {
    return try {
        val st = context.packageManager.getApplicationEnabledSetting(pkg)
        st == android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT || st == android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    } catch (_: Throwable) { false }
}

private fun runAdbCmd(context: android.content.Context, cmd: String, onDone: () -> Unit = {}) {
    Toast.makeText(context, "Working…", Toast.LENGTH_SHORT).show()
    U.IO.execute {
        val out = try { AdbLocal.exec(context.applicationContext, cmd) } catch (_: Throwable) { null }
        U.MAIN.post {
            if (out == null) {
                Toast.makeText(
                    context,
                    if ("waiting" == AdbLocal.state) "Allow the network debugging prompt on screen, then try again"
                    else "Couldn't reach the projector's debugging port. Turn on network debugging in developer options.",
                    Toast.LENGTH_LONG
                ).show()
            } else {
                Toast.makeText(context, "Done", Toast.LENGTH_SHORT).show()
                onDone()
            }
        }
    }
}
