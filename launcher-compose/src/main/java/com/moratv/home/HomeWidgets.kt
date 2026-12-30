@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.moratv.home

import android.graphics.Bitmap
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import android.view.KeyEvent as AKeyEvent
import android.widget.ImageView
import com.moratv.glass.GlassStyle
import com.moratv.glass.GlassSurface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun Modifier.dpadLongPress(onLongClick: () -> Unit): Modifier = composed {
    var longPressed by remember { mutableStateOf(false) }
    this.onPreviewKeyEvent { e ->
        val k = e.nativeKeyEvent
        val center = k.keyCode == AKeyEvent.KEYCODE_DPAD_CENTER || k.keyCode == AKeyEvent.KEYCODE_ENTER || k.keyCode == AKeyEvent.KEYCODE_NUMPAD_ENTER
        if (!center) false
        else when (k.action) {
            AKeyEvent.ACTION_DOWN -> {
                if (!longPressed && (k.isLongPress || k.repeatCount == 1)) {
                    longPressed = true
                    onLongClick()
                    true
                } else longPressed
            }
            AKeyEvent.ACTION_UP -> {
                if (longPressed) { longPressed = false; true } else false
            }
            else -> false
        }
    }
}

internal val TEXT = Color(0xFFF4F5F7)
internal val DIM = Color(0xB8F4F5F7)
internal val MUTED = Color(0x99F4F5F7)
internal val GLASS_FILL: Color
    get() = if (V.isGlass) Color(0x33FFFFFF) else Color(0x14FFFFFF)
internal val GLASS_LINE: Color
    get() = if (V.isGlass) Color(0x66FFFFFF) else Color(0x29FFFFFF)

/** Dark, legible glass style so light hero artwork never washes out text or tiles. */
internal fun HomeState.style(radius: Int = 16, dark: Float = 0.78f): GlassStyle =
    if (V.isGlass) GlassStyle(
        cornerRadius = radius.dp,
        tint = Color(0xFFBFC7D6).copy(alpha = 0.18f),
        edge = Color(0x80FFFFFF),
        focusedEdge = Color(accent),
        blurRadius = 48.dp,
        refraction = 0.045f,
        depth = 30.dp,
        dispersion = 0.45f,
    ) else GlassStyle(
        cornerRadius = radius.dp,
        tint = Color(0xFF1B1E28).copy(alpha = dark),
        edge = Color(0x2EFFFFFF),
        focusedEdge = Color(accent),
        blurRadius = 26.dp,
        refraction = 0.01f,
    )

@Composable
internal fun AsyncBmp(
    url: String?,
    widthPx: Int = 240,
    size: String = "w500",
    contentScale: ContentScale = ContentScale.Crop,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var bmp by remember(url, widthPx, size) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(url, widthPx, size) {
        if (url.isNullOrEmpty()) { bmp = null; return@LaunchedEffect }
        val b = withContext(Dispatchers.IO) {
            try { Img.loadSync(context.applicationContext, Img.sized(url, size), widthPx) } catch (_: Throwable) { null }
        }
        bmp = b
    }
    val b = bmp
    if (b != null) {
        Image(bitmap = b.asImageBitmap(), contentDescription = null, contentScale = contentScale, modifier = modifier)
    }
}

@Composable
internal fun AsyncDrawable(
    drawable: Drawable?,
    contentScale: ContentScale = ContentScale.Crop,
    modifier: Modifier = Modifier,
) {
    val bmp = remember(drawable) { drawable?.toBitmap() }
    if (bmp != null) {
        Image(bitmap = bmp.asImageBitmap(), contentDescription = null, contentScale = contentScale, modifier = modifier)
    }
}

private fun Drawable.toBitmap(): Bitmap? {
    val w = intrinsicWidth.coerceAtLeast(1)
    val h = intrinsicHeight.coerceAtLeast(1)
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(out)
    setBounds(0, 0, w, h)
    draw(canvas)
    return out
}

@Composable
internal fun SectionHeader(title: String, extra: String? = null, extra2: String? = null, edge: Int = 64) {
    Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(start = edge.dp, end = edge.dp)) {
        Text(title, color = TEXT, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        if (!extra.isNullOrEmpty()) {
            Spacer(Modifier.width(7.dp))
            Text(extra, color = MUTED, fontSize = 9.sp, modifier = Modifier.padding(bottom = 1.dp), maxLines = 1)
        }
        if (!extra2.isNullOrEmpty()) {
            Spacer(Modifier.width(7.dp))
            Text(extra2, color = MUTED, fontSize = 9.sp, modifier = Modifier.padding(bottom = 1.dp), maxLines = 1)
        }
    }
}

@Composable
internal fun FocusRing(
    focused: Boolean,
    radius: Dp,
    color: Color,
    inset: Dp = 1.dp,
) {
    if (focused) {
        Box(
            Modifier
                .fillMaxSize()
                .padding(inset)
                .border(2.dp, color, RoundedCornerShape((radius - inset).coerceAtLeast(0.dp)))
        )
    }
}

