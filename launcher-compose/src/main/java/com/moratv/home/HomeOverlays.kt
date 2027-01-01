package com.moratv.home

import android.content.Intent
import android.provider.Settings
import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Date
import kotlinx.coroutines.delay

@Composable
internal fun HomeTopBar(
    backdrop: GraphicsLayer,
    state: HomeState,
    registerFocus: (String) -> FocusRequester,
    downFocus: FocusRequester? = null,
    onFocused: (String) -> Unit = {},
) {
    val edge = state.edge.dp
    val accent = Color(state.accent)
    val moraFocus = registerFocus("topbar:mora")
    val updateFocus = registerFocus("topbar:update")
    val memoryFocus = registerFocus("topbar:memory")
    val privacyFocus = registerFocus("topbar:privacy")
    val hdmiFocus = registerFocus("topbar:hdmi")
    val wifiFocus = registerFocus("topbar:wifi")
    val systemFocus = registerFocus("topbar:system")
    Box(
        Modifier
            .focusProperties { canFocus = state.appMenuFor == null && !state.showGetStarted }
            .fillMaxWidth()
            .padding(start = edge, end = edge)
            .padding(top = (26 + (state.edge - 48) / 2).dp)
            .height(34.dp)
    ) {
        Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
            TopPill(backdrop, state, radius = 17, height = 34.dp, startPad = 12.dp, endPad = 12.dp,
                focusRequester = moraFocus,
                downFocus = downFocus,
                rightFocus = if (state.updateAvailable) updateFocus else memoryFocus,
                onTopFocus = { onFocused("topbar:mora") }, onClick = {
                state.openSettings()
            }) {
                IconGlyph(Icon.GEAR, TEXT, Modifier.size(16.dp))
                Spacer(Modifier.width(7.dp))
                Text("MoraTV", color = TEXT, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.3).sp)
                Spacer(Modifier.width(6.dp))
                IconGlyph(Icon.CHEVRON_DOWN, TEXT, Modifier.size(11.dp))
            }
            Spacer(Modifier.width(18.dp))
            Text(state.clock, color = TEXT, fontSize = 17.sp, letterSpacing = 0.34.sp)
            if (state.weather.isNotEmpty()) {
                Spacer(Modifier.width(12.dp))
                val icon = when {
                    state.weatherIcon == Icon.RAIN -> Icon.RAIN
                    state.weatherIcon == Icon.CLOUD -> Icon.CLOUD
                    state.weatherIcon == Icon.MOON -> Icon.MOON
                    else -> Icon.SUN
                }
                IconGlyph(icon, Color(0xE6F4F5F7), Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text(state.weather, color = Color(0xE6F4F5F7), fontSize = 14.sp)
            }
        }
        Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
            if (state.updateAvailable) {
                TopPill(backdrop, state, radius = 15, height = 30.dp, startPad = 10.dp, endPad = 12.dp,
                    focusRequester = updateFocus, leftFocus = moraFocus, rightFocus = memoryFocus,
                    downFocus = downFocus,
                    onTopFocus = { onFocused("topbar:update") }, onClick = { state.showUpdateDialog() }) {
                    Text("✨ Update", color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(9.dp))
            }
            var memFocused by remember { mutableStateOf(false) }
            TopPill(backdrop, state, radius = 15, height = 30.dp, startPad = 12.dp, endPad = 12.dp,
                focusRequester = memoryFocus,
                leftFocus = if (state.updateAvailable) updateFocus else moraFocus,
                rightFocus = privacyFocus,
                downFocus = downFocus,
                onFocus = { memFocused = it },
                onTopFocus = { onFocused("topbar:memory") },
                onClick = { state.showMemPanel() }) {
                Box(Modifier.size(width = 36.dp, height = 3.dp).background(if (memFocused) Color(0x33000000) else Color(0x33FFFFFF), RoundedCornerShape(2.dp))) {
                    Box(Modifier.fillMaxWidth(state.memUsed.coerceIn(0.02f, 1f)).fillMaxHeight()
                        .background(accent, RoundedCornerShape(2.dp)))
                }
                Spacer(Modifier.width(7.dp))
                Text(state.memText, color = Color(0xBFF4F5F7), fontSize = 11.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.width(74.dp), maxLines = 1)
            }
            Spacer(Modifier.width(9.dp))
            TopPill(backdrop, state, radius = 15, height = 30.dp, startPad = 12.dp, endPad = 14.dp,
                focusRequester = privacyFocus, leftFocus = memoryFocus, rightFocus = hdmiFocus,
                downFocus = downFocus,
                onTopFocus = { onFocused("topbar:privacy") }, onClick = { state.toggleAdBlocking() }) {
                IconGlyph(if (state.privacyOn) Icon.SHIELD else Icon.SHIELD_OFF, TEXT, Modifier.size(13.dp))
                Spacer(Modifier.width(8.dp))
                Text(state.privacy, color = TEXT, fontSize = 10.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }
            Spacer(Modifier.width(9.dp))
            RoundIcon(backdrop, state, Icon.HDMI, "HDMI", focusRequester = hdmiFocus,
                leftFocus = privacyFocus, rightFocus = wifiFocus,
                downFocus = downFocus,
                onFocused = { onFocused("topbar:hdmi") }, onClick = { state.openHdmi() })
            RoundIcon(backdrop, state, state.wifiIcon, "Wi-Fi", focusRequester = wifiFocus,
                leftFocus = hdmiFocus, rightFocus = systemFocus, downFocus = downFocus,
                onFocused = { onFocused("topbar:wifi") },
                onClick = { state.openSetting(Settings.ACTION_WIFI_SETTINGS) })
            Spacer(Modifier.width(9.dp))
            RoundIcon(backdrop, state, Icon.GEAR, "System settings", focusRequester = systemFocus,
                leftFocus = wifiFocus, downFocus = downFocus, onFocused = { onFocused("topbar:system") },
                onClick = { state.showPanel = !state.showPanel })
        }
    }
}

