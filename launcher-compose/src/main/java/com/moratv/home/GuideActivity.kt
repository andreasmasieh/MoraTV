 @file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.moratv.home

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class GuideActivity : ComponentActivity() {
    companion object {
        internal const val RAW = "https://raw.githubusercontent.com/jyotiprakash101/nuvio-livetv/data/"
        const val P_SRC = "guide_src"
        const val P_FAV = "guide_fav"
        const val P_LAST = "guide_last"
        const val P_CAT = "guide_cat"
        const val P_LANG = "guide_lang"
        const val P_CC = "guide_cc"
        const val P_SRC_F = "guide_srcf"

        private val LANGS = linkedMapOf(
            "all" to "All languages", "eng" to "English", "hin" to "Hindi", "tam" to "Tamil", "tel" to "Telugu",
            "mal" to "Malayalam", "mar" to "Marathi", "ben" to "Bengali", "kan" to "Kannada",
            "spa" to "Spanish", "fra" to "French", "deu" to "German", "ara" to "Arabic",
            "por" to "Portuguese", "ita" to "Italian", "jpn" to "Japanese", "kor" to "Korean"
        )
        private val SOURCES = linkedMapOf(
            "working" to "✓ Working", "all" to "All sources", "local" to "Local", "iptv" to "IPTV.org",
            "samsung" to "Samsung TV Plus", "pluto" to "Pluto TV", "plex" to "Plex"
        )

        fun src(c: Context): String = U.prefs(c).getString(P_SRC, "") ?: ""
    }

    data class Prog(val t: String, val s: Long, val e: Long, val cat: String? = null, val desc: String? = null)
    data class Ch(
        val cc: String, val id: String, val name: String, val logo: String?,
        val cats: List<String>, val langs: List<String>, val srcs: List<String>,
        val streams: JSONArray?, val guide: Boolean, val works: Boolean,
        var progs: List<Prog> = emptyList(), var full: Boolean = false, var num: Int = 0
    ) { fun key() = "$cc/$id" }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        V.loadTheme(this)
        val initialCountry = (U.prefs(this).getString(P_CC, "in") ?: "in").lowercase(Locale.ROOT)
        val initialCh = intent?.getStringExtra("ch")
        val initialCc = intent?.getStringExtra("cc")?.lowercase(Locale.ROOT)
        val pending = when {
            !initialCh.isNullOrEmpty() && !initialCc.isNullOrEmpty() -> "$initialCc/$initialCh"
            !initialCh.isNullOrEmpty() -> "$initialCountry/$initialCh"
            else -> U.prefs(this).getString(P_LAST, null)
        }
        setContent {
            val accent = Color(V.accent())
            var country by remember { mutableStateOf(initialCc ?: initialCountry) }
            var cat by remember { mutableStateOf(U.prefs(this).getString(P_CAT + "_$country", "news") ?: "news") }
            var lang by remember { mutableStateOf(U.prefs(this).getString(P_LANG + "_$country", if (country == "in") "hin" else "all") ?: "all") }
            var srcF by remember { mutableStateOf(U.prefs(this).getString(P_SRC_F, "working") ?: "working") }
            var all by remember { mutableStateOf<List<Ch>>(emptyList()) }
            var countries by remember { mutableStateOf<Map<String, Array<String>>>(emptyMap()) }
            var catNames by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
            var favs by remember { mutableStateOf(U.prefs(this).getStringSet(P_FAV, emptySet())?.toSet() ?: emptySet()) }
            var loading by remember { mutableStateOf(true) }
            var selected by remember { mutableStateOf(0) }
            var playing by remember { mutableStateOf<Ch?>(null) }
            var preview by remember { mutableStateOf<Ch?>(null) }
            var menuFor by remember { mutableStateOf<Ch?>(null) }
            var pendingKey by remember { mutableStateOf(pending) }
            val listState = rememberLazyListState()
            val focusRequester = remember { FocusRequester() }

            fun savePrefs() {
                U.prefs(this).edit()
                    .putString(P_CC, country)
                    .putString(P_CAT + "_$country", cat)
                    .putString(P_LANG + "_$country", lang)
                    .putString(P_SRC_F, srcF)
                    .apply()
            }

            LaunchedEffect(country) {
                loading = true
                val pair = withContext(Dispatchers.IO) { loadCountry(country) }
                all = pair.first
                if (countries.isEmpty()) countries = withContext(Dispatchers.IO) { loadCountries() }
                if (catNames.isEmpty()) catNames = withContext(Dispatchers.IO) { loadCategoryNames() }
                loading = false
                // reset filters to saved for country
                cat = U.prefs(this@GuideActivity).getString(P_CAT + "_$country", "news") ?: "news"
                lang = U.prefs(this@GuideActivity).getString(P_LANG + "_$country", if (country == "in") "hin" else "all") ?: "all"
            }

            val rows = remember(all, cat, lang, srcF, favs) {
                filterRows(all, cat, lang, srcF, favs)
            }

            LaunchedEffect(rows, pendingKey) {
                if (rows.isEmpty()) return@LaunchedEffect
                val pk = pendingKey
                val idx = if (pk != null) rows.indexOfFirst { it.key() == pk } else -1
                selected = if (idx >= 0) idx else selected.coerceIn(0, rows.lastIndex)
                pendingKey = null
                if (idx >= 0) listState.scrollToItem(idx.coerceAtLeast(0))
            }

            LaunchedEffect(selected, rows) {
                if (selected in rows.indices) U.prefs(this@GuideActivity).edit().putString(P_LAST, rows[selected].key()).apply()
            }

            val selectedCh = rows.getOrNull(selected)
            LaunchedEffect(selectedCh?.key()) {
                val ch = selectedCh ?: return@LaunchedEffect
                if (ch.guide && !ch.full) {
                    val progs = withContext(Dispatchers.IO) { loadFull(ch) }
                    if (progs.isNotEmpty()) {
                        all = all.map { if (it.key() == ch.key()) it.copy(progs = progs, full = true) else it }
                    } else {
                        all = all.map { if (it.key() == ch.key()) it.copy(full = true) else it }
                    }
                }
            }

            // Horizon-style live preview: tune shortly after focus settles (and only while not fullscreen).
            LaunchedEffect(selectedCh?.key(), playing) {
                val ch = selectedCh ?: return@LaunchedEffect
                if (playing != null) return@LaunchedEffect
                delay(900)
                if (playing == null) preview = ch
            }


            BackHandler(enabled = menuFor != null || playing != null) {
                when {
                    menuFor != null -> menuFor = null
                    playing != null -> { playing = null; preview = selectedCh }
                }
            }

            Box(Modifier.fillMaxSize().background(Color(0xFF07080B))) {
                    // Ambient / video area
                    if (playing != null) {
                        val ch = playing!!
                        AndroidView(
                            factory = { ctx ->
                                FrameLayout(ctx).apply {
                                    setBackgroundColor(android.graphics.Color.BLACK)
                                    val vv = VideoView(ctx)
                                    addView(vv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                                    tag = vv
                                    playChannel(this@GuideActivity, vv, ch, 0) { msg -> Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show() }
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Column(Modifier.fillMaxSize().padding(horizontal = 44.dp, vertical = 24.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Live TV Guide", color = Color(0xFFF4F5F7), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                            Spacer(Modifier.weight(1f))
                            Text(clockText(), color = Color(0xCCF4F5F7), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(Modifier.height(10.dp))

                        // Filters
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item { FilterChip("Country: ${country.uppercase(Locale.ROOT)}", accent) { country = nextCountry(country, countries); savePrefs() } }
                            item { FilterChip("Category: ${catNames[cat] ?: catLabel(cat)}", accent) { cat = nextCat(cat, all, favs); savePrefs() } }
                            item { FilterChip("Language: ${LANGS[lang] ?: lang}", accent) { lang = nextLang(lang); savePrefs() } }
                            item { FilterChip("Source: ${SOURCES[srcF] ?: srcF}", accent) { srcF = nextSource(srcF); savePrefs() } }
                            item { Text("${rows.size} channels", color = Color(0x99FFFFFF), fontSize = 11.sp, modifier = Modifier.padding(top = 10.dp, start = 8.dp)) }
                        }

                        Spacer(Modifier.height(12.dp))

                        Row(Modifier.fillMaxSize()) {
                            // Channel list
                            Column(Modifier.weight(0.58f).fillMaxHeight()) {
                                if (loading) {
                                    Text("Loading channels…", color = Color(0xCCFFFFFF), fontSize = 14.sp)
                                } else if (rows.isEmpty()) {
                                    Text("No channels for this filter.", color = Color(0xCCFFFFFF), fontSize = 14.sp)
                                } else {
                                    LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        itemsIndexed(rows, key = { _, c -> c.key() }) { index, ch ->
                                            val focused = index == selected
                                            val now = curNow(ch)
                                            val next = nextProg(ch, now)
                                            val fr = if (index == selected) focusRequester else null
                                            ChannelRow(
                                                ch = ch, now = now, next = next,
                                                focused = focused, accent = accent, fav = favs.contains(ch.key()),
                                                focusRequester = fr,
                                                onFocus = { selected = index },
                                                onClick = { selected = index; playing = ch; U.prefs(this@GuideActivity).edit().putString(P_LAST, ch.key()).apply() },
                                                onLongClick = { menuFor = ch }
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.width(16.dp))

                            // Info + live preview panel
                            Column(Modifier.weight(0.42f).fillMaxHeight()) {
                                Box(Modifier.fillMaxWidth().height(210.dp).clip(RoundedCornerShape(14.dp)).background(Color.Black).border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(14.dp))) {
                                    val previewCh = if (playing == null) (preview ?: selectedCh) else null
                                    if (previewCh != null) {
                                        AndroidView(
                                            factory = { ctx ->
                                                FrameLayout(ctx).apply {
                                                    setBackgroundColor(android.graphics.Color.BLACK)
                                                    val vv = VideoView(ctx)
                                                    addView(vv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                                                    tag = vv
                                                }
                                            },
                                            update = { container ->
                                                val vv = container.tag as? VideoView ?: return@AndroidView
                                                val key = previewCh.key()
                                                if (vv.tag != key) {
                                                    vv.tag = key
                                                    playChannel(this@GuideActivity, vv, previewCh, 0) { /* silent preview */ }
                                                }
                                            },
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    Box(Modifier.fillMaxSize().background(Color(0x22000000)))
                                    Text(
                                        if (playing == null) "Live preview" else "Playing fullscreen",
                                        color = Color(0xDDFFFFFF), fontSize = 10.sp,
                                        modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
                                    )
                                }
                                Spacer(Modifier.height(10.dp))
                                Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(16.dp)).background(Color(0xFF1B1E28).copy(alpha=0.92f)).border(1.dp, Color(0x2EFFFFFF), RoundedCornerShape(16.dp))) {
                                    val ch = selectedCh
                                    Column(Modifier.fillMaxSize().padding(14.dp)) {
                                        if (ch == null) {
                                            Text("Select a channel", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                        } else {
                                            val now = curNow(ch)
                                            Text(ch.name, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                            Spacer(Modifier.height(6.dp))
                                            Text("${ch.num}  •  ${ch.cc.uppercase(Locale.ROOT)}" + if (favs.contains(ch.key())) "  ★" else "", color = Color(0xB3FFFFFF), fontSize = 11.sp)
                                            Spacer(Modifier.height(10.dp))
                                            if (now != null) {
                                                Text("Now: ${now.t}", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                Text("${fmtTime(now.s)} - ${fmtTime(now.e)}" + (now.cat?.let { "  •  $it" } ?: ""), color = Color(0xCCFFFFFF), fontSize = 11.sp)
                                                if (!now.desc.isNullOrBlank()) {
                                                    Spacer(Modifier.height(8.dp))
                                                    Text(now.desc, color = Color(0xD8FFFFFF), fontSize = 11.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                                                }
                                                val nx = nextProg(ch, now)
                                                if (nx != null) {
                                                    Spacer(Modifier.height(10.dp))
                                                    Text("Next: ${fmtTime(nx.s)}  ${nx.t}", color = Color(0xAAFFFFFF), fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                }
                                            } else {
                                                Text(if (ch.guide) "No listing for this time" else "No TV guide for this channel", color = Color(0xCCFFFFFF), fontSize = 12.sp)
                                            }
                                            Spacer(Modifier.weight(1f))
                                            Text("OK: play fullscreen   Long press/Menu: options   Back: exit", color = Color(0x88FFFFFF), fontSize = 10.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Context menu
                    val mCh = menuFor
                    if (mCh != null) {
                        Box(Modifier.fillMaxSize().background(Color(0x88000000)).clickable { menuFor = null }, contentAlignment = Alignment.Center) {
                            Box(Modifier.width(320.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF1B1E28).copy(alpha=0.96f)).border(1.dp, Color(0x2EFFFFFF), RoundedCornerShape(16.dp))) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(mCh.name, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                    val isFav = favs.contains(mCh.key())
                                    MenuRow("${if (isFav) "★ Remove" else "☆ Add"} favourite", accent) {
                                        val next = favs.toMutableSet().also { if (isFav) it.remove(mCh.key()) else it.add(mCh.key()) }
                                        favs = next
                                        U.prefs(this@GuideActivity).edit().putStringSet(P_FAV, next).apply()
                                        menuFor = null
                                    }
                                    MenuRow("Watch full screen", accent) { playing = mCh; menuFor = null }
                                    MenuRow("Open in Nuvio", accent) { openInNuvio(this@GuideActivity, mCh); menuFor = null }
                                    MenuRow(if (mCh.streams != null && mCh.streams!!.length() > 1) "Try another link (${mCh.streams!!.length()})" else "Play", accent) {
                                        playing = mCh; menuFor = null
                                    }
                                    MenuRow("Close", Color(0xCCFFFFFF)) { menuFor = null }
                                }
                            }
                        }
                    }
                }

            LaunchedEffect(Unit) {
                try { focusRequester.requestFocus() } catch (_: Throwable) {}
            }
        }
    }
}

@Composable
private fun FilterChip(label: String, accent: Color, onClick: () -> Unit) {
    Box(Modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).background(Color(0x22FFFFFF)).border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp)).clickable(onClick = onClick).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
        Text(label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun ChannelRow(
    ch: GuideActivity.Ch,
    now: GuideActivity.Prog?,
    next: GuideActivity.Prog?,
    focused: Boolean,
    accent: Color,
    fav: Boolean,
    focusRequester: FocusRequester?,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val bg = if (focused) accent.copy(alpha = 0.22f) else Color(0x14FFFFFF)
    val border = if (focused) accent else Color(0x22FFFFFF)
    val shape = RoundedCornerShape(10.dp)
    val mod = Modifier
        .fillMaxWidth()
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .onFocusChanged { if (it.isFocused) onFocus() }
        .onPreviewKeyEvent { e ->
            val native = e.nativeKeyEvent
            if (native.action == android.view.KeyEvent.ACTION_DOWN &&
                (native.keyCode == android.view.KeyEvent.KEYCODE_MENU || native.keyCode == android.view.KeyEvent.KEYCODE_INFO ||
                 ((native.keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER || native.keyCode == android.view.KeyEvent.KEYCODE_ENTER) && native.isLongPress))
            ) { onLongClick(); true } else false
        }
        .combinedClickableCompat(onClick = onClick, onLongClick = onLongClick)
        .clip(shape).background(bg).border(if (focused) 2.dp else 1.dp, border, shape)

    Box(modifier = mod) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${ch.num}", color = if (focused) accent else Color(0x88FFFFFF), fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(34.dp))
            Column(Modifier.weight(0.34f)) {
                Text((if (fav) "★ " else "") + ch.name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(ch.srcs.joinToString("·").ifEmpty { if (ch.works) "working" else "" }, color = Color(0x88FFFFFF), fontSize = 9.sp, maxLines = 1)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(0.66f)) {
                if (now != null) {
                    Text(now.t, color = Color(0xF2FFFFFF), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val meta = buildString {
                        append(fmtTime(now.s)); append(" - "); append(fmtTime(now.e))
                        val n = next
                        if (n != null) { append("   Next: "); append(n.t) }
                    }
                    Text(meta, color = Color(0x99FFFFFF), fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                } else {
                    Text(if (ch.guide) "No listing for this time" else "No TV guide", color = Color(0x99FFFFFF), fontSize = 11.sp, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun MenuRow(label: String, color: Color, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 10.dp)) {
        Text(label, color = color, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

private fun Modifier.combinedClickableCompat(onClick: () -> Unit, onLongClick: () -> Unit): Modifier =
    combinedClickable(onClick = onClick, onLongClick = onLongClick)

private fun clockText(): String = SimpleDateFormat("H:mm", Locale.getDefault()).format(Date())
private fun fmtTime(ts: Long): String = SimpleDateFormat("H:mm", Locale.getDefault()).format(Date(ts * 1000))

private fun curNow(ch: GuideActivity.Ch): GuideActivity.Prog? {
    val t = System.currentTimeMillis() / 1000
    return ch.progs.firstOrNull { it.s <= t && it.e > t }
}
private fun nextProg(ch: GuideActivity.Ch, now: GuideActivity.Prog?): GuideActivity.Prog? {
    val t = now?.e ?: (System.currentTimeMillis() / 1000)
    return ch.progs.firstOrNull { it.s >= t }
}

private fun catLabel(k: String): String = when (k) {
    "all" -> "All categories"; "fav" -> "★ Favourites"; else -> k.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
}

private fun filterRows(all: List<GuideActivity.Ch>, cat: String, lang: String, srcF: String, favs: Set<String>): List<GuideActivity.Ch> {
    fun matchCat(c: GuideActivity.Ch) = when (cat) { "all" -> true; "fav" -> favs.contains(c.key()); else -> c.cats.contains(cat) }
    fun matchLang(c: GuideActivity.Ch) = lang == "all" || c.langs.contains(lang)
    fun matchSrc(c: GuideActivity.Ch) = when (srcF) { "all" -> true; "working" -> c.works; else -> c.srcs.contains(srcF) }
    var out = all.filter { matchCat(it) && matchLang(it) && matchSrc(it) }
    if (out.isEmpty() && all.isNotEmpty() && cat != "fav") {
        out = all.filter { matchCat(it) && matchLang(it) } // widen source
        if (out.isEmpty()) out = all.filter { matchCat(it) } // widen lang
        if (out.isEmpty()) out = all // widen cat
    }
    return out.mapIndexed { i, c -> c.copy(num = i + 1) }
}

private fun nextCat(current: String, all: List<GuideActivity.Ch>, favs: Set<String>): String {
    val cats = linkedSetOf("news", "fav", "all")
    for (c in all) for (k in c.cats) cats.add(k)
    val list = cats.toList()
    val i = list.indexOf(current).let { if (it < 0) 0 else it }
    return list[(i + 1) % list.size]
}
private fun nextLang(current: String): String {
    val list = listOf("all","eng","hin","tam","tel","mal","mar","ben","kan","spa","fra","deu","ara","por","ita","jpn","kor")
    val i = list.indexOf(current).let { if (it < 0) 0 else it }
    return list[(i + 1) % list.size]
}
private fun nextSource(current: String): String {
    val list = listOf("working","all","local","iptv","samsung","pluto","plex")
    val i = list.indexOf(current).let { if (it < 0) 0 else it }
    return list[(i + 1) % list.size]
}
private fun nextCountry(current: String, countries: Map<String, Array<String>>): String {
    val list = if (countries.isNotEmpty()) countries.keys.toList() else listOf("in","us","uk","ca","au")
    val i = list.indexOf(current).let { if (it < 0) 0 else it }
    return list[(i + 1) % list.size]
}

private fun loadCountry(cc: String): Pair<List<GuideActivity.Ch>, Map<String, String>> {
    return try {
        val cJson = Http.get("${GuideActivity.RAW}c/$cc.json")
        val nJson = try { Http.get("${GuideActivity.RAW}now/$cc.json") } catch (_: Throwable) { null }
        val now = if (nJson != null) JSONObject(nJson).optJSONObject("p") else null
        val arr = JSONArray(cJson)
        val out = ArrayList<GuideActivity.Ch>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optInt("x") == 1) continue
            val cats = mutableListOf<String>(); val ca = o.optJSONArray("c"); if (ca != null) for (k in 0 until ca.length()) cats.add(ca.optString(k))
            val langs = mutableListOf<String>(); val la = o.optJSONArray("la"); if (la != null) for (k in 0 until la.length()) langs.add(la.optString(k))
            val srcs = mutableListOf<String>(); val sa = o.optJSONArray("o"); if (sa != null) for (k in 0 until sa.length()) srcs.add(sa.optString(k)) else srcs.add("iptv")
            val id = o.optString("id")
            val progs = parseProgs(now?.optJSONArray(id))
            out.add(GuideActivity.Ch(
                cc = cc, id = id, name = cleanName(o.optString("n")), logo = o.optString("l", null),
                cats = cats, langs = langs, srcs = srcs, streams = o.optJSONArray("s"),
                guide = o.optInt("g") == 1, works = o.optInt("v") == 1, progs = progs
            ))
        }
        out.sortWith(compareByDescending<GuideActivity.Ch> { it.works }.thenByDescending { it.guide }.thenBy { it.name.lowercase(Locale.ROOT) })
        out.forEachIndexed { idx, c -> c.num = idx + 1 }
        Pair(out, emptyMap())
    } catch (_: Throwable) {
        Pair(emptyList(), emptyMap())
    }
}

private fun loadCountries(): Map<String, Array<String>> {
    return try {
        val o = JSONObject(Http.get("${GuideActivity.RAW}countries.json"))
        val keys = mutableListOf<String>(); val it = o.keys(); while (it.hasNext()) keys.add(it.next())
        keys.sortByDescending { o.optJSONObject(it)?.optInt("channels") ?: 0 }
        val out = LinkedHashMap<String, Array<String>>()
        for (k in keys) {
            val c = o.optJSONObject(k) ?: continue
            out[k] = arrayOf(c.optString("flag"), c.optString("name"), c.optInt("channels").toString(), c.optInt("guide").toString())
        }
        out
    } catch (_: Throwable) { emptyMap() }
}

private fun loadCategoryNames(): Map<String, String> {
    return try {
        val o = JSONObject(Http.get("${GuideActivity.RAW}categories.json"))
        val out = HashMap<String, String>()
        val it = o.keys(); while (it.hasNext()) { val k = it.next(); out[k] = o.optString(k) }
        out
    } catch (_: Throwable) { emptyMap() }
}

private fun loadFull(ch: GuideActivity.Ch): List<GuideActivity.Prog> {
    return try {
        val url = "${GuideActivity.RAW}g/${ch.cc}/${enc(ch.id)}.json"
        parseProgs(JSONArray(Http.get(url)))
    } catch (_: Throwable) { emptyList() }
}

private fun parseProgs(a: JSONArray?): List<GuideActivity.Prog> {
    if (a == null) return emptyList()
    val out = ArrayList<GuideActivity.Prog>(a.length())
    for (i in 0 until a.length()) {
        val o = a.optJSONObject(i) ?: continue
        out.add(GuideActivity.Prog(
            t = o.optString("t"),
            s = o.optLong("s"),
            e = o.optLong("e"),
            cat = o.optJSONArray("c")?.optString(0),
            desc = o.optString("d").takeIf { it.isNotEmpty() }
        ))
    }
    return out
}

private fun cleanName(n: String): String = n.replace(Regex("\\s*(\\((\\d{3,4}p|geo-?blocked|not 24/7)[^)]*\\)|\\[(geo-?blocked|not 24/7)[^\\]]*\\])"), "").trim()
private fun enc(s: String): String = try { URLEncoder.encode(s, "UTF-8").replace("+", "%20") } catch (_: Exception) { s }

private fun openInNuvio(ctx: Context, c: GuideActivity.Ch) {
    try {
        val i = Intent(Intent.ACTION_VIEW, Uri.parse("nuvio://meta?type=tv&id=" + Uri.encode("nltv:${c.cc}:${c.id}", ":.")))
        i.setPackage(U.NUVIO)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
    } catch (_: Exception) {
        Toast.makeText(ctx, "Nuvio isn't installed", Toast.LENGTH_SHORT).show()
    }
}

private fun playChannel(act: GuideActivity, video: VideoView, c: GuideActivity.Ch, idx: Int, onError: (String) -> Unit) {
    val streams = c.streams
    if (streams == null || idx >= streams.length()) { onError("No working stream"); return }
    val s = streams.optJSONObject(idx) ?: run { playChannel(act, video, c, idx + 1, onError); return }
    val headers = HashMap<String, String>()
    if (s.has("a")) headers["User-Agent"] = s.optString("a")
    if (s.has("r")) headers["Referer"] = s.optString("r")
    val url = s.optString("u")
    try {
        video.setOnErrorListener { _, _, _ -> playChannel(act, video, c, idx + 1, onError); true }
        video.setOnPreparedListener { it.isLooping = false; it.start() }
        video.setVideoURI(Uri.parse(url), headers)
    } catch (_: Exception) {
        playChannel(act, video, c, idx + 1, onError)
    }
}
