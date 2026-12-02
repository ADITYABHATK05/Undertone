package com.aditya.undertone.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import com.aditya.undertone.ui.theme.Ink

@Composable
fun UndertoneApp() {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    // bgLayer: just the ambient background (what cards blur behind themselves).
    // contentLayer: background + screens (what the floating nav pill and toast blur).
    val bgLayer = rememberGraphicsLayer()
    val contentLayer = rememberGraphicsLayer()
    val statusInset = remember { mutableStateOf(0.dp) }

    // Same Activity-scoped instances the screens use; only their status is read here.
    val hideVm: HideViewModel = viewModel()
    val revealVm: RevealViewModel = viewModel()
    val attackVm: AttackViewModel = viewModel()

    // No Scaffold/Surface supplies a default content colour any more, so set it here;
    // otherwise Text without an explicit colour renders black on the dark background.
    CompositionLocalProvider(
        LocalGlassBackdrop provides bgLayer,
        LocalStatusInset provides statusInset,
        LocalContentColor provides MaterialTheme.colorScheme.onBackground,
    ) {
        Box(Modifier.fillMaxSize().background(Ink)) {
            Box(
                Modifier.fillMaxSize().drawWithContent {
                    contentLayer.record { this@drawWithContent.drawContent() }
                    drawLayer(contentLayer)
                },
            ) {
                GlassBackground(bgLayer)
                // Keep content out of display cutouts and side system bars in landscape.
                Column(
                    Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
                ) {
                    AppHeader()
                    Box(Modifier.weight(1f)) {
                        AnimatedContent(
                            targetState = tab,
                            transitionSpec = {
                                val dir = if (targetState > initialState) 1 else -1
                                (fadeIn(tween(240, delayMillis = 60)) + slideInHorizontally(tween(300)) { it / 14 * dir }) togetherWith
                                    (fadeOut(tween(120)) + slideOutHorizontally(tween(300)) { -it / 14 * dir })
                            },
                            label = "tabs",
                        ) { current ->
                            when (current) {
                                0 -> HideScreen()
                                1 -> RevealScreen()
                                else -> AttackScreen()
                            }
                        }
                    }
                }
            }
            val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            GlassNavPill(
                selected = tab,
                onSelect = { tab = it },
                backdrop = contentLayer,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = NavPillBottomMargin),
            )
            // One shared position for every status message: directly above the nav pill.
            StatusToastHost(
                tab = tab,
                status = when (tab) {
                    0 -> hideVm.status
                    1 -> revealVm.status
                    else -> attackVm.status
                },
                showSuccess = tab == 0,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = navInset + NavPillBottomMargin + NavPillHeight + FloatGap),
            )
        }
    }
}

private const val ERROR_TOAST_MILLIS = 6000L

/** Shows the current tab's status above the nav pill and reports its height so screens can scroll clear of it. */
@Composable
private fun StatusToastHost(
    tab: Int,
    status: Status,
    showSuccess: Boolean,
    modifier: Modifier = Modifier,
) {
    var dismissed by remember(tab) { mutableStateOf<Status?>(null) }
    // A new attempt always passes through Working, so an identical repeat error shows again.
    LaunchedEffect(status) {
        when (status) {
            Status.Idle, is Status.Working -> dismissed = null
            is Status.Success -> {
                delay(8000)
                dismissed = status
            }
            is Status.Error -> {
                // Auto-dismiss so an error never stays on top of the controls; a tap dismisses it sooner.
                delay(ERROR_TOAST_MILLIS)
                dismissed = status
            }
        }
    }
    val visible = status !is Status.Idle && status != dismissed && (showSuccess || status !is Status.Success)
    var shown by remember(tab) { mutableStateOf<Status>(Status.Idle) }
    if (visible) shown = status

    // Keep the toast to a small part of the screen: at most ~22% of the height (72-140 dp).
    val maxToastHeight = (LocalConfiguration.current.screenHeightDp * 0.22f).dp.coerceIn(72.dp, 140.dp)
    val inset = LocalStatusInset.current
    val density = LocalDensity.current
    var heightPx by remember { mutableStateOf(0) }
    inset.value = if (visible) with(density) { heightPx.toDp() } + FloatGap else 0.dp

    val soft = spring<Float>(stiffness = Spring.StiffnessMediumLow)
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(soft) +
            scaleIn(spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow), initialScale = 0.92f) +
            expandVertically(spring(stiffness = Spring.StiffnessMediumLow)),
        exit = fadeOut() + shrinkVertically(),
        modifier = modifier,
    ) {
        StatusToast(
            shown,
            Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(horizontal = 20.dp)
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .onSizeChanged { heightPx = it.height },
            maxHeight = maxToastHeight,
            onDismiss = { dismissed = shown },
        )
    }
}

/** Icon and wordmark as one lockup: same 24 size, semibold weight, centred on one line. */
@Composable
private fun AppHeader() {
    Row(
        Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        Icon(
            Icons.Filled.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            "Undertone",
            // Trim the line box so the glyphs, not the font's ascent/descent padding, are centred.
            style = MaterialTheme.typography.headlineMedium.copy(
                fontSize = 24.sp,
                lineHeight = 24.sp,
                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
            ),
            maxLines = 1,
        )
    }
}

private val SelectedWidth = 128.dp
private val UnselectedWidth = 60.dp
private val ItemHeight = 52.dp

/** Floating glass pill; the gold indicator springs between tabs and only the selected tab shows its label. */
@Composable
private fun GlassNavPill(selected: Int, onSelect: (Int) -> Unit, backdrop: GraphicsLayer, modifier: Modifier = Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    GlassSurface(modifier, shape = RoundedCornerShape(32.dp), backdrop = backdrop) {
        Box(Modifier.padding(6.dp)) {
            val indicatorX by animateDpAsState(
                UnselectedWidth * selected,
                spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow),
                label = "indicatorX",
            )
            Box(
                Modifier
                    .offset(x = indicatorX)
                    .size(SelectedWidth, ItemHeight)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.18f))
                    .border(1.dp, accent.copy(alpha = 0.45f), CircleShape),
            )
            Row {
                NavItem(Icons.Filled.EnhancedEncryption, "Hide", selected == 0) { onSelect(0) }
                NavItem(Icons.Filled.LockOpen, "Reveal", selected == 1) { onSelect(1) }
                NavItem(Icons.Filled.Bolt, "Attack", selected == 2) { onSelect(2) }
            }
        }
    }
}

@Composable
private fun NavItem(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    val width by animateDpAsState(
        if (selected) SelectedWidth else UnselectedWidth,
        spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow),
        label = "itemWidth",
    )
    val tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier
            .width(width)
            .height(ItemHeight)
            .clip(CircleShape)
            .selectable(
                selected = selected,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            )
            .semantics { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        AnimatedVisibility(
            visible = selected,
            enter = fadeIn() + expandHorizontally(),
            exit = fadeOut() + shrinkHorizontally(),
        ) {
            Text(
                label,
                Modifier.padding(start = 8.dp),
                style = MaterialTheme.typography.labelLarge,
                color = tint,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}