@Composable
private fun TopPill(
    backdrop: GraphicsLayer,
    state: HomeState,
    radius: Int,
    height: androidx.compose.ui.unit.Dp,
    startPad: androidx.compose.ui.unit.Dp = 12.dp,
    endPad: androidx.compose.ui.unit.Dp = 12.dp,
    focusRequester: FocusRequester? = null,
    leftFocus: FocusRequester? = null,
    rightFocus: FocusRequester? = null,
    downFocus: FocusRequester? = null,
    onFocus: ((Boolean) -> Unit)? = null,
    onTopFocus: () -> Unit = {},
    onClick: () -> Unit,
    content: @Composable RowScope.() -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(radius.dp)
    val mod = Modifier
        .then(if (focusRequester != null) Modifier.topBarFocus(focusRequester, leftFocus, rightFocus, downFocus) else Modifier)
        .height(height)
        .onFocusChanged {
            focused = it.isFocused
            if (it.isFocused) onTopFocus()
            onFocus?.invoke(it.isFocused)
        }
        .clip(shape)
        .clickable(interactionSource = null, indication = null, onClick = onClick)

    val style = state.homePillStyle(radius)
    val pillContent: @Composable BoxScope.() -> Unit = {
        Row(
            modifier = Modifier.fillMaxHeight().padding(start = startPad, end = endPad),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            content = content
        )
    }
    HomeClassicSurface(
        backdrop,
        mod,
        radius.dp,
        style,
        focused,
        shape,
        blurBackdrop = state.usesClassic2BackdropBlur,
        content = pillContent,
    )
}

