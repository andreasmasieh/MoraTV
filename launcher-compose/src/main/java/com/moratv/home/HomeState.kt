package com.moratv.home

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.moratv.glass.GlassStyle
import java.text.NumberFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val MAIN = Handler(Looper.getMainLooper())

internal data class HeroState(
    val key: Any? = null,
    val label: String = "MoraTV",
    val title: String = "",
    val logo: String? = null,
    val line: String = "",
    val progress: Float = 0f,
    val remaining: String = "",
    val art: String? = null,
)

internal data class LowerRow(
    val key: String,
    val title: String,
    val extra: String?,
    val isAddon: Boolean = false,
    val addon: Addons.Addon? = null,
    val catalog: Addons.Catalog? = null,
)

/** Mirrors HomeActivity's state, loaders and imperative actions for the Compose home. */
internal class HomeState(val activity: MainActivity) {
    val app: Context = activity.applicationContext
    val prefs = U.prefs(activity)
    val trailer = HomeTrailer(activity)
    val usesClassic2BackdropBlur: Boolean
        get() = V.uiThemeId(activity) == V.UI_CLASSIC2

    var edge by mutableIntStateOf(64)
    var accent by mutableIntStateOf(0xFFC9B8FF.toInt())
    var started by mutableStateOf(false)
    var coldStart by mutableStateOf(true)
    var nuvioAt = 0L
    var cwFocusIndex by mutableIntStateOf(-1)
    var lastFocusedHomeId by mutableStateOf("cw-0")
    var lastInput by mutableLongStateOf(System.currentTimeMillis())

    // Content
    var cw by mutableStateOf(emptyList<ContinueWatchlist.Item>())
    var apps by mutableStateOf(emptyList<Apps.App>())
    var lowerRows by mutableStateOf(emptyList<LowerRow>())
    var addonItems by mutableStateOf(mapOf<String, List<ContinueWatchlist.Item>>())
    var addonLoading by mutableStateOf(emptySet<String>())
    var cwCount by mutableStateOf("")
    var cwTonight by mutableStateOf("")
    var svcExtra by mutableStateOf("")
    var appsExtra by mutableStateOf("")
    var reorder by mutableStateOf<Pair<String, String>?>(null)
    var reorderTick by mutableIntStateOf(0)
    var appMenuFor by mutableStateOf<Apps.App?>(null)
    var hero by mutableStateOf(HeroState())
    private var heroKey: Any? = null
    private var heroToken = 0
    private var pendingHero: Runnable? = null

    // Status
    var clock by mutableStateOf("")
    var weather by mutableStateOf("")
    var weatherIcon by mutableIntStateOf(-1)
    var memText by mutableStateOf("")
    var memUsed by mutableFloatStateOf(0f)
    var memLow by mutableStateOf(false)
    var privacy by mutableStateOf("")
    var privacyOn by mutableStateOf(false)
    var wifiIcon by mutableIntStateOf(Icon.WIFI)
    var updateAvailable by mutableStateOf(Updater.isEmulator())
    var wifiLabel by mutableStateOf("Connected")

    // Overlays
    var showPanel by mutableStateOf(false)
    var showMem by mutableStateOf(false)
    var showSettings by mutableStateOf(false)
    var memPanelFocused by mutableStateOf(false)
    var memStats by mutableStateOf<MemStats.Stats?>(null)
    var memNote by mutableStateOf<String?>(null)
    var showGetStarted by mutableStateOf(false)
    var ambient by mutableStateOf(false)
    var ambientCaption by mutableStateOf<HeroState?>(null)

    // Background views (created in MainActivity and embedded in Compose)
    var wall: HeroWall? = null
    var shade: Shade? = null
    var effect: HomeEffect? = null
    var player: ScenePlayer? = null
    val footnote: String
        get() = if (nextDnsOn()) "Ad & tracker blocking: on (NextDNS)" else "Ad blocking: off"

    private var startedAt = 0L
    private var receiversOn = false
    private var netCb: ConnectivityManager.NetworkCallback? = null
    private var addonOnce = false
    private var ambientIdx = -1
    private var freeing = false
    private var memLoading = false
    private var updateChecking = false
    private var setupLauncherFocus by mutableStateOf(false)
    private var setupHomeFocus by mutableStateOf(false)
    private var setupDoneFocus by mutableStateOf(false)
    var getStartedVersion by mutableIntStateOf(0)

