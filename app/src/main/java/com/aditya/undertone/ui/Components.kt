package com.aditya.undertone.ui

import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aditya.undertone.ui.theme.GoldWarn
import com.aditya.undertone.ui.theme.OffWhite
import androidx.compose.foundation.shape.RoundedCornerShape

/** Floating nav pill: 52 dp items + 6 dp padding on each side. */
val NavPillHeight = 64.dp
val NavPillBottomMargin = 16.dp

/** Space between stacked floating elements (content > toast > nav pill). */
val FloatGap = 12.dp

/** Same inset from the hero image corners for every overlaid pill, on both screens. */
val HeroInset = 14.dp

/** Height the status toast currently occupies above the nav pill; screens add it as scroll padding. */
val LocalStatusInset = staticCompositionLocalOf<MutableState<Dp>> { error("LocalStatusInset not provided") }

private val ButtonShape = RoundedCornerShape(16.dp)
private val PillShape = RoundedCornerShape(50)

/** Small heading inside a glass section. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** The chip used for every single-choice option (attack type, hiding mode). */
@Composable
fun OptionChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelLarge) },
        shape = RoundedCornerShape(12.dp),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Color.Transparent,
            labelColor = scheme.onSurface,
            selectedContainerColor = scheme.primaryContainer,
            selectedLabelColor = scheme.onPrimaryContainer,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = scheme.outlineVariant,
            selectedBorderColor = scheme.primary.copy(alpha = 0.5f),
        ),
    )
}

/** Scrollable, keyboard-aware, width-limited column shared by both screens. */
@Composable
fun ScreenColumn(content: @Composable ColumnScope.() -> Unit) {
    // Room so the last item can scroll fully above the floating nav pill (and the toast, if shown).
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val toastInset by animateDpAsState(
        LocalStatusInset.current.value,
        spring(stiffness = Spring.StiffnessMediumLow),
        label = "toastInset",
    )
    val bottomClearance = navInset + NavPillBottomMargin + NavPillHeight + 16.dp + toastInset
    val scroll = rememberScrollState()
    Box(Modifier.fillMaxSize().topScrollFade(scroll), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .imePadding()
                .verticalScroll(scroll)
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = bottomClearance),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            content = content,
        )
    }
}

/**
 * Fades the top edge of scrolling content just under the header so it doesn't end in a hard line.
 * The fade is off at scroll position 0 (so the first item isn't dimmed) and grows over the first 48 px.
 */
private fun Modifier.topScrollFade(scroll: ScrollState, fadeHeight: Dp = 28.dp): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val strength = (scroll.value / 48f).coerceIn(0f, 1f)
            if (strength > 0f) {
                val h = fadeHeight.toPx()
                drawRect(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 1f - strength),
                        1f to Color.Black,
                        endY = h,
                    ),
                    size = Size(size.width, h),
                    blendMode = BlendMode.DstIn,
                )
            }
        }

/** Cover image hero with an empty-state placeholder. [overlay] is drawn on top of the image. */
@Composable
fun ImageHero(
    uri: Uri?,
    emptyTitle: String,
    emptyHint: String,
    changeLabel: String,
    onClick: () -> Unit,
    maxHeight: Dp = 260.dp,
    overlay: @Composable BoxScope.() -> Unit = {},
) {
    val resolver = LocalContext.current.contentResolver
    // Shorter in landscape so the hero doesn't swallow the screen.
    val height = (LocalConfiguration.current.screenHeightDp * 0.34f).dp.coerceIn(150.dp, maxHeight)
    val thumb: ImageBitmap? by produceState<ImageBitmap?>(null, uri) {
        value = null
        if (uri != null) value = loadThumbnail(resolver, uri)
    }
    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .clip(GlassShape)
            .clickable(onClick = onClick),
    ) {
        val bmp = thumb
        if (uri == null) {
            GlassSurface(Modifier.fillMaxSize()) {
                Column(
                    Modifier.align(Alignment.Center).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        Icons.Filled.AddPhotoAlternate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(40.dp),
                    )
                    Text(emptyTitle, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                    Text(
                        emptyHint,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.06f)))
            if (bmp != null) {
                Image(bmp, contentDescription = "Selected image", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                CircularProgressIndicator(Modifier.align(Alignment.Center).size(28.dp), strokeWidth = 3.dp)
            }
            // Scrim so overlaid pills stay legible on bright images.
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.5f)),
                ),
            )
            Box(
                Modifier.fillMaxSize().border(
                    1.dp,
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.25f), Color.White.copy(alpha = 0.04f))),
                    GlassShape,
                ),
            )
            GlassSurface(
                Modifier.align(Alignment.TopEnd).padding(HeroInset),
                shape = PillShape,
                fill = Color.Black.copy(alpha = 0.38f),
                backdrop = null,
            ) {
                Text(
                    changeLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = OffWhite,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
            overlay()
        }
    }
}