@Composable
private fun RoundIcon(
    backdrop: GraphicsLayer,
    state: HomeState,
    iconType: Int,
    label: String,
    focusRequester: FocusRequester? = null,
    leftFocus: FocusRequester? = null,
    rightFocus: FocusRequester? = null,
    downFocus: FocusRequester? = null,
    onFocused: () -> Unit = {},
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val mod = Modifier
        .then(if (focusRequester != null) Modifier.topBarFocus(focusRequester, leftFocus, rightFocus, downFocus) else Modifier)
        .size(30.dp)
        .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocused() }
        .clip(CircleShape)
        .clickable(interactionSource = null, indication = null, onClick = onClick)

    val style = state.homePillStyle(15)
    val content: @Composable BoxScope.() -> Unit = {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            IconGlyph(iconType, TEXT, Modifier.size(15.dp))
        }
    }
    HomeClassicSurface(
        backdrop,
        mod,
        15.dp,
        style,
        focused,
        CircleShape,
        blurBackdrop = state.usesClassic2BackdropBlur,
        content = content,
    )
}

private fun Modifier.topBarFocus(
    focusRequester: FocusRequester,
    leftFocus: FocusRequester?,
    rightFocus: FocusRequester?,
    downFocus: FocusRequester?,
): Modifier = this
    .focusProperties {
        if (leftFocus != null) left = leftFocus
        if (rightFocus != null) right = rightFocus
        if (downFocus != null) down = downFocus
    }
    .focusRequester(focusRequester)

@Composable
internal fun ShortcutPanel(backdrop: GraphicsLayer, state: HomeState, firstFocus: FocusRequester) {
    val edge = state.edge.dp
    val top = (26 + (state.edge - 48) / 2 + 34 + 6).dp
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(Color(0x66000000)).clickable { state.showPanel = false })
        val panelModifier = Modifier
            .align(Alignment.TopEnd)
            .padding(top = top, end = edge, bottom = 10.dp)
            .width(440.dp)
            .wrapContentHeight()
        val panelStyle = state.style(22, 0.55f).let { style ->
            if (state.usesClassic2BackdropBlur) style else style.copy(tint = Color(0xD91B1E28))
        }
        val panelContent: @Composable BoxScope.() -> Unit = {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 16.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(DateFormat.format("EEE, MMM d", Date()).toString(), color = DIM, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(2.dp))
                        Text(state.clock, color = TEXT, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    }
                    HeaderAction(backdrop, state, Icon.GEAR, "All settings", firstFocus) {
                        state.showPanel = false
                        state.openProjectorSettings()
                    }
                    Spacer(Modifier.width(14.dp))
                    HeaderAction(backdrop, state, Icon.PERSON, "Account") {
                        state.showPanel = false
                        state.openSetting(Settings.ACTION_SYNC_SETTINGS)
                    }
                }
                val rows = listOf(
                    listOf(
                        ShortcutItem(Icon.PICTURE, "Screensaver", "Ambient mode") { state.launchScreensaver() },
                        ShortcutItem(Icon.WIFI, "Wi-Fi", state.wifiLabel) { state.openSetting(Settings.ACTION_WIFI_SETTINGS) },
                    ),
                    listOf(
                        ShortcutItem(Icon.TV, "Live TV Guide", "Channels & EPG") {
                            state.activity.startActivity(Intent(state.activity, GuideActivity::class.java))
                        },
                        ShortcutItem(Icon.ACCESS, "Accessibility", "System access") {
                            state.openSetting(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                        },
                    ),
                    listOf(
                        ShortcutItem(Icon.SOUND, "Audio output", "External Device") {
                            state.openSetting(Settings.ACTION_SOUND_SETTINGS)
                        },
                        ShortcutItem(Icon.BLUETOOTH, "Bluetooth", "Devices & remotes") {
                            state.openSetting(Settings.ACTION_BLUETOOTH_SETTINGS)
                        },
                    ),
                    listOf(
                        ShortcutItem(Icon.BELL, "Notifications", "App alerts") {
                            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, state.activity.packageName)
                            if (!Apps.start(state.activity, intent)) state.openSetting(Settings.ACTION_SETTINGS)
                        },
                        ShortcutItem(Icon.SLIDERS, "MoraTV", "Customize launcher") {
                            state.showPanel = false
                            state.openSettings()
                        },
                    ),
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    rows.forEach { row ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.height(52.dp).fillMaxWidth(),
                        ) {
                            row.forEach { item ->
                                ShortcutTile(backdrop, state, item, Modifier.weight(1f))
                            }
                        }
                    }
                }
                Text(
                    "Ad blocking: ${if (state.privacyOn) "On" else "Off"}",
                    color = DIM,
                    fontSize = 9.sp,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
        ClassicSurface(
            panelModifier,
            22.dp,
            panelStyle,
            backdrop = backdrop,
            blurBackdrop = state.usesClassic2BackdropBlur,
            content = panelContent,
        )
    }
}

