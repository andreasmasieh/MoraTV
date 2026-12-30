package com.moratv.home

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.moratv.glass.GlassBackdrop
import com.moratv.glass.GlassStyle
import com.moratv.glass.GlassSurface
import com.moratv.glass.rememberGlassBackdrop
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class GuideActivity : ComponentActivity() {
    companion object {
        const val P_SRC = "guide_src"
        const val P_FAV = "guide_fav"
        const val P_LAST = "guide_last"
        const val P_CAT = "guide_cat"
        const val P_LANG = "guide_lang"
        const val P_CC = "guide_cc"
        const val P_SRC_F = "guide_srcf"
        internal const val RAW = "https://raw.githubusercontent.com/jyotiprakash101/nuvio-livetv/data/"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        U.init(this); V.init(this)
        val initial = intent?.getStringExtra("channel")
        setContent { GuideScreen(initial = initial, onBack = { finish() }) }
    }
}

private data class GProg(val s: Long, val e: Long, val t: String)
private data class GCh(
    val key: String, val id: String, val name: String, val logo: String?,
    val cats: List<String>, val langs: List<String>, val streams: JSONArray?,
    val srcs: List<String>, val works: Boolean, val guide: Boolean,
    val progs: List<GProg>
)

@Composable
private fun GuideScreen(initial: String?, onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { U.prefs(context) }
    val backdrop = rememberGlassBackdrop()
    var country by remember { mutableStateOf(prefs.getString(GuideActivity.P_CC, "us") ?: "us") }
    var cat by remember { mutableStateOf(prefs.getString(GuideActivity.P_CAT, "news") ?: "news") }
    var srcF by remember { mutableStateOf(prefs.getString(GuideActivity.P_SRC_F, "working") ?: "working") }
    var loading by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf("Loading channels…") }
    var all by remember { mutableStateOf(listOf<GCh>()) }
    var rows by remember { mutableStateOf(listOf<GCh>()) }
    var selected by remember { mutableStateOf<GCh?>(null) }
    var playing by remember { mutableStateOf<GCh?>(null) }
    var focusedId by remember { mutableStateOf("back") }
    val listState = rememberLazyListState()
    val listFocus = remember { FocusRequester() }

    fun matchCat(c: GCh): Boolean = cat == "all" || c.cats.contains(cat)
    fun matchSrc(c: GCh): Boolean = when (srcF) {
        "working" -> c.works
        "all" -> true
        else -> c.srcs.contains(srcF)
    }
    fun applyGroup() {
        rows = all.filter { matchCat(it) && matchSrc(it) }
        status = "${rows.size} channels · ${country.uppercase()}"
        if (selected == null || rows.none { it.key == selected?.key }) selected = rows.firstOrNull()
    }

    fun parseProgs(a: JSONArray?): List<GProg> {
        if (a == null) return emptyList()
        val out = ArrayList<GProg>(a.length())
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            out.add(GProg(o.optLong("s"), o.optLong("e"), o.optString("t")))
        }
        return out
    }

    fun cleanName(n: String): String = n.replace("\\s*(\\((\\d{3,4}p|geo-?blocked|not 24/7)[^)]*\\)|\\[(geo-?blocked|not 24/7)[^\\]]*\\])".toRegex(), "").trim()

    fun apply(cc: String, chJson: String, nowJson: String?) {
        if (cc != country) return
        val now = try { JSONObject(nowJson ?: "{}").optJSONObject("p") ?: JSONObject() } catch (_: Throwable) { JSONObject() }
        val arr = JSONArray(chJson)
        val list = ArrayList<GCh>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optInt("x") == 1) continue
            val cats = ArrayList<String>().also { c -> val cs = o.optJSONArray("c"); if (cs != null) for (k in 0 until cs.length()) c.add(cs.optString(k)) }
            val langs = ArrayList<String>().also { c -> val la = o.optJSONArray("la"); if (la != null) for (k in 0 until la.length()) c.add(la.optString(k)) }
            val srcs = ArrayList<String>().also { c -> val so = o.optJSONArray("o"); if (so != null) for (k in 0 until so.length()) c.add(so.optString(k)) else c.add("iptv") }
            list.add(GCh(
                key = cc + ":" + o.optString("id"),
                id = o.optString("id"),
                name = cleanName(o.optString("n")),
                logo = o.optString("l", null),
                cats = cats, langs = langs,
                streams = o.optJSONArray("s"),
                srcs = srcs,
                works = o.optInt("v") == 1,
                guide = o.optInt("g") == 1,
                progs = parseProgs(now.optJSONArray(o.optString("id")))
            ))
        }
        list.sortWith(compareBy<GCh> { !it.works }.thenBy { !it.guide }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        all = list
        loading = false
        applyGroup()
        val want = initial ?: prefs.getString(GuideActivity.P_LAST, null)
        if (want != null) selected = rows.firstOrNull { it.key == want || it.id == want } ?: selected
    }

    fun load() {
        val cc = country
        loading = true
        status = "Loading channels…"
        U.IO.execute {
            val fc = File(context.cacheDir, "guide_c_$cc.json")
            val fn = File(context.cacheDir, "guide_now_$cc.json")
            try {
                if (fc.exists()) {
                    val c1 = fc.readText()
                    val n1 = if (fn.exists()) fn.readText() else null
                    U.MAIN.post { apply(cc, c1, n1) }
                }
            } catch (_: Throwable) {}
            try {
                val c2 = Http.get(GuideActivity.RAW + "c/$cc.json")
                val n2 = Http.get(GuideActivity.RAW + "now/$cc.json")
                try { FileOutputStream(fc).use { it.write(c2.toByteArray(StandardCharsets.UTF_8)) } } catch (_: Throwable) {}
                try { FileOutputStream(fn).use { it.write(n2.toByteArray(StandardCharsets.UTF_8)) } } catch (_: Throwable) {}
                U.MAIN.post { apply(cc, c2, n2) }
            } catch (_: Throwable) {
                U.MAIN.post { if (all.isEmpty()) { loading = false; status = "Couldn't load channels. Check internet." } }
            }
        }
    }

    LaunchedEffect(country) { load() }
    LaunchedEffect(cat, srcF, all) { if (all.isNotEmpty()) applyGroup() }

    BackHandler {
        if (playing != null) { playing = null } else onBack()
    }

    Box(Modifier.fillMaxSize()) {
        GlassBackdrop(backdrop, Modifier.fillMaxSize()) { Box(Modifier.fillMaxSize().background(Color(0xFF101218))) }
        Column(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 28.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlassSurface(backdrop, focused = focusedId == "back", style = GlassStyle(cornerRadius = 14.dp),
                    modifier = Modifier.onFocusChanged { if (it.isFocused) focusedId = "back" }.clickable {
                        if (playing != null) playing = null else onBack()
                    }) {
                    Text("Back", color = Color.White, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
                }
                Spacer(Modifier.width(16.dp))
                Text("Live TV Guide", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Text(status, color = Color(0xB3FFFFFF), fontSize = 13.sp)
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth().weight(1f)) {
                Column(Modifier.weight(0.44f).fillMaxHeight()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                        listOf("working" to "Working", "all" to "All").forEach { (k, label) ->
                            val f = focusedId == "src:$k"
                            GlassSurface(backdrop, focused = f, style = GlassStyle(cornerRadius = 12.dp),
                                modifier = Modifier.onFocusChanged { if (it.isFocused) focusedId = "src:$k" }.clickable {
                                    srcF = k; prefs.edit().putString(GuideActivity.P_SRC_F, k).apply()
                                }) {
                                Text(label, color = if (srcF == k) Color.White else Color(0xB3FFFFFF),
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    if (loading && rows.isEmpty()) {
                        Text(status, color = Color(0xCCFFFFFF), modifier = Modifier.padding(16.dp))
                    } else {
                        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                            itemsIndexed(rows, key = { _, c -> c.key }) { index, c ->
                                val now = currentProg(c)
                                val next = nextProg(c)
                                val isSelected = selected?.key == c.key
                                val isFocused = focusedId == "ch:${c.key}"
                                val bg = when {
                                    isFocused -> Color(0x33FFFFFF)
                                    isSelected -> Color(0x1AFFFFFF)
                                    else -> Color.Transparent
                                }
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 4.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(bg)
                                        .then(if (index == 0) Modifier.focusRequester(listFocus) else Modifier)
                                        .onFocusChanged { if (it.isFocused) { focusedId = "ch:${c.key}"; selected = c } }
                                        .clickable {
                                            selected = c
                                            playing = c
                                            prefs.edit().putString(GuideActivity.P_LAST, c.key).apply()
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("${index + 1}", color = Color(0x88FFFFFF), fontSize = 11.sp, modifier = Modifier.width(34.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(c.name, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        val line = when {
                                            now != null -> "Now: ${now.t}" + if (next != null) "  ·  Next: ${next.t}" else ""
                                            c.works -> "Live channel"
                                            else -> "Channel"
                                        }
                                        Text(line, color = Color(0xAAFFFFFF), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(0.56f).fillMaxHeight()) {
                    GlassSurface(backdrop, focused = false, style = GlassStyle(cornerRadius = 16.dp, tint = Color(0x55343842)), modifier = Modifier.fillMaxWidth().weight(1f)) {
                        Box(Modifier.fillMaxSize()) {
                            val p = playing
                            if (p != null) {
                                ChannelPlayer(channel = p)
                            } else {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text("Select a channel to play", color = Color(0xCCFFFFFF), fontSize = 15.sp)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    val sel = selected
                    if (sel != null) {
                        Text(sel.name, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val now = currentProg(sel)
                        val next = nextProg(sel)
                        Text(
                            when {
                                now != null && next != null -> "Now: ${now.t}\nNext: ${next.t}"
                                now != null -> "Now: ${now.t}"
                                else -> "No programme info available"
                            },
                            color = Color(0xCCFFFFFF), fontSize = 13.sp
                        )
                    }
                }
            }
        }
    }
}

private fun currentProg(c: GCh): GProg? {
    val now = System.currentTimeMillis() / 1000
    return c.progs.firstOrNull { now >= it.s && now < it.e }
}

private fun nextProg(c: GCh): GProg? {
    val now = System.currentTimeMillis() / 1000
    return c.progs.firstOrNull { it.s > now }
}

@Composable
private fun ChannelPlayer(channel: GCh) {
    val url = remember(channel.key) {
        val s = channel.streams
        if (s == null || s.length() == 0) null
        else s.optJSONObject(0)?.optString("u") ?: s.optString(0)
    }
    if (url.isNullOrEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No stream URL for this channel", color = Color(0xCCFFFFFF))
        }
        return
    }
    val videoRef = remember { arrayOfNulls<VideoView>(1) }
    DisposableEffect(Unit) {
        onDispose {
            try { videoRef[0]?.stopPlayback() } catch (_: Throwable) {}
            videoRef[0] = null
        }
    }
    AndroidView(
        factory = {
            VideoView(it).apply {
                videoRef[0] = this
                layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                tag = url
                setOnErrorListener { _, _, _ -> true }
                setVideoURI(Uri.parse(url))
                setOnPreparedListener { start() }
            }
        },
        update = { vv ->
            val current = vv.tag as? String
            if (current != url) {
                vv.tag = url
                vv.stopPlayback()
                vv.setOnErrorListener { _, _, _ -> true }
                vv.setVideoURI(Uri.parse(url))
                vv.setOnPreparedListener { vv.start() }
            }
        },
        modifier = Modifier.fillMaxSize()
    )
}
