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
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun Modifier.dpadLongPress(onLongClick: () -> Unit): Modifier = composed {
    var longPressed by remember { mutableStateOf(false) }
    this.onPreviewKeyEvent { e ->
        val k = e.nativeKeyEvent
        val center = k.keyCode == AKeyEvent.KEYCODE_DPAD_CENTER || k.keyCode == AKeyEvent.KEYCODE_ENTER || k.keyCode == AKeyEvent.KEYCODE_NUMPAD_ENTER
        if (!center) false
        else when (k.action) {
            AKeyEvent.ACTION_DOWN -> {
                if (k.repeatCount == 0) longPressed = false
                if (!longPressed && (k.isLongPress || k.repeatCount == 1)) {
                    longPressed = true
                    true
                } else longPressed
            }
            AKeyEvent.ACTION_UP -> {
                if (longPressed) {
                    longPressed = false
                    onLongClick()
                    true
                } else false
            }
            else -> false
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
private fun Modifier.homeRowFocus(upFocusRequester: FocusRequester?, downFocusRequester: FocusRequester?): Modifier =
    focusProperties {
        if (upFocusRequester != null) up = upFocusRequester
        if (downFocusRequester != null) down = downFocusRequester
    }.onPreviewKeyEvent { event ->
        val key = event.nativeKeyEvent
        if (key.action != AKeyEvent.ACTION_DOWN) {
            false
        } else {
            when (key.keyCode) {
                AKeyEvent.KEYCODE_DPAD_UP -> requestHomeRowFocus(upFocusRequester)
                AKeyEvent.KEYCODE_DPAD_DOWN -> requestHomeRowFocus(downFocusRequester)
                else -> false
            }
        }
    }

@OptIn(ExperimentalComposeUiApi::class)
private fun requestHomeRowFocus(requester: FocusRequester?): Boolean {
    if (requester == null) return false
    if (requester === FocusRequester.Cancel) return true
    return runCatching { requester.requestFocus() }.isSuccess
}

internal val TEXT = Color(0xFFF4F5F7)
internal val DIM = Color(0xB8F4F5F7)
internal val MUTED = Color(0x99F4F5F7)
internal val GLASS_FILL = Color(0x14FFFFFF)
internal val GLASS_LINE = Color(0x29FFFFFF)

/** Dark, legible glass style so light hero artwork never washes out text or tiles. */
internal fun HomeState.style(radius: Int = 16, dark: Float = 0.78f): GlassStyle =
    launcherSurfaceStyle(radius.dp, Color(accent), dark)

internal fun HomeState.pillStyle(radius: Int, selected: Boolean = false): GlassStyle {
    val base = style(radius)
    return base.copy(
        tint = if (selected) Color(0xFFF4F5F7) else Color.White.copy(alpha = 0.10f),
        focusedEdge = if (selected) Color.Transparent else base.focusedEdge,
    )
}

internal fun HomeState.homePillStyle(radius: Int, selected: Boolean = false): GlassStyle =
    homeSurfaceStyle(radius).copy(
        tint = if (selected) Color(0xFFF4F5F7) else Color.White.copy(alpha = 0.10f),
        focusedEdge = if (selected) Color.Transparent else Color(accent),
    )

internal fun HomeState.homeSurfaceStyle(radius: Int, dark: Float = 0.78f): GlassStyle =
    style(radius, dark).copy(
        tint = Color(0xFF1B1E28).copy(alpha = dark),
        edge = Color(0x2EFFFFFF),
        focusedEdge = Color(accent),
        blurRadius = 26.dp,
    )

internal fun launcherSurfaceStyle(radius: Dp, accent: Color, dark: Float = 0.78f): GlassStyle =
    GlassStyle(
        cornerRadius = radius,
        tint = Color(0xFF1B1E28).copy(alpha = dark),
        edge = Color(0x2EFFFFFF),
        focusedEdge = accent,
        blurRadius = 26.dp,
    )

@Composable
internal fun AsyncBmp(
    url: String?,
    widthPx: Int = 240,
    size: String = "w500",
    contentScale: ContentScale = ContentScale.Crop,
    modifier: Modifier = Modifier,
    fallbackUrl: String? = null,
) {
    val context = LocalContext.current
    var bmp by remember(url, fallbackUrl, widthPx, size) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(url, fallbackUrl, widthPx, size) {
        if (url.isNullOrEmpty() && fallbackUrl.isNullOrEmpty()) { bmp = null; return@LaunchedEffect }
        val b = withContext(Dispatchers.IO) {
            fun load(u: String?): Bitmap? = try {
                if (u.isNullOrEmpty()) null else Img.loadSync(context.applicationContext, Img.sized(u, size), widthPx)
            } catch (_: Throwable) { null }
            load(url) ?: load(fallbackUrl)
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
    upFocusRequester: FocusRequester? = null,
    downFocusRequester: FocusRequester? = null,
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
    val classicSelected = focused
    val mod = Modifier
        .height(54.dp)
        .widthIn(max = 520.dp)
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .homeRowFocus(upFocusRequester, downFocusRequester)
        .onFocusChanged { if (it.isFocused) onFocus() }
        .dpadLongPress(onLongClick)
        .combinedClickable(onClick = onClick, onLongClick = onLongClick)

    val style = state.homePillStyle(27, selected = classicSelected)
    val content: @Composable BoxScope.() -> Unit = {
        Row(Modifier.fillMaxHeight().padding(start = 6.dp, end = 17.dp), verticalAlignment = Alignment.CenterVertically) {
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
            Column(Modifier.widthIn(max = 380.dp)) {
                Text(item.title ?: "", color = if (classicSelected) Color(0xFF191B21) else TEXT, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(3.dp))
                Text(sub, color = if (classicSelected) Color(0xB3191B21) else Color(0xB8F4F5F7), fontSize = 9.5.sp, fontWeight = FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (appIcon != null) {
                Spacer(Modifier.width(8.dp))
                AsyncDrawable(appIcon, ContentScale.Fit, Modifier.size(19.dp))
            }
        }
    }
    HomeClassicSurface(
        backdrop,
        mod,
        27.dp,
        style,
        focused,
        pillShape,
        blurBackdrop = state.usesClassic2BackdropBlur && !focused,
        content = content,
    )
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
    isReordering: Boolean = false,
    focusRequester: FocusRequester? = null,
    upFocusRequester: FocusRequester? = null,
    downFocusRequester: FocusRequester? = null,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val mod = Modifier
        .size(width = 112.dp, height = 63.dp)
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .homeRowFocus(upFocusRequester, downFocusRequester)
        .onFocusChanged { if (it.isFocused) onFocus() }
        .dpadLongPress(onLongClick)
        .combinedClickable(onClick = onClick, onLongClick = onLongClick)

    val reorderHighlight = Color(0xFFF2C94C)
    val baseStyle = state.homePillStyle(12)
    val style = if (isReordering) baseStyle.copy(
        tint = reorderHighlight.copy(alpha = 0.35f),
        focusedEdge = reorderHighlight,
        edge = reorderHighlight,
    ) else baseStyle

    val content: @Composable BoxScope.() -> Unit = {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().background(
                Brush.linearGradient(listOf(Color(U.mix(svc.color, 0xFF000000.toInt(), 0.55f)).copy(alpha = 0.65f), Color(0x8808090C)))
            ))
            Text(svc.name ?: svc.key, color = TEXT, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.align(Alignment.Center), maxLines = 2, overflow = TextOverflow.Ellipsis)
            AsyncBmp(svc.cover, 240, "w500", modifier = Modifier.fillMaxSize(), fallbackUrl = svc.logo)
            if (focused) {
                ServiceGif(Streaming.gif(svc.key))
            }
            if (isReordering) {
                Box(Modifier.fillMaxSize().background(reorderHighlight.copy(alpha = 0.25f)))
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .background(reorderHighlight, RoundedCornerShape(4.dp))
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    Text("◀ ▶", color = Color(0xFF111318), fontSize = 8.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }
    HomeClassicSurface(backdrop, mod, 12.dp, style, focused || isReordering, showEdge = isReordering, content = content)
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
                if (!U.lowMemoryDevice && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P && d is AnimatedImageDrawable) {
                    try { d.start() } catch (_: Throwable) {}
                }
                if (U.lowMemoryDevice) {
                    iv.animate().cancel()
                    iv.alpha = 1f
                } else {
                    iv.animate().alpha(1f).setDuration(220).start()
                }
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
    isReordering: Boolean = false,
    focusRequester: FocusRequester? = null,
    upFocusRequester: FocusRequester? = null,
    downFocusRequester: FocusRequester? = null,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val mod = Modifier
        .size(width = 112.dp, height = 63.dp)
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .homeRowFocus(upFocusRequester, downFocusRequester)
        .onFocusChanged { if (it.isFocused) onFocus() }
        .dpadLongPress(onLongClick)
        .combinedClickable(onClick = onClick, onLongClick = onLongClick)

    val reorderHighlight = Color(0xFFF2C94C)
    val baseStyle = state.homePillStyle(12)
    val style = if (isReordering) baseStyle.copy(
        tint = reorderHighlight.copy(alpha = 0.35f),
        focusedEdge = reorderHighlight,
        edge = reorderHighlight,
    ) else baseStyle

    val content: @Composable BoxScope.() -> Unit = {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xCC7A1420), Color(0x881A0A0E)))))
            Column(Modifier.align(Alignment.CenterStart).padding(start = 14.dp)) {
                Text("● Live", color = Color(0xFFFF6B6B), fontSize = 8.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text("TV Guide", color = TEXT, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            }
            if (isReordering) {
                Box(Modifier.fillMaxSize().background(reorderHighlight.copy(alpha = 0.25f)))
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .background(reorderHighlight, RoundedCornerShape(4.dp))
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    Text("◀ ▶", color = Color(0xFF111318), fontSize = 8.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }
    HomeClassicSurface(backdrop, mod, 12.dp, style, focused || isReordering, showEdge = isReordering, content = content)
}

@Composable
internal fun AppTile(
    backdrop: GraphicsLayer,
    state: HomeState,
    app: Apps.App,
    focused: Boolean,
    isReordering: Boolean = false,
    focusRequester: FocusRequester? = null,
    upFocusRequester: FocusRequester? = null,
    downFocusRequester: FocusRequester? = null,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val mod = Modifier
        .size(width = 112.dp, height = 63.dp)
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .homeRowFocus(upFocusRequester, downFocusRequester)
        .onFocusChanged { if (it.isFocused) onFocus() }
        .dpadLongPress(onLongClick)
        .combinedClickable(onClick = onClick, onLongClick = onLongClick)

    val reorderHighlight = Color(0xFFF2C94C)
    val baseStyle = state.homePillStyle(12)
    val style = if (isReordering) baseStyle.copy(
        tint = reorderHighlight.copy(alpha = 0.35f),
        focusedEdge = reorderHighlight,
        edge = reorderHighlight,
    ) else baseStyle

    val content: @Composable BoxScope.() -> Unit = {
        Box(Modifier.fillMaxSize()) {
            if (app.banner != null) {
                Box(Modifier.fillMaxSize().background(Color(0x661A1C22)))
                AsyncDrawable(app.banner, ContentScale.Crop, Modifier.fillMaxSize())
            } else {
                Box(Modifier.fillMaxSize().background(
                    Brush.linearGradient(listOf(Color(U.mix(app.color, 0xFFFFFFFF.toInt(), 0.1f)).copy(alpha = 0.65f), Color(U.mix(app.color, 0xFF000000.toInt(), 0.5f)).copy(alpha = 0.65f)))
                ))
                if (app.icon != null) {
                    AsyncDrawable(app.icon, ContentScale.Fit, Modifier.align(Alignment.TopCenter).padding(top = 8.dp).size(26.dp))
                }
                Text(app.label ?: app.pkg ?: "App", color = TEXT, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(start = 5.dp, end = 5.dp, bottom = 7.dp),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (isReordering) {
                Box(Modifier.fillMaxSize().background(reorderHighlight.copy(alpha = 0.25f)))
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .background(reorderHighlight, RoundedCornerShape(4.dp))
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    Text("◀ ▶", color = Color(0xFF111318), fontSize = 8.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }
    HomeClassicSurface(
        backdrop,
        mod,
        12.dp,
        style,
        focused || isReordering,
        showEdge = isReordering,
        contrastFocus = true,
        content = content,
    )
}

@Composable
internal fun AllAppsTile(
    backdrop: GraphicsLayer,
    state: HomeState,
    focused: Boolean,
    focusRequester: FocusRequester? = null,
    upFocusRequester: FocusRequester? = null,
    downFocusRequester: FocusRequester? = null,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val mod = Modifier
        .size(width = 112.dp, height = 63.dp)
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .homeRowFocus(upFocusRequester, downFocusRequester)
        .onFocusChanged { if (it.isFocused) onFocus() }
        .dpadLongPress(onLongClick)
        .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    val iconType = Icon.APPS
    val iconSize = 34.dp

    val style = state.homePillStyle(12)
    val content: @Composable BoxScope.() -> Unit = {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            IconGlyph(iconType, Color(state.accent), Modifier.size(iconSize))
            Spacer(Modifier.width(9.dp))
            Text("All apps", color = TEXT, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold)
        }
    }
    HomeClassicSurface(backdrop, mod, 12.dp, style, focused, showEdge = false, content = content)
}

@Composable
internal fun AddonPosterTile(
    backdrop: GraphicsLayer,
    state: HomeState,
    item: ContinueWatchlist.Item,
    label: String?,
    focused: Boolean,
    focusRequester: FocusRequester? = null,
    upFocusRequester: FocusRequester? = null,
    downFocusRequester: FocusRequester? = null,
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
    val showTitle = state.prefs.getBoolean("addon_poster_title", true)
    val mod = Modifier
        .size(width = 80.dp, height = 120.dp)
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .homeRowFocus(upFocusRequester, downFocusRequester)
        .onFocusChanged { if (it.isFocused) onFocus() }
        .clickable(onClick = onClick)

    val style = state.homeSurfaceStyle(6, 0.9f)
    val content: @Composable BoxScope.() -> Unit = {
        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(6.dp))) {
            if (!resolved.isNullOrEmpty() || !fallback.isNullOrEmpty()) {
                AsyncBmp(resolved, 160, "w342", modifier = Modifier.fillMaxSize(), fallbackUrl = fallback)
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
    HomeClassicSurface(backdrop, mod, 6.dp, style, focused, showEdge = false, content = content)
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