private data class ShortcutItem(
    val icon: Int,
    val title: String,
    val subtitle: String,
    val action: () -> Unit,
)

@Composable
private fun HeaderAction(
    backdrop: GraphicsLayer,
    state: HomeState,
    icon: Int,
    label: String,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Column(horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = null, indication = null, onClick = onClick)) {
        val style = state.pillStyle(18)
        val actionContent: @Composable BoxScope.() -> Unit = {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                IconGlyph(icon, TEXT, Modifier.size(20.dp))
            }
        }
        ClassicSurface(Modifier.size(36.dp), 18.dp, style, focused, CircleShape, content = actionContent)
        Spacer(Modifier.height(4.dp))
        Text(label, color = DIM, fontSize = 10.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun ShortcutTile(
    backdrop: GraphicsLayer,
    state: HomeState,
    item: ShortcutItem,
    tileModifier: Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    val mod = tileModifier
        .fillMaxHeight()
        .clip(shape)
        .onFocusChanged { focused = it.isFocused }
        .clickable(interactionSource = null, indication = null) { state.showPanel = false; item.action() }

    ClassicSurface(mod, 16.dp, state.pillStyle(16), focused, shape = shape) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconGlyph(item.icon, TEXT, Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(item.title, color = TEXT, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                Text(item.subtitle, color = DIM, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
internal fun MemoryPanel(backdrop: GraphicsLayer, state: HomeState, firstFocus: FocusRequester) {
    val top = (26 + (state.edge - 48) / 2 + 34 + 8).dp
    val end = (state.edge + 3 * 39).dp
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(Color(0x8C000000)).clickable { state.hideMemPanel() })
        val panelModifier = Modifier
            .align(Alignment.TopEnd)
            .padding(top = top, end = end)
            .width(330.dp)
        val panelStyle = state.style(20, 0.6f)
        val panelContent: @Composable BoxScope.() -> Unit = {
            Column(Modifier.padding(16.dp)) {
                Text("Memory", color = TEXT, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                val st = state.memStats
                val sub = if (st == null) "Checking…" else MemStats.mb(st.availKb) + " free of " + MemStats.mb(st.totalKb)
                Text(sub, color = DIM, fontSize = 11.sp)
                Spacer(Modifier.height(10.dp))

                if (st != null) {
                    val used = (1f - st.availKb / st.totalKb.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                    val fillColor = if (used > 0.85f) Color(0xFFFF6B5C) else Color(state.accent)
                    Box(Modifier.fillMaxWidth().height(5.dp).background(Color(0x33FFFFFF), RoundedCornerShape(3.dp))) {
                        Box(Modifier.fillMaxWidth(used).fillMaxHeight().background(fillColor, RoundedCornerShape(3.dp)))
                    }
                    Spacer(Modifier.height(10.dp))
                }

                if (st == null) {
                    Text(state.memNote ?: "Loading memory.", color = DIM, fontSize = 11.sp)
                } else if (st.noPermission) {
                    val msg = when (AdbLocal.state) {
                        "waiting" -> "On screen now: “Allow network debugging?” — tick Always allow and choose Allow. MoraTV only uses it to read memory and close background apps."
                        "denied" -> "Permission was declined. Open this again to get the prompt back."
                        else -> "Network debugging is off on the projector, so per-app memory can't be read. Turn it on in Developer options to see it here."
                    }
                    Text(msg, color = DIM, fontSize = 10.sp)
                } else {
                    Text("USING THE MOST", color = Color(0x99FFFFFF), fontSize = 8.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    val apps = (st.apps ?: emptyList()).sortedByDescending { it.kb }.take(7)
                    val max = apps.firstOrNull()?.kb?.coerceAtLeast(1L) ?: 1L
                    for (a in apps) {
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text((a.label ?: a.pkg ?: "App") + if (a.self) " (this home screen)" else "", color = TEXT, fontSize = 10.sp, maxLines = 1,
                                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Box(Modifier.width(60.dp).height(4.dp).background(Color.Transparent)) {
                                val w = (a.kb.toFloat() / max.toFloat()).coerceIn(0.03f, 1f)
                                Box(Modifier.fillMaxWidth(w).fillMaxHeight()
                                    .background(if (a.system) Color(0x59FFFFFF) else Color(state.accent), RoundedCornerShape(2.dp)))
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(MemStats.mb(a.kb), color = Color(0xBFF4F5F7), fontSize = 10.sp, modifier = Modifier.width(52.dp))
                        }
                    }
                }

                val foot = state.memNote ?: "OK closes background apps you aren't using · grey = Android itself"
                Spacer(Modifier.height(10.dp))
                Text(foot, color = if (state.memNote != null) Color(state.accent) else Color(0x80F4F5F7), fontSize = 9.sp)

                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    var freeFocused by remember { mutableStateOf(false) }
                    val freeModifier = Modifier
                            .focusRequester(firstFocus)
                            .onFocusChanged { freeFocused = it.isFocused }
                            .clickable { state.freeUpMemory() }
                    val freeContent: @Composable BoxScope.() -> Unit = {
                        Text("Free up memory", color = TEXT, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
                    }
                    ClassicSurface(freeModifier, 12.dp, state.style(12, 0.85f), freeFocused, content = freeContent)
                    var closeFocused by remember { mutableStateOf(false) }
                    val closeModifier = Modifier
                        .onFocusChanged { closeFocused = it.isFocused }
                        .clickable { state.hideMemPanel() }
                    val closeContent: @Composable BoxScope.() -> Unit = {
                        Text("Close", color = DIM, fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
                    }
                    ClassicSurface(closeModifier, 12.dp, state.style(12, 0.85f), closeFocused, content = closeContent)
                    LaunchedEffect(freeFocused, closeFocused) { state.memPanelFocused = freeFocused || closeFocused }
                }
            }
        }
        ClassicSurface(panelModifier, 20.dp, panelStyle, content = panelContent)
    }
}

@Composable
@OptIn(ExperimentalComposeUiApi::class)
internal fun GetStartedDialog(backdrop: GraphicsLayer, state: HomeState) {
    val launcherFocus = remember { FocusRequester() }
    val homeFocus = remember { FocusRequester() }
    val laterFocus = remember { FocusRequester() }
    val doneFocus = remember { FocusRequester() }
    LaunchedEffect(state.showGetStarted, state.getStartedVersion) {
        val f = when (state.getStartedInitial()) {
            "launcher" -> launcherFocus
            "homebutton" -> homeFocus
            else -> doneFocus
        }
        repeat(10) {
            delay(80)
            val requested = runCatching { f.requestFocus() }.isSuccess
            if (requested) return@LaunchedEffect
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xB3000000))
            .focusProperties { exit = { FocusRequester.Cancel } }
            .focusGroup(),
    ) {
        val panelModifier = Modifier.align(Alignment.Center).width(620.dp)
        val panelStyle = state.style(20, 0.65f)
        val panelContent: @Composable BoxScope.() -> Unit = {
            Column(Modifier.padding(24.dp)) {
                Text("Get started with MoraTV", color = TEXT, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                Spacer(Modifier.height(6.dp))
                Text("Two quick steps to make MoraTV your home screen.", color = DIM, fontSize = 12.sp)
                Spacer(Modifier.height(18.dp))
                SetupStep(backdrop, state, "1. Set as default launcher", "Make MoraTV your default home screen so the Home button opens MoraTV.",
                    "Set default launcher", state.isDefaultLauncher(), launcherFocus, state::setDefaultLauncher)
                Spacer(Modifier.height(10.dp))
                SetupStep(backdrop, state, "2. Set Home button", "Enable the Home button service so MoraTV opens reliably when you press Home.",
                    "Set Home button", state.isHomeButtonEnabled(), homeFocus, state::setHomeButton)
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
                    var laterFocused by remember { mutableStateOf(false) }
                    val laterModifier = Modifier
                        .focusRequester(laterFocus)
                        .onFocusChanged { laterFocused = it.isFocused }
                        .clickable { state.dismissGetStarted(false) }
                    val laterContent: @Composable BoxScope.() -> Unit = {
                        Text("Later", color = DIM, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp))
                    }
                    ClassicSurface(laterModifier, 12.dp, state.style(12, 0.85f), laterFocused, content = laterContent)
                    Spacer(Modifier.width(12.dp))
                    var doneFocused by remember { mutableStateOf(false) }
                    val doneModifier = Modifier
                        .focusRequester(doneFocus)
                        .onFocusChanged { doneFocused = it.isFocused }
                        .clickable { state.dismissGetStarted(true) }
                    val doneContent: @Composable BoxScope.() -> Unit = {
                        Text("Done", color = TEXT, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp))
                    }
                    ClassicSurface(doneModifier, 12.dp, state.style(12, 0.85f), doneFocused, content = doneContent)
                }
            }
        }
        ClassicSurface(panelModifier, 20.dp, panelStyle, content = panelContent)
    }
}

@Composable
private fun SetupStep(
    backdrop: GraphicsLayer,
    state: HomeState,
    title: String,
    body: String,
    button: String,
    completed: Boolean,
    focus: FocusRequester,
    action: () -> Unit,
) {
    val panelModifier = Modifier.fillMaxWidth()
    val panelStyle = state.style(14, 0.8f)
    val panelContent: @Composable BoxScope.() -> Unit = {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = TEXT, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                if (completed) {
                    Spacer(Modifier.width(8.dp))
                    IconGlyph(Icon.CHECK, Color(0xFF7BE0A0), Modifier.size(14.dp))
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(body, color = DIM, fontSize = 11.sp)
            Spacer(Modifier.height(10.dp))
            var focused by remember { mutableStateOf(false) }
            val buttonModifier = Modifier
                .focusRequester(focus)
                .onFocusChanged { focused = it.isFocused }
                .clickable(onClick = action)
            val buttonContent: @Composable BoxScope.() -> Unit = {
                Text(if (completed) "$button ✓" else button, color = if (completed) Color(0xFF7BE0A0) else TEXT,
                    fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp))
            }
            ClassicSurface(buttonModifier, 10.dp, state.style(10, 0.85f), focused, content = buttonContent)
        }
    }
    ClassicSurface(panelModifier, 14.dp, panelStyle, content = panelContent)
}

@Composable
internal fun AmbientCaption(state: HomeState) {
    val caption = state.ambientCaption ?: state.hero
    Box(
        Modifier
            .fillMaxSize()
            .padding(start = state.edge.dp, end = state.edge.dp, bottom = (32 + (state.edge - 48) / 2).dp),
        contentAlignment = Alignment.BottomStart
    ) {
        Column {
            if (!caption.logo.isNullOrEmpty()) {
                AsyncBmp(caption.logo, 420, "w500", ContentScale.Fit, Modifier.heightIn(max = 64.dp).widthIn(max = 420.dp))
            } else {
                Text(
                    caption.title,
                    color = TEXT,
                    fontSize = 31.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            val line = caption.line
            if (!line.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(line, color = DIM, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
