package com.aditya.undertone.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.aditya.undertone.ui.theme.GlowPlum
import com.aditya.undertone.ui.theme.GlowRose
import com.aditya.undertone.ui.theme.GlowViolet
import com.aditya.undertone.ui.theme.Ink
import kotlin.math.max
import kotlin.math.roundToInt

/** The recorded background layer that glass surfaces blur behind themselves (API 31+). */
val LocalGlassBackdrop = staticCompositionLocalOf<GraphicsLayer?> { null }

val GlassShape = RoundedCornerShape(24.dp)

/** Backdrop blur needs RenderEffect, which exists from Android 12 (API 31). */
private val supportsBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/**
 * Deep ink with soft radial glows. It is recorded into [layer] so [GlassSurface]s can draw a
 * blurred copy of the part of it that lies behind them.
 */
@Composable
fun GlassBackground(layer: GraphicsLayer, modifier: Modifier = Modifier) {
    Box(
        modifier.fillMaxSize().drawBehind {
            layer.record {
                drawRect(Ink)
                val reach = max(size.width, size.height)
                drawRect(
                    Brush.radialGradient(
                        listOf(GlowViolet.copy(alpha = 0.55f), Color.Transparent),
                        center = Offset(size.width * 0.12f, size.height * 0.08f),
                        radius = reach * 0.75f,
                    ),
                )
                drawRect(
                    Brush.radialGradient(
                        listOf(GlowRose.copy(alpha = 0.42f), Color.Transparent),
                        center = Offset(size.width * 0.95f, size.height * 0.5f),
                        radius = reach * 0.6f,
                    ),
                )
                drawRect(
                    Brush.radialGradient(
                        listOf(GlowPlum.copy(alpha = 0.6f), Color.Transparent),
                        center = Offset(size.width * 0.15f, size.height * 0.98f),
                        radius = reach * 0.65f,
                    ),
                )
            }
            drawLayer(layer)
        },
    )
}

/** Draws a blurred copy of [backdrop] (positioned in window coordinates) behind this node. */
@Composable
private fun Modifier.glassBackdrop(backdrop: GraphicsLayer?): Modifier {
    if (!supportsBlur || backdrop == null) return this
    val blurLayer = rememberGraphicsLayer()
    val blurEffect = remember { BlurEffect(64f, 64f, TileMode.Clamp) }
    // Hand the effect to the layer. SideEffect runs before the frame is drawn, and assigning the same
    // object again on a later recomposition changes nothing.
    SideEffect { blurLayer.renderEffect = blurEffect }
    var origin by remember { mutableStateOf(Offset.Zero) }
    return this
        .onGloballyPositioned { origin = it.positionInRoot() }
        .drawBehind {
            blurLayer.record(size = IntSize(size.width.roundToInt(), size.height.roundToInt())) {
                translate(-origin.x, -origin.y) { drawLayer(backdrop) }
            }
            drawLayer(blurLayer)
        }
}

/**
 * Frosted glass: translucent white fill, top-lit hairline border, faint inner highlight and
 * (API 31+) a blurred copy of the background behind it. On API 26-30 there is no blur and the
 * fill is slightly stronger to keep text legible.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = GlassShape,
    fill: Color? = null,
    backdrop: GraphicsLayer? = LocalGlassBackdrop.current,
    content: @Composable BoxScope.() -> Unit,
) {
    val fillColor = fill ?: Color.White.copy(alpha = if (supportsBlur) 0.09f else 0.13f)
    Box(
        modifier
            .clip(shape)
            .glassBackdrop(backdrop)
            .background(fillColor)
            .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.07f), Color.Transparent)))
            .border(
                1.dp,
                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.25f), Color.White.copy(alpha = 0.04f))),
                shape,
            ),
        content = content,
    )
}
