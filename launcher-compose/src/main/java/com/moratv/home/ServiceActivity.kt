package com.moratv.home

import android.graphics.Bitmap
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moratv.glass.GlassBackdrop
import com.moratv.glass.rememberGlassBackdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ServiceActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        U.init(this); V.init(this)
        val key = intent.getStringExtra("service") ?: ""
        setContent { ServiceScreen(key = key, onBack = { finish() }) }
    }
}

@Composable
private fun ServiceScreen(key: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val backdrop = rememberGlassBackdrop()
    val svc = remember(key) { Streaming.find(key) }
    var rows by remember { mutableStateOf<List<Streaming.Row>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var focused by remember { mutableStateOf("back") }
    var hero by remember { mutableStateOf<ContinueWatchlist.Item?>(null) }

    LaunchedEffect(key) {
        loading = true
        withContext(Dispatchers.IO) {
            try {
                Streaming.load(context.applicationContext, key) { r ->
                    val list = r?.toList() ?: emptyList()
                    U.MAIN.post {
                        rows = list
                        loading = false
                        if (hero == null) hero = list.firstOrNull()?.items?.firstOrNull()
                    }
                }
            } catch (_: Throwable) {
                U.MAIN.post { loading = false }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        GlassBackdrop(backdrop, Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF17131F), Color(0xFF241A35), Color(0xFF0F1116)))))
            val h = hero
            val art = h?.art() ?: h?.posterTall ?: h?.poster
            if (!art.isNullOrEmpty()) AsyncBackdrop(art)
            Box(Modifier.fillMaxSize().background(Color(0x66000000)))
        }
        Column(Modifier.fillMaxSize().padding(start = 56.dp, end = 56.dp, top = 40.dp, bottom = 24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GenTvOrSurface(backdrop, radius = 14.dp, focused = focused == "back", style = themeGlassStyle(14.dp, Color(V.accent())),
                    modifier = Modifier.onFocusChanged { if (it.isFocused) focused = "back" }.clickable { onBack() }) {
                    Text("Back", color = Color.White, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
                }
                Spacer(Modifier.width(16.dp))
                Text(svc?.name ?: "Service", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                Spacer(Modifier.width(16.dp))
                if (loading) Text("Loading…", color = Color(0xAAFFFFFF), fontSize = 12.sp)
            }

            Spacer(Modifier.height(20.dp))
            val h = hero
            if (h != null) {
                GenTvOrSurface(backdrop, radius = 16.dp, focused = focused == "hero", style = themeGlassStyle(16.dp, Color(V.accent())).copy(tint = Color(0x55323640)),
                    modifier = Modifier.fillMaxWidth().height(120.dp).onFocusChanged { if (it.isFocused) focused = "hero" }.clickable { ContinueWatchlist.open(context, h) }) {
                    Row(Modifier.fillMaxSize().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(h.title ?: "", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(6.dp))
                            val meta = listOfNotNull(h.year?.takeIf { it.isNotBlank() }, h.rating?.takeIf { it.isNotBlank() }).joinToString(" • ")
                            if (meta.isNotEmpty()) Text(meta, color = Color(0xCCFFFFFF), fontSize = 12.sp)
                            val desc = h.desc ?: h.longDesc
                            if (!desc.isNullOrEmpty()) Text(desc, color = Color(0xCCFFFFFF), fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.width(16.dp))
                        Text("Play / Open", color = Color.White, fontSize = 13.sp, modifier = Modifier.background(Color(0x33FFFFFF), RoundedCornerShape(10.dp)).padding(horizontal = 14.dp, vertical = 10.dp))
                    }
                }
                Spacer(Modifier.height(18.dp))
            }

            Column(Modifier.verticalScroll(rememberScrollState())) {
                rows.forEachIndexed { ri, row ->
                    Text(row.title ?: "", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val items = row.items ?: emptyList<ContinueWatchlist.Item>()
                        items.forEachIndexed { i, item ->
                            val id = "r$ri-$i"
                            ServicePosterTile(backdrop, item, focused == id, onFocus = { focused = id; hero = item }) {
                                ContinueWatchlist.open(context, item)
                            }
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                }
                if (!loading && rows.isEmpty()) {
                    Text("No items loaded. Check connection or TMDB key in settings.", color = Color(0xCCFFFFFF), fontSize = 13.sp)
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun ServicePosterTile(backdrop: androidx.compose.ui.graphics.layer.GraphicsLayer, item: ContinueWatchlist.Item, focused: Boolean, onFocus: () -> Unit, onClick: () -> Unit) {
    val art = item.posterTall ?: item.poster ?: item.thumb
    GenTvOrTile(backdrop, radius = 10.dp, focused = focused, style = themeGlassStyle(10.dp, Color(V.accent())).copy(tint = Color(0x5530343C)),
        modifier = Modifier.size(width = 110.dp, height = 165.dp).onFocusChanged { if (it.isFocused) onFocus() }.clickable(onClick = onClick)) {
        Box(Modifier.fillMaxSize()) {
            AsyncBmp(art, 220)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x00000000), Color(0xAA000000)))))
            Text(item.title ?: "", color = Color.White, fontSize = 10.sp, modifier = Modifier.align(Alignment.BottomStart).padding(8.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun AsyncBackdrop(url: String) {
    val context = LocalContext.current
    var bmp by remember(url) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(url) { bmp = withContext(Dispatchers.IO) { try { Img.loadSync(context.applicationContext, Img.sized(url, "w1280"), 960) } catch (_: Throwable) { null } } }
    val b = bmp
    if (b != null) Image(bitmap = b.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(), alpha = 0.55f)
}

@Composable
private fun AsyncBmp(url: String?, width: Int) {
    val context = LocalContext.current
    var bmp by remember(url) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(url) {
        if (url.isNullOrEmpty()) return@LaunchedEffect
        bmp = withContext(Dispatchers.IO) { try { Img.loadSync(context.applicationContext, Img.sized(url, "w342"), width) } catch (_: Throwable) { null } }
    }
    val b = bmp
    if (b != null) Image(bitmap = b.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
}