package com.moratv.home

import android.graphics.Bitmap
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moratv.glass.GlassBackdrop
import com.moratv.glass.rememberGlassBackdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ServiceActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        U.init(this); V.init(this)
        val key = intent.getStringExtra("service") ?: ""
        setContent { ServiceScreen(key = key) }
    }
}

@Composable
private fun ServiceScreen(key: String) {
    val context = LocalContext.current
    val backdrop = rememberGlassBackdrop()
    val svc = remember(key) { Streaming.find(key) }
    var rows by remember { mutableStateOf<List<Streaming.Row>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var focusedId by remember { mutableStateOf<String?>(null) }
    var focusCandidate by remember { mutableStateOf<ContinueWatchlist.Item?>(null) }
    var hero by remember { mutableStateOf<ContinueWatchlist.Item?>(null) }
    val firstTileFocusRequester = remember { FocusRequester() }

    LaunchedEffect(key) {
        loading = true
        try {
            Streaming.load(context.applicationContext, key) { loaded ->
                val list = loaded?.toList() ?: emptyList()
                rows = list
                loading = false
                val first = list.firstOrNull()?.items?.firstOrNull()
                hero = first
                focusCandidate = first
                focusedId = if (first == null) null else "r0-0"
            }
        } catch (_: Throwable) {
            loading = false
        }
    }

    LaunchedEffect(focusCandidate) {
        val item = focusCandidate ?: return@LaunchedEffect
        delay(220)
        hero = item
    }


    LaunchedEffect(rows) {
        if (rows.none { it.items.isNotEmpty() }) return@LaunchedEffect
        withFrameNanos { }
        try { firstTileFocusRequester.requestFocus() } catch (_: IllegalStateException) { }
    }

    Box(Modifier.fillMaxSize()) {
        GlassBackdrop(backdrop, Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().background(Color(V.BG)))
            Box(
                Modifier.align(Alignment.TopEnd).width(640.dp).height(292.dp)
            ) {
                val art = hero?.art()?.takeIf { it.isNotEmpty() } ?: svc.hero
                if (!art.isNullOrEmpty()) AsyncBackdrop(art, Modifier.fillMaxSize())
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.horizontalGradient(
                            0f to Color(V.BG),
                            0.36f to Color(V.BG).copy(alpha = 0.78f),
                            0.72f to Color(V.BG).copy(alpha = 0.18f),
                            1f to Color.Transparent,
                        )
                    )
                )
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            0f to Color(V.BG).copy(alpha = 0.56f),
                            0.22f to Color.Transparent,
                            0.64f to Color.Transparent,
                            1f to Color(V.BG),
                        )
                    )
                )
            }
        }

        Column(
            Modifier.align(Alignment.TopStart).padding(start = 48.dp, top = 34.dp).widthIn(max = 400.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(width = 64.dp, height = 36.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(svc.color))
                ) {
                    AsyncBmp(svc.cover, 140, "w500", modifier = Modifier.fillMaxSize(), fallbackUrl = svc.logo)
                }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(svc.name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                    Text("ON NUVIO", color = Color.White.copy(alpha = 0.62f), fontSize = 7.5.sp, fontWeight = FontWeight.Bold)
                }
            }

            val item = hero
            val kicker = when {
                item == null -> "Streaming on Nuvio"
                item.type == "series" -> "Series"
                else -> "Film"
            }
            Text(
                kicker.uppercase(), color = Color(V.accent()), fontSize = 8.5.sp,
                fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 26.dp)
            )
            Spacer(Modifier.height(8.dp))
            if (item == null) {
                Text(
                    svc.name, color = Color.White, fontSize = 32.sp,
                    fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            } else {
                Text(
                    item.title.orEmpty(), color = Color.White, fontSize = 30.sp,
                    fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 380.dp)
                )
                val meta = item.meta()
                if (meta.isNotBlank()) {
                    Text(
                        meta, color = Color.White.copy(alpha = 0.82f), fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 10.dp)
                    )
                }
                val description = item.desc ?: item.longDesc
                if (!description.isNullOrBlank()) {
                    Text(
                        description, color = Color.White.copy(alpha = 0.75f), fontSize = 10.5.sp,
                        lineHeight = 14.sp, maxLines = 3, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 380.dp).padding(top = 8.dp)
                    )
                }
            }
        }

        Column(
            Modifier.align(Alignment.TopStart).fillMaxSize().padding(top = 260.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Column(Modifier.padding(start = 48.dp, end = 48.dp, top = 6.dp, bottom = 160.dp)) {
                if (loading) {
                    Text("Loading ${svc.name}…", color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp)
                } else if (rows.isEmpty()) {
                    Text(
                        "Couldn't load ${svc.name} right now. Check the internet connection.",
                        color = Color.White.copy(alpha = 0.75f), fontSize = 11.sp
                    )
                }
                rows.forEachIndexed { rowIndex, row ->
                    if (row.items.isNotEmpty()) {
                        Text(
                            row.title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = if (rowIndex == 0) 0.dp else 10.dp)
                        )
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                                .padding(horizontal = 6.dp)
                                .padding(top = 8.dp, bottom = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            row.items.forEachIndexed { itemIndex, poster ->
                                val id = "r$rowIndex-$itemIndex"
                                ServicePosterTile(
                                    backdrop = backdrop,
                                    item = poster,
                                    focused = focusedId == id,
                                    focusRequester = if (rowIndex == 0 && itemIndex == 0) firstTileFocusRequester else null,
                                    onFocus = {
                                        focusedId = id
                                        focusCandidate = poster
                                    },
                                    onClick = { ContinueWatchlist.open(context, poster) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun ServicePosterTile(
    backdrop: androidx.compose.ui.graphics.layer.GraphicsLayer,
    item: ContinueWatchlist.Item,
    focused: Boolean,
    focusRequester: FocusRequester?,
    onFocus: () -> Unit,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val coroutineScope = rememberCoroutineScope()
    val scale by animateFloatAsState(targetValue = if (focused) if (V.isLiquid) 1.015f else 1.04f else 1f, label = "posterFocusScale")
    val art = item.posterTall ?: item.cardArt()
    GenTvOrTile(
        backdrop = backdrop,
        radius = 8.dp,
        focused = focused,
        style = themeGlassStyle(8.dp, Color(V.accent())).copy(tint = Color(0xFF181A20)),
        modifier = Modifier
            .size(width = 88.dp, height = 132.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .bringIntoViewRequester(bringIntoViewRequester)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged {
                if (it.isFocused) {
                    onFocus()
                    coroutineScope.launch { bringIntoViewRequester.bringIntoView() }
                }
            }
            .clickable(onClick = onClick),
    ) {
        Box(Modifier.fillMaxSize().background(Color(0xFF181A20))) {
            AsyncPoster(art, item.title.orEmpty())
            if (focused) Box(Modifier.fillMaxSize().border(1.5.dp, Color.White, shape))
        }
    }
}

@Composable
private fun AsyncBackdrop(url: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var bmp by remember(url) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(url) { bmp = withContext(Dispatchers.IO) { try { Img.loadSync(context.applicationContext, Img.sized(url, "w1280"), 960) } catch (_: Throwable) { null } } }
    val b = bmp
    if (b != null) Image(bitmap = b.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier, alpha = 0.88f)
}

@Composable
private fun AsyncPoster(url: String?, title: String) {
    val context = LocalContext.current
    var bmp by remember(url) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(url) {
        bmp = if (url.isNullOrEmpty()) null else withContext(Dispatchers.IO) {
            try { Img.loadSync(context.applicationContext, Img.sized(url, "w342"), 220) } catch (_: Throwable) { null }
        }
    }
    val image = bmp
    Box(Modifier.fillMaxSize()) {
        if (image != null) {
            Image(bitmap = image.asImageBitmap(), contentDescription = title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Text(
                title, color = Color.White.copy(alpha = 0.8f), fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 6.dp)
            )
        }
    }
}