@Composable
internal fun ContinueTile(
    backdrop: GraphicsLayer,
    state: HomeState,
    item: ContinueWatchlist.Item,
    focused: Boolean,
    focusRequester: FocusRequester? = null,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val context = LocalContext.current
    val appIcon = remember(item.pkg) {
        try { context.packageManager.getApplicationIcon(item.pkg!!) } catch (_: Throwable) { null }
    }
    val art = remember(item.key()) { item.cardArt() }
    val sub = remember(item.key()) {
        var s = if (!item.episode.isNullOrEmpty()) item.episode else remainingLine(item)
        if (s.isNullOrEmpty() && item.pkg != null) s = Apps.label(context.applicationContext, item.pkg)
        s ?: "Movie"
    }
    val pillShape = RoundedCornerShape(27.dp)
    val accent = Color(state.accent)
    val bg = if (focused) accent.copy(alpha = 0.30f) else GLASS_FILL
    val border = if (focused) accent else GLASS_LINE
    val mod = Modifier
        .height(54.dp)
        .widthIn(min = 210.dp, max = 330.dp)
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .onFocusChanged { if (it.isFocused) onFocus() }
        .background(bg, pillShape)
        .border(1.dp, border, pillShape)
        .dpadLongPress(onLongClick)
        .combinedClickable(onClick = onClick, onLongClick = onLongClick)

    Row(mod.padding(start = 6.dp, end = 17.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(width = 74.dp, height = 42.dp).clip(RoundedCornerShape(21.dp)).background(Color(0x1AFFFFFF))) {
            if (!art.isNullOrEmpty()) {
                AsyncBmp(art, 160, "w500", modifier = Modifier.fillMaxSize())
            } else if (appIcon != null) {
                AsyncDrawable(appIcon, ContentScale.Fit, Modifier.fillMaxSize())
            }
            if (item.progress() > 0f) {
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(14.dp).background(
                    Brush.verticalGradient(listOf(Color.Transparent, Color(0x8C000000)))
                ))
                Box(Modifier.align(Alignment.BottomCenter).padding(horizontal = 13.dp, vertical = 5.dp).fillMaxWidth().height(2.dp)
                    .background(Color(0x59FFFFFF), RoundedCornerShape(2.dp))) {
                    Box(Modifier.fillMaxWidth(fraction = item.progress().coerceIn(0.01f, 1f)).fillMaxHeight()
                        .background(accent, RoundedCornerShape(2.dp)))
                }
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.widthIn(max = 220.dp)) {
            Text(item.title ?: "", color = TEXT, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            Text(sub, color = Color(0xB8F4F5F7), fontSize = 9.5.sp, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (appIcon != null) {
            Spacer(Modifier.width(8.dp))
            AsyncDrawable(appIcon, ContentScale.Fit, Modifier.size(19.dp))
        }
    }
}

private fun remainingLine(it: ContinueWatchlist.Item): String? {
    if (it.durationMs <= 0) return it.meta()
    val left = (it.durationMs - it.positionMs).coerceAtLeast(0)
    return ContinueWatchlist.duration(left) + " left"
}

@Composable
internal fun ServiceTile(
    backdrop: GraphicsLayer,
    state: HomeState,
    svc: Streaming.Service,
    focused: Boolean,
    focusRequester: FocusRequester? = null,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val accent = Color(state.accent)
    val mod = Modifier
        .size(width = 112.dp, height = 63.dp)
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .onFocusChanged { if (it.isFocused) onFocus() }
        .dpadLongPress(onLongClick)
        .combinedClickable(onClick = onClick, onLongClick = onLongClick)

    Box(mod.clip(RoundedCornerShape(12.dp))) {
        Box(Modifier.fillMaxSize().background(
            Brush.linearGradient(listOf(Color(U.mix(svc.color, 0xFF000000.toInt(), 0.55f)), Color(0xFF08090C)))
        ))
        Text(svc.name ?: svc.key, color = TEXT, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.align(Alignment.Center), maxLines = 2, overflow = TextOverflow.Ellipsis)
        AsyncBmp(svc.cover, 240, "w500", modifier = Modifier.fillMaxSize())
        if (focused) {
            ServiceGif(Streaming.gif(svc.key))
        }
        FocusRing(focused, 12.dp, accent)
    }
}

@Composable
private fun ServiceGif(url: String?) {
    if (url.isNullOrEmpty()) return
    val context = LocalContext.current
    AndroidView(
        factory = { ImageView(it).apply { scaleType = ImageView.ScaleType.CENTER_CROP; alpha = 0f } },
        update = { iv ->
            if (iv.tag == url) return@AndroidView
            iv.tag = url
            Anim.load(context, url, 240, 135) { d ->
                if (iv.tag != url) return@load
                iv.setImageDrawable(d)
                if (d is AnimatedImageDrawable) { try { d.start() } catch (_: Throwable) {} }
                iv.animate().alpha(1f).setDuration(220).start()
            }
        },
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
internal fun LiveTile(
    backdrop: GraphicsLayer,
    state: HomeState,
    focused: Boolean,
    focusRequester: FocusRequester? = null,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val mod = Modifier
        .size(width = 112.dp, height = 63.dp)
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .onFocusChanged { if (it.isFocused) onFocus() }
        .dpadLongPress(onLongClick)
        .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    Box(mod.clip(RoundedCornerShape(12.dp))) {
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF7A1420), Color(0xFF1A0A0E)))))
        Column(Modifier.align(Alignment.CenterStart).padding(start = 14.dp)) {
            Text("● Live", color = Color(0xFFFF6B6B), fontSize = 8.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text("TV Guide", color = TEXT, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
        }
        FocusRing(focused, 12.dp, Color(state.accent))
    }
}

@Composable
internal fun AppTile(
    backdrop: GraphicsLayer,
    state: HomeState,
    app: Apps.App,
    focused: Boolean,
    focusRequester: FocusRequester? = null,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val mod = Modifier
        .size(width = 112.dp, height = 63.dp)
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .onFocusChanged { if (it.isFocused) onFocus() }
        .dpadLongPress(onLongClick)
        .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    Box(mod.clip(RoundedCornerShape(12.dp))) {
        if (app.banner != null) {
            Box(Modifier.fillMaxSize().background(Color(0xFF1A1C22)))
            AsyncDrawable(app.banner, ContentScale.Crop, Modifier.fillMaxSize())
        } else {
            Box(Modifier.fillMaxSize().background(
                Brush.linearGradient(listOf(Color(U.mix(app.color, 0xFFFFFFFF.toInt(), 0.1f)), Color(U.mix(app.color, 0xFF000000.toInt(), 0.5f))))
            ))
            if (app.icon != null) {
                AsyncDrawable(app.icon, ContentScale.Fit, Modifier.align(Alignment.TopCenter).padding(top = 8.dp).size(26.dp))
            }
            Text(app.label ?: app.pkg ?: "App", color = TEXT, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.BottomCenter).padding(start = 5.dp, end = 5.dp, bottom = 7.dp),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        FocusRing(focused, 12.dp, Color(state.accent))
    }
}

@Composable
internal fun AllAppsTile(
    backdrop: GraphicsLayer,
    state: HomeState,
    focused: Boolean,
    focusRequester: FocusRequester? = null,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = Modifier
            .size(width = 112.dp, height = 63.dp)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { if (it.isFocused) onFocus() }
            .clip(shape)
            .background(GLASS_FILL, shape)
            .border(1.dp, GLASS_LINE, shape)
            .dpadLongPress(onLongClick)
        .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            IconGlyph(Icon.GRID4, Color(state.accent), Modifier.size(26.dp))
            Spacer(Modifier.width(9.dp))
            Text("All apps", color = TEXT, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold)
        }
        FocusRing(focused, 12.dp, Color(state.accent))
    }
}

@Composable
internal fun AddonPosterTile(
    backdrop: GraphicsLayer,
    state: HomeState,
    item: ContinueWatchlist.Item,
    label: String?,
    focused: Boolean,
    focusRequester: FocusRequester? = null,
    onFocus: () -> Unit,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val fallback = remember(item.key()) { if (!item.posterTall.isNullOrEmpty()) item.posterTall else item.poster }
    var resolved by remember(item.key(), label) { mutableStateOf<String?>(null) }
    LaunchedEffect(item.key(), label) {
        val p = withContext(Dispatchers.IO) {
            try { if (Addons.posterSources(context.applicationContext).isNotEmpty()) Addons.resolvePoster(context.applicationContext, item) else null }
            catch (_: Throwable) { null }
        }
        resolved = if (!p.isNullOrEmpty()) p else null
    }
    val art = resolved ?: fallback
    val showTitle = state.prefs.getBoolean("addon_poster_title", true)
    val mod = Modifier
        .size(width = 80.dp, height = 120.dp)
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .onFocusChanged { if (it.isFocused) onFocus() }
        .clickable(onClick = onClick)

    GlassSurface(backdrop, focused = focused, style = state.style(6, 0.9f), modifier = mod) {
        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(6.dp))) {
            if (!resolved.isNullOrEmpty()) {
                AsyncBmp(resolved, 160, "w342", modifier = Modifier.fillMaxSize())
            } else if (!fallback.isNullOrEmpty()) {
                AsyncBmp(fallback, 160, "w342", modifier = Modifier.fillMaxSize())
            }
            if (showTitle) {
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(48.dp).background(
                    Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000)))
                ))
                Text(item.title ?: "", color = TEXT, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.align(Alignment.BottomStart).padding(start = 7.dp, end = 7.dp, bottom = 10.dp),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Renders the exact Java vector [Icon] view so all 34 launcher/settings icons match 1:1. */
@Composable
internal fun IconGlyph(type: Int, color: Color, modifier: Modifier = Modifier) {
    val argb = androidx.compose.ui.graphics.Color(color.value).let {
        android.graphics.Color.argb(
            (it.alpha * 255f).toInt(),
            (it.red * 255f).toInt(),
            (it.green * 255f).toInt(),
            (it.blue * 255f).toInt(),
        )
    }
    AndroidView(
        factory = { ctx -> Icon(ctx, type).apply { setColor(argb) } },
        update = { view ->
            view.setType(type)
            view.setColor(argb)
        },
        modifier = modifier,
    )
}