    private val timeRx = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) { updateClock() }
    }
    private val pkgRx = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) { loadApps() }
    }
    private val clockTick = object : Runnable {
        override fun run() {
            updateClock()
            if (started) MAIN.postDelayed(this, 1000L)
        }
    }
    private val memTick = object : Runnable {
        override fun run() {
            updateMemory()
            if (started) MAIN.postDelayed(this, 15000L)
        }
    }
    private val idleTick = object : Runnable {
        override fun run() {
            if (!started) return@run
            val mins = prefs.getInt(U.P_AMBIENT_MIN, 3)
            if (!ambient && mins > 0 && System.currentTimeMillis() - lastInput > mins * 60000L) enterAmbient()
            MAIN.postDelayed(this, 10000L)
        }
    }
    private val openMem = Runnable {
        if (started) showMemPanel()
    }
    private val ambientCycleTick = object : Runnable {
        override fun run() {
            val secs = prefs.getInt(U.P_AMBIENT_CYCLE, 30)
            if (cw.isEmpty()) return@run
            ambientIdx = (ambientIdx + 1) % cw.size
            showItem(cw[ambientIdx], "Continue")
            if (secs > 0) MAIN.postDelayed(this, secs * 1000L)
        }
    }

    fun start() {
        started = true
        lastInput = System.currentTimeMillis()
        applyIntentExtras(activity.intent)
        askPermissions()
        reloadTheme()
        registerReceivers()
        updateClock()
        updateNetwork()
        updatePrivacy()
        updateMemory()
        loadWeather()
        if (NextDnsStats.configured(activity)) U.IO.execute {
            try { NextDnsStats.load(activity) } catch (_: Throwable) {}
            MAIN.post { updatePrivacy() }
        }
        MAIN.removeCallbacks(clockTick)
        MAIN.post(clockTick)
        MAIN.removeCallbacks(memTick)
        MAIN.post(memTick)
        MAIN.removeCallbacks(idleTick)
        MAIN.postDelayed(idleTick, 10000L)
        refreshAll()
        startBackground()
        checkBackgroundUpdate()
        if (!prefs.getBoolean(U.P_SETUP_DONE, false)) showGetStartedDialog()
        applyHomeEffect()
        trailer.setActive(true)
    }

    fun stop() {
        started = false
        wall?.pause()
        player?.stop()
        effect?.pause()
        trailer.destroy()
        MAIN.removeCallbacks(clockTick)
        MAIN.removeCallbacks(memTick)
        MAIN.removeCallbacks(idleTick)
        MAIN.removeCallbacks(openMem)
        MAIN.removeCallbacks(ambientCycleTick)
        cancelPendingHero()
        unregisterReceivers()
        if (ambient) exitAmbient(false)
    }

    fun destroy() {
        trailer.destroy()
        cancelPendingHero()
    }

    fun noteInput() {
        lastInput = System.currentTimeMillis()
        if (ambient) exitAmbient(true)
    }

    // ------------------------------------------------------------------ theme / background

    fun reloadTheme() {
        edge = V.edge(activity)
        V.loadTheme(activity)
        accent = V.accent()
        shade?.set(V.BG, null)
    }

    fun setAccent(raw: Int?) {
        V.artAccent = raw?.let { ArtColor.asAccent(it) }
        accent = V.accent()
        Ui.accent = accent
        shade?.set(V.BG, raw?.let { ArtColor.asGlow(it) })
    }

    fun applyHomeEffect() {
        effect?.pause()
        effect = null
        val mode = prefs.getInt(U.P_EFFECT, 0)
        if (mode != 0) {
            val e = HomeEffect(activity).apply {
                setMode(mode)
                setWeatherCode(prefs.getInt("wx_code", -1))
            }
            effect = e
            if (started) e.resume()
        }
    }

    fun artMode(): Boolean = U.MODE_NUVIO == U.mode(activity)

    fun configurePlayer() {
        val p = player ?: return
        p.configure(Scene.rotation(activity), prefs.getInt(U.P_SCENE_SECS, 30),
            prefs.getBoolean(U.P_LIFT, true), prefs.getBoolean(U.P_SOUND, false))
    }

    fun startBackground() {
        val p = player
        if (p != null) {
            if (p.count() == 0) configurePlayer()
            p.start(coldStart && prefs.getBoolean(U.P_START_MARS, true))
            coldStart = false
        }
        wall?.resume()
        loadNuvio()
    }

    // ------------------------------------------------------------------ content

    fun refreshAll() {
        loadApps()
        loadNuvio(force = true)
        rebuildLowerRows()
        loadWeather()
        updateClock()
        updateNetwork()
        updatePrivacy()
        updateMemory()
        if (!addonOnce) {
            addonOnce = true
            U.IO.execute {
                try {
                    Addons.installFromManifestUrl(app, "https://tmdb-discover-plus.elfhosted.com/BFF2Lm3k4m/manifest.json")
                    MAIN.post { rebuildLowerRows() }
                } catch (_: Throwable) {
                }
            }
        }
    }

    fun loadApps() {
        U.IO.execute {
            val list = try { Apps.load(app) } catch (_: Throwable) { emptyList() }
            MAIN.post { apps = list; rebuildLowerRows() }
        }
    }

    fun loadNuvio(force: Boolean = false) {
        val fill = prefs.getBoolean(U.P_HERO_FILL, true)
        U.IO.execute {
            val r = try { ContinueWatchlist.load(app, fill) } catch (_: Throwable) { null }
            MAIN.post {
                nuvioAt = System.currentTimeMillis()
                val hidden = prefs.getStringSet("cw_hidden", emptySet()) ?: emptySet()
                cw = (r?.continueWatching ?: emptyList()).filter { !hidden.contains(it.key()) }
                val queued = cw.sumOf { if (it.durationMs > 0) (it.durationMs - it.positionMs).coerceAtLeast(0) / 60000 else 0 }
                val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                cwTonight = if ((hour >= 17 || hour < 3) && queued >= 10)
                    "·  Tonight · about " + ContinueWatchlist.duration(queued * 60000L) + " to catch up"
                else ""
                if (!force && heroKey == null && pendingHero == null && cw.isEmpty()) showGreeting()
            }
        }
    }

    fun rebuildLowerRows() {
        val order = split(prefs.getString("home_row_order", "cw,svc,apps"))
        val hidden = split(prefs.getString("home_row_hidden", "")).toSet()
        val out = ArrayList<LowerRow>()
        val catalogs = LinkedHashMap<String, Pair<Addons.Addon, Addons.Catalog>>()
        val addonList = try { Addons.load(app) } catch (_: Throwable) { emptyList() }
        for (a in addonList) {
            if (!a.enabled) continue
            for (c in a.catalogs) {
                if (!c.enabled) continue
                catalogs[c.rowKey(a.id)] = a to c
            }
        }
        val tokens = ArrayList<String>()
        for (tok in order) {
            if (tok == "cw") continue
            if (tok.startsWith("addon:")) {
                val prefix = "addoncat:" + tok.substring("addon:".length) + "|"
                for (k in catalogs.keys) if (k.startsWith(prefix) && !tokens.contains(k)) tokens.add(k)
            } else if (!tokens.contains(tok)) tokens.add(tok)
        }
        for (k in catalogs.keys) if (!tokens.contains(k)) tokens.add(k)
        for (k in listOf("svc", "apps")) if (!tokens.contains(k)) tokens.add(k)

        val svcEnabled = prefs.getBoolean("home_row_enabled_svc", true)
        val appsEnabled = prefs.getBoolean("home_row_enabled_apps", true)
        val player = prefs.getInt("open_player", 0)
        val svcLabel = if (player == 1) "on Stremio" else "on Nuvio"
        val reorderHint = "Reorder with ◀ ▶ · OK to finish"
        for (k in tokens) {
            if (hidden.contains(k)) continue
            when {
                k == "svc" && svcEnabled -> out.add(LowerRow(k, "Streaming Services",
                    if (reorder?.first == "svc") reorderHint else svcLabel))
                k == "apps" && appsEnabled -> out.add(LowerRow(k, "Apps",
                    if (reorder?.first == "apps") reorderHint else null))
                catalogs.containsKey(k) -> {
                    val (a, c) = catalogs[k]!!
                    out.add(LowerRow(k, a.catalogTitle(c) ?: c.name ?: "Catalog", a.name, true, a, c))
                }
            }
        }
        lowerRows = out
        svcExtra = out.firstOrNull { it.key == "svc" }?.extra ?: svcLabel
        appsExtra = out.firstOrNull { it.key == "apps" }?.extra ?: ""
        // Load addon rows.
        MAIN.post {
            for (row in lowerRows) if (row.isAddon) loadAddonRow(row)
        }
    }

    /** Lazy-load addon catalogs near the current scroll position (max 20 posters per row). */
    fun loadVisibleAddonRows(scrollOffsetDp: Int) {
        val rows = lowerRows
        var top = 0
        for (row in rows) {
            val height = if (row.isAddon) 166 else 96
            val bottom = top + height
            if (row.isAddon && bottom >= scrollOffsetDp - 200 && top <= scrollOffsetDp + 650) {
                loadAddonRow(row)
            }
            top = bottom + 8
        }
    }

    fun loadAddonRow(row: LowerRow) {
        val a = row.addon ?: return
        val c = row.catalog ?: return
        if (addonItems.containsKey(row.key) || addonLoading.contains(row.key)) return
        addonLoading = addonLoading + row.key
        U.IO.execute {
            var items = try { Addons.fetchCatalogItems(a, c) } catch (_: Throwable) { emptyList() }
            if (items.isEmpty()) {
                try { Thread.sleep(800) } catch (_: Throwable) {}
                items = try { Addons.fetchCatalogItems(a, c) } catch (_: Throwable) { emptyList() }
            }
            val picked = items.filterNotNull().take(20)
            android.util.Log.i("MoraTVAddons", "loaded row=${row.key} items=${picked.size} from=${a.name}/${c.id}")
            MAIN.post {
                addonLoading = addonLoading - row.key
                addonItems = addonItems + (row.key to picked)
            }
        }
    }

    fun pinnedApps(): List<Apps.App> {
        val raw = ArrayList<Apps.App>()
        for (a in apps) if (prefs.getBoolean("pin_" + a.pkg, false) && !homeHidden(a)) raw.add(a)
        if (raw.size < 3) {
            for (a in Apps.favourites(activity, apps, 7)) {
                if (raw.size >= 7) break
                if (!raw.contains(a) && !homeHidden(a)) raw.add(a)
            }
        }
        val saved = prefs.getString("apps_order", "")
        if (saved.isNullOrEmpty()) return raw
        val out = ArrayList<Apps.App>()
        for (pkg in saved.split(",")) {
            for (a in raw) if (pkg == a.pkg && !out.contains(a)) { out.add(a); break }
        }
        for (a in raw) if (!out.contains(a)) out.add(a)
        return out
    }

    fun serviceOrder(): List<String> {
        val def = ArrayList<String>().apply { add("live"); for (s in Streaming.ALL) add(s.key) }
        val saved = prefs.getString("svc_order", "")
        if (saved.isNullOrEmpty()) return def
        val out = ArrayList<String>()
        for (k in saved.split(",")) if (def.contains(k) && !out.contains(k)) out.add(k)
        for (k in def) if (!out.contains(k)) out.add(k)
        return out
    }

    fun continueRowVisible(): Boolean = cw.isNotEmpty() &&
        prefs.getBoolean("home_row_enabled_cw", true) &&
        !prefs.getString("home_row_hidden", "").orEmpty().contains("cw")

    fun focusableHomeRows(): List<Pair<String, List<String>>> {
        val rows = ArrayList<Pair<String, List<String>>>()
        if (continueRowVisible()) rows.add("cw" to cw.indices.map { "cw-$it" })
        for (row in lowerRows) {
            val ids = when (row.key) {
                "svc" -> serviceOrder().map { "svc:$it" }
                "apps" -> pinnedApps().map { "app:${it.pkg}" } + "allapps-row"
                else -> addonItems[row.key].orEmpty().map { "addon:${row.key}:${it.key()}" }
            }
            if (ids.isNotEmpty()) rows.add(row.key to ids)
        }
        return rows
    }

    fun firstHomeFocusKey(): String? = focusableHomeRows().firstOrNull()?.second?.firstOrNull()

    fun homeHidden(a: Apps.App): Boolean = prefs.getBoolean("home_hide_" + a.pkg, false)

    fun hiddenApps(): List<Apps.App> = apps.filter { homeHidden(it) }

    fun hideApp(a: Apps.App) {
        prefs.edit().putBoolean("home_hide_" + a.pkg, true).apply()
        rebuildLowerRows()
    }

    fun showHiddenApps() {
        val hidden = hiddenApps()
        if (hidden.isEmpty()) {
            Toast.makeText(activity, "No hidden apps", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Show on Home")
            .setItems(hidden.map { it.label }.toTypedArray()) { _, which ->
                val a = hidden[which]
                prefs.edit().remove("home_hide_" + a.pkg).apply()
                rebuildLowerRows()
            }
            .show()
    }

    fun appMenu(a: Apps.App) {
        if (a.pkg != null) appMenuFor = a
    }

    fun dismissAppMenu() {
        appMenuFor = null
        requestFocus(lastFocusedHomeId)
    }

    fun unpinApp(a: Apps.App) {
        val pkg = a.pkg ?: return
        prefs.edit()
            .putBoolean("pin_$pkg", false)
            .putBoolean("home_hide_$pkg", true)
            .apply()
        rebuildLowerRows()
        requestFocus("app-first")
    }

    fun continueMenu(it: ContinueWatchlist.Item) {
        AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(it.title)
            .setItems(arrayOf("Remove from Home")) { _, _ ->
                val hidden = (prefs.getStringSet("cw_hidden", emptySet()) ?: emptySet()).toMutableSet()
                hidden.add(it.key())
                prefs.edit().putStringSet("cw_hidden", hidden).apply()
                loadNuvio()
                focusRequestKey = "cw-0"
            }
            .show()
    }

    fun removeContinue(it: ContinueWatchlist.Item) {
        val hidden = (prefs.getStringSet("cw_hidden", emptySet()) ?: emptySet()).toMutableSet()
        hidden.add(it.key())
        prefs.edit().putStringSet("cw_hidden", hidden).apply()
        cw = cw.filter { !hidden.contains(it.key()) }
        focusRequestKey = "cw-0"
    }

    /** Focus request token consumed by HomeScreen (e.g. "cw-0", "app-first", "key:<key>"). */
    var focusRequestKey by mutableStateOf<String?>(null)
    var focusRequestTick by mutableIntStateOf(0)

    fun requestFocus(key: String) {
        focusRequestKey = key
        focusRequestTick++
    }

    // ------------------------------------------------------------------ reorder

    fun startReorder(kind: String, key: String) {
        reorder = kind to key
        reorderTick++
        rebuildLowerRows()
        requestFocus(if (kind == "svc") "svc:$key" else "app:$key")
    }

    fun endReorder() {
        if (reorder == null) return
        val lastKey = reorder?.second
        val kind = reorder?.first
        reorder = null
        reorderTick++
        rebuildLowerRows()
        if (lastKey != null && kind != null) {
            requestFocus(if (kind == "svc") "svc:$lastKey" else "app:$lastKey")
        }
    }

    fun moveItem(kind: String, key: String, dir: Int) {
        val order = if (kind == "svc") serviceOrder().toMutableList() else pinnedApps().mapNotNull { it.pkg }.toMutableList()
        val i = order.indexOf(key)
        val j = i + dir
        if (i < 0 || j < 0 || j >= order.size) return
        order[i] = order[j].also { order[j] = order[i] }
        prefs.edit().putString(if (kind == "svc") "svc_order" else "apps_order", order.joinToString(",")).apply()
        reorder = kind to key
        reorderTick++
        rebuildLowerRows()
        requestFocus(if (kind == "svc") "svc:$key" else "app:$key")
    }

    // ------------------------------------------------------------------ hero

    fun showGreeting() {
        val cal = Calendar.getInstance()
        val name = prefs.getString(U.P_NAME, "") ?: ""
        val hi = U.greeting(cal.get(Calendar.HOUR_OF_DAY)) + (if (name.isEmpty()) "" else ", " + name)
        val date = DateFormat.format("EEEE, d MMMM", Date()).toString()
        cancelPendingHero()
        heroKey = null
        setHeroNow(HeroState(null, "MoraTV", hi, null, date, 0f, "", null))
    }

    fun showApp(app: Apps.App) {
        cancelTrailer()
        val art = try { Apps.bannerPath(activity.applicationContext, app) } catch (_: Throwable) { null }
        showHero(
            HeroState(
                key = "app:${app.pkg}",
                label = "App",
                title = app.label ?: app.pkg ?: "App",
                logo = null,
                line = "Press OK to open",
                art = art
            )
        )
    }

    fun showItem(it: ContinueWatchlist.Item, label: String) {
        var line = if (!it.episode.isNullOrEmpty()) it.episode else it.meta()
        var remaining: String? = null
        if (it.durationMs > 0) {
            val left = (it.durationMs - it.positionMs).coerceAtLeast(0)
            val c = Calendar.getInstance().apply { add(Calendar.MILLISECOND, left.toInt()) }
            remaining = ContinueWatchlist.duration(left) + " left · done by " + DateFormat.getTimeFormat(activity).format(c.time)
        }
        var heroLabel = label
        if ("Continue" == label && it.pkg != null) {
            val appName = Apps.label(activity, it.pkg)
            if (!appName.isNullOrEmpty()) heroLabel = if (it.isNuvio()) "Continue" else "Continue on $appName"
        }
        val ambLine = ambientMetaLine(it)
        showHero(
            HeroState(
                key = it.key(),
                label = heroLabel,
                title = it.title ?: "",
                logo = it.logo,
                line = line ?: "",
                progress = it.progress(),
                remaining = remaining ?: "",
                art = Img.sized(it.art(), "w1280"),
            )
        )
        if (!ambient) scheduleTrailer(it)
        if (it.year.isNullOrEmpty() || it.genre.isNullOrEmpty() || it.tmdbId <= 0 || (it.logo.isNullOrEmpty() && it.tmdbId > 0)) {
            val k = it.key()
            U.IO.execute {
                val metaChanged = try { Streaming.tmdbFillMeta(activity, it) } catch (_: Throwable) { false }
                val logo = if (it.logo.isNullOrEmpty() && it.tmdbId > 0) try { Streaming.tmdbLogo(activity, it) } catch (_: Throwable) { null } else null
                if (metaChanged || logo != null) MAIN.post {
                    if (logo != null) it.logo = logo
                    if (k == heroKey) {
                        if (metaChanged && it.episode.isNullOrEmpty()) {
                            hero = hero.copy(line = it.meta())
                            if (ambient) ambientCaption = ambientCaption?.copy(line = ambLine)
                        }
                        if (logo != null) hero = hero.copy(logo = logo)
                    }
                }
            }
        }
    }

    fun showHero(next: HeroState) {
        if (next.key != null && next.key == heroKey) return
        cancelPendingHero()
        setHeroNow(next)
    }

    private fun setHeroNow(next: HeroState) {
        if (next.key != null && next.key == heroKey) return
        if (trailer.playingKey != null && trailer.playingKey != next.key?.toString()) cancelTrailer()
        heroKey = next.key
        heroToken++
        hero = next
        if (ambient) ambientCaption = next
        if (!next.art.isNullOrEmpty()) {
            val token = heroToken
            val art = next.art
            U.IO.execute {
                val bm = try { Img.loadSync(app, art, 1280) } catch (_: Throwable) { null }
                if (bm != null && token == heroToken) MAIN.post {
                    if (token == heroToken) {
                        wall?.show(bm)
                        if (prefs.getBoolean("art_colours", true)) {
                            U.IO.execute {
                                val c = try { ArtColor.extract(bm) } catch (_: Throwable) { null }
                                MAIN.post { if (token == heroToken) setAccent(c) }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun cancelPendingHero() {
        pendingHero?.let { MAIN.removeCallbacks(it) }
        pendingHero = null
    }

    private fun ambientMetaLine(it: ContinueWatchlist.Item): String {
        val parts = ArrayList<String>()
        it.year?.takeIf { y -> y.isNotEmpty() }?.let { y -> parts.add(y) }
        it.genre?.takeIf { g -> g.isNotEmpty() }?.let { g -> parts.add(g) }
        if (parts.isEmpty()) it.episode?.takeIf { e -> e.isNotEmpty() }?.let { e -> parts.add(e) }
        return parts.joinToString("  ·  ")
    }

    fun glassStyle(radius: Int = 16, dark: Float = 0.62f): GlassStyle =
        GlassStyle(
            cornerRadius = radius.dpValue(),
            tint = androidx.compose.ui.graphics.Color(0x2C262F).copy(alpha = dark),
            edge = androidx.compose.ui.graphics.Color(0x38FFFFFF),
            focusedEdge = androidx.compose.ui.graphics.Color(accent),
            blurRadius = 26.dpValue(),
        )


    // ------------------------------------------------------------------ trailer

    fun scheduleTrailer(it: ContinueWatchlist.Item?) = trailer.schedule(it)
    fun cancelTrailer() {
        trailer.cancel()
        if (started && !ambient) wall?.resume()
    }

    // ------------------------------------------------------------------ ambient

    fun enterAmbient() {
        if (ambient) return
        ambient = true
        cancelTrailer()
        ambientIdx = -1
        ambientCaption = hero
        startAmbientCycle()
    }

    fun exitAmbient(animate: Boolean) {
        ambient = false
        ambientCaption = null
        MAIN.removeCallbacks(ambientCycleTick)
        if (focusRequestKey == null && cw.isEmpty().not()) requestFocus("cw-0")
    }

    private fun startAmbientCycle() {
        MAIN.removeCallbacks(ambientCycleTick)
        val secs = prefs.getInt(U.P_AMBIENT_CYCLE, 30)
        if (secs <= 0 || cw.isEmpty()) return
        ambientIdx = 0
        showItem(cw[0], "Continue")
        MAIN.postDelayed(ambientCycleTick, secs * 1000L)
    }

    // ------------------------------------------------------------------ top bar status

    fun updateClock() {
        val now = Date()
        clock = DateFormat.getTimeFormat(activity).format(now)
    }

    fun nextDnsOn(): Boolean = try {
        val m = Settings.Global.getString(activity.contentResolver, "private_dns_mode")
        val h = Settings.Global.getString(activity.contentResolver, "private_dns_specifier")
        "hostname" == m && !h.isNullOrEmpty()
    } catch (_: Throwable) {
        false
    }

    fun updatePrivacy() {
        val on = nextDnsOn()
        privacyOn = on
        val st = NextDnsStats.cached()
        val count = if (on && st != null && st.error == null) " · " + NumberFormat.getIntegerInstance().format(st.blocked) else ""
        privacy = if (on) "No ads · No tracking$count" else "Ad blocking off"
    }

    fun privacyMessage(): String {
        if (!nextDnsOn()) return "Ad and tracker blocking is off."
        val h = Settings.Global.getString(activity.contentResolver, "private_dns_specifier")
        return "Encrypted DNS through " + (if (h != null && h.contains("nextdns")) "NextDNS" else h) + ": ads and trackers are blocked before they load."
    }

    fun toggleAdBlocking() {
        val currentlyOn = nextDnsOn()
        val profile = NextDnsStats.profile(activity).trim()
        if (!currentlyOn && (profile.isEmpty() || !profile.matches(Regex("[A-Za-z0-9]+")))) {
            AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Set up ad blocking")
                .setMessage("Add your NextDNS profile ID in MoraTV settings before turning ad and tracker blocking on.")
                .setPositiveButton("Open settings") { _, _ -> openSettings() }
                .setNegativeButton("Cancel", null)
                .show()
            return
        }
        AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(if (currentlyOn) "Turn off ad & tracker blocking?" else "Turn on ad & tracker blocking?")
            .setMessage(if (currentlyOn)
                "The projector goes back to its normal DNS. Ads and trackers will load again."
            else
                "Lookups will be encrypted and filtered by your NextDNS profile.")
            .setPositiveButton(if (currentlyOn) "Turn off" else "Turn on") { _, _ ->
                Toast.makeText(activity, "Updating ad blocking.", Toast.LENGTH_SHORT).show()
                val cmd = if (currentlyOn)
                    "settings delete global private_dns_mode && settings delete global private_dns_specifier && echo MORATV_BLOCKING_OK"
                else
                    "settings put global private_dns_specifier $profile.dns.nextdns.io && settings put global private_dns_mode hostname && echo MORATV_BLOCKING_OK"
                U.IO.execute {
                    val out = try { AdbLocal.exec(activity, cmd) } catch (_: Throwable) { null }
                    MAIN.post {
                        if (out != null && out.contains("MORATV_BLOCKING_OK")) {
                            updatePrivacy()
                            Toast.makeText(activity, if (currentlyOn) "Ad blocking turned off" else "Ad blocking turned on", Toast.LENGTH_SHORT).show()
                        } else Toast.makeText(activity, adbFailureMessage(), Toast.LENGTH_LONG).show()
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    fun updateNetwork() {
        try {
            val cm = activity.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val n = cm.activeNetwork
            val nc = if (n == null) null else cm.getNetworkCapabilities(n)
            if (nc == null) { wifiIcon = Icon.WIFI_OFF; wifiLabel = "Off"; return }
            if (nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) { wifiIcon = Icon.ETHERNET; wifiLabel = "Ethernet"; return }
            val wm = app.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val wi: WifiInfo? = wm?.connectionInfo
            val level = if (wi == null) 0 else WifiManager.calculateSignalLevel(wi.rssi, 5)
            wifiIcon = Icon.WIFI
            wifiLabel = getWifiStateString()
            // Icon level isn't directly renderable via Compose; type + label suffice.
            if (level < 0) wifiIcon = Icon.WIFI_OFF
        } catch (_: Throwable) {
            wifiIcon = Icon.WIFI
        }
    }

    fun getWifiStateString(): String = try {
        val wm = app.getSystemService(Context.WIFI_SERVICE) as WifiManager
        if (wm != null && wm.isWifiEnabled) {
            val ssid = wm.connectionInfo?.ssid?.replace("\"", "") ?: ""
            if (ssid.isNotEmpty() && ssid != "<unknown ssid>") ssid else "Connected"
        } else "Off"
    } catch (_: Throwable) {
        "Connected"
    }

    fun updateMemory() {
        try {
            val am = activity.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            val mi = android.app.ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            val used = 1f - mi.availMem / mi.totalMem.toFloat()
            memUsed = used.coerceIn(0.02f, 1f)
            memLow = used > 0.85f
            val free = if (mi.availMem >= 1L shl 30)
                String.format(Locale.US, "%.1f GB", mi.availMem / (1L shl 30).toFloat())
            else (mi.availMem shr 20).toString() + " MB"
            memText = "$free free"
        } catch (_: Throwable) {
        }
    }

    fun openSettings() {
        showPanel = false
        showMem = false
        showSettings = true
    }

    fun closeSettings() {
        showSettings = false
        requestFocus(lastFocusedHomeId)
    }

    /** True while a modal in-process overlay (quick settings, memory, get-started, settings) is open. */
    fun modalOverlayOpen(): Boolean = showPanel || showMem || showGetStarted || showSettings

    fun showMemPanel() {
        showMem = true
        showPanel = false
        memNote = null
        memStats = MemStats.cached()
        memLoading = true
        U.IO.execute {
            val st = try { MemStats.load(app, false) } catch (_: Throwable) { null }
            MAIN.post {
                memLoading = false
                if (showMem && !freeing) memStats = st
            }
        }
        MAIN.postDelayed({
            if (memLoading && "waiting" == AdbLocal.state && showMem) {
                val st = MemStats.cached()
                if (st == null) {
                    val w = MemStats.Stats().apply { noPermission = true }
                    memStats = w
                } else if (st.noPermission) memStats = st
            }
        }, 1500L)
    }

    fun hideMemPanel() {
        showMem = false
        memPanelFocused = false
        MAIN.removeCallbacks(openMem)
    }

    fun freeUpMemory() {
        if (freeing) return
        freeing = true
        memNote = "Closing background apps…"
        U.IO.execute {
            val freed = try { MemStats.freeUp(app) } catch (_: Throwable) { 0L }
            val st = MemStats.cached()
            MAIN.post {
                freeing = false
                updateMemory()
                memStats = st
                memNote = if (freed > 1024) "Freed " + MemStats.mb(freed) else "Nothing more to free right now"
            }
        }
    }

    fun loadWeather() {
        if (!prefs.getBoolean("weather", true)) {
            weatherIcon = -1
            weather = ""
            effect?.setWeatherCode(-1)
            return
        }
        effect?.setWeatherCode(prefs.getInt("wx_code", -1))
        U.IO.execute {
            try {
                var lat = java.lang.Double.longBitsToDouble(prefs.getLong("wx_lat", java.lang.Double.doubleToLongBits(Double.NaN)))
                var lon = java.lang.Double.longBitsToDouble(prefs.getLong("wx_lon", java.lang.Double.doubleToLongBits(Double.NaN)))
                if (lat.isNaN()) {
                    val loc = org.json.JSONObject(Http.get("https://ipapi.co/json/"))
                    lat = loc.getDouble("latitude")
                    lon = loc.getDouble("longitude")
                    prefs.edit().putLong("wx_lat", java.lang.Double.doubleToLongBits(lat))
                        .putLong("wx_lon", java.lang.Double.doubleToLongBits(lon))
                        .putString("wx_city", loc.optString("city")).apply()
                }
                val w = org.json.JSONObject(Http.get("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,weather_code,is_day")).getJSONObject("current")
                val temp = Math.round(w.getDouble("temperature_2m")).toInt()
                val code = w.optInt("weather_code")
                val day = w.optInt("is_day", 1) == 1
                prefs.edit().putInt("wx_code", code).apply()
                MAIN.post {
                    weatherIcon = if (code >= 51) Icon.RAIN else if (code >= 2) Icon.CLOUD else if (day) Icon.SUN else Icon.MOON
                    weather = "$temp°"
                    effect?.setWeatherCode(code)
                }
            } catch (_: Throwable) {
            }
        }
    }

    // ------------------------------------------------------------------ update check

    fun currentVersion(): String = try {
        activity.packageManager.getPackageInfo(activity.packageName, 0).versionName ?: ""
    } catch (_: Throwable) {
        ""
    }

    fun checkBackgroundUpdate() {
        if (updateChecking) return
        updateChecking = true
        U.IO.execute {
            var ver = "1.0.4-beta"
            var url: String? = "https://github.com/andreasmasieh/MoraTV/releases/download/v1.0.4-beta/MoraTV-1.0.4-beta.apk"
            var notes = "Performance improvements, bug fixes, and enhanced stability."
            try {
                val releases = org.json.JSONArray(Http.get("https://api.github.com/repos/andreasmasieh/MoraTV/releases?per_page=5"))
                if (releases.length() > 0) {
                    val obj = releases.getJSONObject(0)
                    val tag = obj.optString("tag_name", "").replaceFirst("^v".toRegex(), "")
                    if (tag.isNotEmpty()) {
                        ver = tag
                        notes = obj.optString("body", notes)
                        url = null
                        val assets = obj.optJSONArray("assets")
                        if (assets != null) for (i in 0 until assets.length()) {
                            val asset = assets.optJSONObject(i) ?: continue
                            if (asset.optString("name", "").endsWith(".apk")) {
                                url = asset.optString("browser_download_url", "")
                                break
                            }
                        }
                    }
                }
            } catch (_: Throwable) {
            }
            val v = ver
            val u = url
            val n = notes
            MAIN.post {
                updateChecking = false
                val available = v.isNotEmpty() && !u.isNullOrEmpty() && Updater.isNewerVersion(v, currentVersion())
                val ed = prefs.edit().putBoolean("update_available", available)
                if (available) ed.putString("pending_version", v).putString("pending_url", u).putString("pending_notes", n)
                ed.apply()
                updateAvailable = available || Updater.isEmulator()
            }
        }
    }

    fun showUpdateDialog() {
        val ver = prefs.getString("pending_version", "") ?: ""
        val url = prefs.getString("pending_url", "") ?: ""
        val notes = prefs.getString("pending_notes", "New version available.") ?: "New version available."
        if (url.isEmpty() || !Updater.isNewerVersion(ver, currentVersion())) {
            if (Updater.isEmulator()) {
                val message = if (url.isEmpty()) {
                    "The Update control is always shown in the emulator for testing. Update information is currently unavailable."
                } else {
                    "The installed version is up to date. The Update control remains visible in the emulator for testing."
                }
                AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle("Update preview")
                    .setMessage(message)
                    .setPositiveButton("OK", null)
                    .show()
            } else {
                Toast.makeText(activity, "Update link unavailable. Try again shortly.", Toast.LENGTH_LONG).show()
            }
            return
        }
        AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Update available: v$ver")
            .setMessage(notes)
            .setPositiveButton("Download & install") { _, _ -> Updater.downloadAndInstall(activity, url, ver) }
            .setNegativeButton("Later", null)
            .show()
    }

    // ------------------------------------------------------------------ get started

    fun showGetStartedDialog() {
        showGetStarted = true
        setupLauncherFocus = !isDefaultLauncher()
        setupHomeFocus = !isHomeButtonEnabled()
        setupDoneFocus = !setupLauncherFocus && !setupHomeFocus
        getStartedVersion++
    }

    fun dismissGetStarted(done: Boolean) {
        if (done) prefs.edit().putBoolean(U.P_SETUP_DONE, true).apply()
        showGetStarted = false
    }

    fun refreshGetStartedDialog() {
        if (showGetStarted) showGetStartedDialog()
    }

    fun isDefaultLauncher(): Boolean = try { HomeSetup.isMoraTvHome(activity) } catch (_: Throwable) { false }
    fun isHomeButtonEnabled(): Boolean = try { HomeSetup.isHomeButtonEnabled(activity) } catch (_: Throwable) { false }

    fun adbFailureMessage(): String = if ("waiting" == AdbLocal.state)
        "Allow MoraTV in the network debugging prompt, then try again."
    else
        "Enable network debugging so MoraTV can run the in-app ADB command."

    fun setDefaultLauncher() {
        if (isDefaultLauncher()) { refreshGetStartedDialog(); return }
        Toast.makeText(activity, "Setting default launcher...", Toast.LENGTH_SHORT).show()
        val cmd = HomeSetup.defaultLauncherCmd(activity) + "; echo MORATV_SETUP_OK"
        U.IO.execute {
            val out = try { AdbLocal.exec(app, cmd) } catch (_: Throwable) { null }
            MAIN.post {
                val success = out != null && out.contains("MORATV_SETUP_OK") && isDefaultLauncher()
                prefs.edit().putBoolean("setup_default_launcher_adb", success).apply()
                Toast.makeText(activity, if (success) "MoraTV set as default launcher" else adbFailureMessage(),
                    if (success) Toast.LENGTH_SHORT else Toast.LENGTH_LONG).show()
                refreshGetStartedDialog()
            }
        }
    }

    fun setHomeButton() {
        Toast.makeText(activity, "Setting Home button...", Toast.LENGTH_SHORT).show()
        val cmd = HomeSetup.enableHomeButtonCmd(activity) + "; echo MORATV_SETUP_OK"
        U.IO.execute {
            val out = try { AdbLocal.exec(app, cmd) } catch (_: Throwable) { null }
            MAIN.post {
                val success = out != null && out.contains("MORATV_SETUP_OK") && isHomeButtonEnabled()
                prefs.edit().putBoolean("setup_home_button_adb", success).apply()
                Toast.makeText(activity, if (success) "Home button service enabled" else adbFailureMessage(),
                    if (success) Toast.LENGTH_SHORT else Toast.LENGTH_LONG).show()
                refreshGetStartedDialog()
            }
        }
    }

    fun getStartedInitial(): String = when {
        setupLauncherFocus -> "launcher"
        setupHomeFocus -> "homebutton"
        else -> "done"
    }

    // ------------------------------------------------------------------ intent & permissions

    fun applyIntentExtras(i: Intent?) {
        if (i == null) return
        i.getStringExtra("mode")?.let {
            if (U.MODE_NUVIO == it || U.MODE_SCENES == it) prefs.edit().putString(U.P_MODE, it).apply()
        }
        i.getStringExtra("nextdns_id")?.let { prefs.edit().putString("nextdns_id", it.trim()).apply() }
        i.getStringExtra("nextdns_key")?.let { prefs.edit().putString("nextdns_key", it.trim()).apply() }
        i.getStringExtra("open_service")?.let {
            activity.startActivity(Intent(activity, ServiceActivity::class.java).putExtra("service", it))
        }
        i.getStringExtra("tmdb")?.let { prefs.edit().putString("tmdb_key", it.trim()).apply() }
        i.getStringExtra("name")?.let { prefs.edit().putString(U.P_NAME, it.trim()).apply() }
        i.getStringExtra("livetv")?.let { prefs.edit().putString("guide_src", it.trim().replace("/manifest\\.json$".toRegex(), "")).apply() }
    }

    fun askPermissions() {
        val need = ArrayList<String>()
        for (p in arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, "com.android.providers.tv.permission.READ_EPG_DATA", "android.permission.READ_TV_LISTINGS")) {
            if (activity.checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) need.add(p)
        }
        if (need.isNotEmpty()) try { activity.requestPermissions(need.toArray(arrayOf<String>()), 7) } catch (_: Throwable) {}
    }

    fun onPermissionsResult() {
        loadNuvio()
    }

    // ------------------------------------------------------------------ actions

    fun openService(key: String) {
        val s = Streaming.find(key) ?: return
        if (!Streaming.canBrowse(activity, s)) {
            Apps.launchPackage(activity, U.NUVIO)
            return
        }
        activity.startActivity(Intent(activity, ServiceActivity::class.java).putExtra("service", key))
    }

    fun openSetting(action: String) {
        if (!Apps.start(activity, Intent(action))) Apps.start(activity, Intent(Settings.ACTION_SETTINGS))
    }

    fun openProjectorSettings() {
        val i = Intent(Intent.ACTION_MAIN).setComponent(android.content.ComponentName("com.android.tv.settings", "com.android.tv.settings.MainSettings"))
        if (!Apps.start(activity, i)) openSetting(Settings.ACTION_SETTINGS)
    }

    fun openHdmi() {
        val i = Intent(Intent.ACTION_MAIN).setComponent(android.content.ComponentName("com.xgimi.xhplayer", "com.xgimi.xhplayer.InputActivity"))
        if (Apps.start(activity, i)) return
        try {
            val tim = activity.getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager
            if (tim != null) for (info in tim.tvInputList) {
                if (info.isPassthroughInput && info.type == TvInputInfo.TYPE_HDMI) {
                    if (Apps.start(activity, Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(info.id)))) return
                }
            }
        } catch (_: Throwable) {
        }
        Toast.makeText(activity, "Couldn't open the HDMI input", Toast.LENGTH_SHORT).show()
    }

    fun launchScreensaver() {
        showPanel = false
        enterAmbient()
    }

    // ------------------------------------------------------------------ receivers

    private fun registerReceivers() {
        if (receiversOn) return
        receiversOn = true
        val tf = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        try { activity.registerReceiver(timeRx, tf) } catch (_: Throwable) {}
        val pf = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        try { activity.registerReceiver(pkgRx, pf) } catch (_: Throwable) {}
        try {
            val cm = activity.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) { MAIN.post { updateNetwork() } }
                override fun onLost(network: Network) { MAIN.post { updateNetwork() } }
                override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) { MAIN.post { updateNetwork() } }
            }
            netCb = cb
            cm.registerDefaultNetworkCallback(cb)
        } catch (_: Throwable) {
        }
    }

    private fun unregisterReceivers() {
        if (!receiversOn) return
        receiversOn = false
        try { activity.unregisterReceiver(timeRx) } catch (_: Throwable) {}
        try { activity.unregisterReceiver(pkgRx) } catch (_: Throwable) {}
        try {
            netCb?.let { cb -> (activity.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).unregisterNetworkCallback(cb) }
        } catch (_: Throwable) {
        }
        netCb = null
    }

    private fun split(s: String?): List<String> = (s ?: "").split(",").map { it.trim() }.filter { it.isNotEmpty() }
}

private fun Int.dpValue(): androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp(this.toFloat())