/** Glass pill shown over the hero: fills as the message grows; gold near the limit, rose past it. */
@Composable
fun CapacityPill(used: Int, max: Int, modifier: Modifier = Modifier) {
    val fraction = if (max <= 0) 1f else used.toFloat() / max
    val target = when {
        fraction > 1f -> MaterialTheme.colorScheme.error
        fraction >= 0.85f -> GoldWarn
        else -> MaterialTheme.colorScheme.primary
    }
    val color by animateColorAsState(target, label = "capacityColor")
    val progress by animateFloatAsState(
        fraction.coerceIn(0f, 1f),
        spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMediumLow),
        label = "capacityProgress",
    )
    GlassSurface(modifier, shape = PillShape, fill = Color.Black.copy(alpha = 0.4f), backdrop = null) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CircularProgressIndicator(
                progress = { progress },
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = color,
                trackColor = Color.White.copy(alpha = 0.2f),
            )
            Text(
                "${(fraction * 100).toInt().coerceAtMost(999)}% of capacity",
                style = MaterialTheme.typography.labelLarge,
                color = OffWhite,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun glassFieldColors() = TextFieldDefaults.colors(
    focusedContainerColor = Color.Transparent,
    unfocusedContainerColor = Color.Transparent,
    disabledContainerColor = Color.Transparent,
    errorContainerColor = Color.Transparent,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
    disabledIndicatorColor = Color.Transparent,
    errorIndicatorColor = Color.Transparent,
    cursorColor = MaterialTheme.colorScheme.primary,
    focusedLabelColor = MaterialTheme.colorScheme.primary,
    unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
    errorLabelColor = MaterialTheme.colorScheme.error,
)

@Composable
fun PassphraseField(value: String, onChange: (String) -> Unit) {
    var visible by remember { mutableStateOf(false) }
    TextField(
        value = value,
        onValueChange = onChange,
        label = { Text("Passphrase") },
        singleLine = true,
        colors = glassFieldColors(),
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    contentDescription = if (visible) "Hide passphrase" else "Show passphrase",
                )
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
fun MessageField(value: String, onChange: (String) -> Unit, isError: Boolean) {
    TextField(
        value = value,
        onValueChange = onChange,
        label = { Text("Secret message") },
        minLines = 4,
        isError = isError,
        colors = glassFieldColors(),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
fun PrimaryActionButton(text: String, loading: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) 0.97f else 1f,
        spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium),
        label = "pressScale",
    )
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        interactionSource = interaction,
        shape = ButtonShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = accent,
            contentColor = onAccent,
            // While working the button keeps its accent look; otherwise disabled is muted glass.
            disabledContainerColor = if (loading) accent.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.08f),
            disabledContentColor = if (loading) onAccent else Color.White.copy(alpha = 0.35f),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = onAccent)
            Text("Working…", Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleMedium)
        } else {
            Text(text, style = MaterialTheme.typography.titleMedium)
        }
    }
}

/** A quieter companion to [PrimaryActionButton]: gold outline and label, same shape, no fill. */
@Composable
fun SecondaryActionButton(text: String, icon: ImageVector, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        shape = ButtonShape,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary),
        modifier = Modifier.fillMaxWidth().height(52.dp),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Text(text, Modifier.padding(start = 10.dp), style = MaterialTheme.typography.titleMedium)
    }
}

/**
 * The one status style used everywhere. Shown by the toast host above the nav pill; tapping a
 * finished (success/error) message dismisses it.
 */
@Composable
fun StatusToast(status: Status, modifier: Modifier = Modifier, maxHeight: Dp = 120.dp, onDismiss: () -> Unit = {}) {
    val dismissable = status is Status.Success || status is Status.Error
    val tap = if (dismissable) Modifier.clickable(onClick = onDismiss) else Modifier
    Box(modifier.then(tap)) {
        when (status) {
            Status.Idle -> Unit
            is Status.Working -> PillBody(null, status.message, MaterialTheme.colorScheme.primary, maxHeight, working = true)
            is Status.Success -> PillBody(Icons.Filled.CheckCircle, status.message, MaterialTheme.colorScheme.primary, maxHeight)
            is Status.Error -> PillBody(Icons.Filled.Error, status.message, MaterialTheme.colorScheme.error, maxHeight)
        }
    }
}

@Composable
private fun PillBody(
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    message: String,
    tone: Color,
    maxHeight: Dp,
    working: Boolean = false,
) {
    // 14 dp padding top and bottom + 20 dp per bodyMedium line: cap the lines so the toast stays within maxHeight.
    val maxLines = ((maxHeight.value - 28f) / 20f).toInt().coerceAtLeast(1)
    GlassSurface(
        Modifier.fillMaxWidth().heightIn(max = maxHeight),
        shape = RoundedCornerShape(20.dp),
        fill = tone.copy(alpha = 0.14f),
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (working) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = tone)
            } else if (icon != null) {
                Icon(icon, contentDescription = null, tint = tone)
            }
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                color = OffWhite,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
