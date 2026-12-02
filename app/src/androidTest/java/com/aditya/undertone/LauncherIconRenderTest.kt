package com.aditya.undertone

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.util.Base64
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import kotlin.math.hypot

/**
 * Renders the real launcher icon with the platform's own drawable code and checks the foreground against the
 * 66 dp adaptive-icon safe zone. The picture is sent through logcat (tag "UndertoneIcon") as base64 PNG chunks.
 */
@RunWith(AndroidJUnit4::class)
class LauncherIconRenderTest {
    private val px = 4                       // pixels per dp
    private val canvasDp = 108
    private val visibleDp = 72               // the part of the 108 dp canvas the launcher can show
    private val safeDp = 66                  // the guaranteed-visible circle

    private fun log(s: String) = Log.i("UndertoneIcon", s)

    private fun layer(d: Drawable): Bitmap {
        val size = canvasDp * px
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, size, size)
        d.draw(Canvas(bmp))
        return bmp
    }

    @Test fun renderAndCheckTheIcon() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val icon = ctx.getDrawable(R.mipmap.ic_launcher)
        val round = ctx.getDrawable(R.mipmap.ic_launcher_round)
        assertTrue("ic_launcher must be adaptive, was $icon", icon is AdaptiveIconDrawable)
        assertTrue("ic_launcher_round must be adaptive, was $round", round is AdaptiveIconDrawable)
        icon as AdaptiveIconDrawable
        assertNotNull("monochrome layer present", icon.monochrome)

        val fg = layer(icon.foreground)
        val bg = layer(icon.background)

        // 1. Foreground bounds: every non-transparent pixel, as a distance from the canvas centre in dp.
        val size = canvasDp * px
        var minX = size; var minY = size; var maxX = -1; var maxY = -1
        var farthest = 0.0
        var lit = 0
        for (y in 0 until size) for (x in 0 until size) {
            if (Color.alpha(fg.getPixel(x, y)) > 8) {
                lit++
                minX = minOf(minX, x); maxX = maxOf(maxX, x); minY = minOf(minY, y); maxY = maxOf(maxY, y)
                farthest = maxOf(farthest, hypot(x + 0.5 - size / 2.0, y + 0.5 - size / 2.0))
            }
        }
        val farthestDp = farthest / px
        log("foreground lit pixels: $lit")
        log("foreground box (dp): x ${minX / px.toDouble()}..${(maxX + 1) / px.toDouble()}, y ${minY / px.toDouble()}..${(maxY + 1) / px.toDouble()}")
        log("foreground farthest point from centre: %.2f dp (safe-zone radius %d dp, outer mask radius %d dp)".format(farthestDp, safeDp / 2, visibleDp / 2))
        assertTrue("some gold must be drawn", lit > 1000)
        assertTrue("foreground reaches $farthestDp dp, safe radius is ${safeDp / 2}", farthestDp <= safeDp / 2.0)

        // colours really are the specified ones
        val centreBg = bg.getPixel(2, 2)
        assertEquals("background #0C0C12", 0xFF0C0C12.toInt(), centreBg)
        val goldPixel = (0 until size).flatMap { x -> (0 until size).map { y -> fg.getPixel(x, y) } }.first { Color.alpha(it) == 255 }
        assertEquals("foreground #E8C77A", 0xFFE8C77A.toInt(), goldPixel)

        // 2. A contact sheet: [108dp canvas + guides] [circle mask] [squircle mask] [themed monochrome]
        val visPx = visibleDp * px
        val off = (size - visPx) / 2
        val sheet = Bitmap.createBitmap(visPx * 3 + size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(sheet)
        c.drawColor(0xFF444444.toInt())

        // panel 1: the whole canvas, with the 72 dp mask window (white) and the 66 dp safe zone (red)
        c.drawBitmap(bg, 0f, 0f, null)
        c.drawBitmap(fg, 0f, 0f, null)
        val guide = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f }
        guide.color = Color.WHITE
        c.drawRect(off.toFloat(), off.toFloat(), (off + visPx).toFloat(), (off + visPx).toFloat(), guide)
        c.drawCircle(size / 2f, size / 2f, visPx / 2f, guide)
        guide.color = 0xFFFF4444.toInt()
        c.drawCircle(size / 2f, size / 2f, safeDp * px / 2f, guide)

        val circle = Path().apply { addCircle(visPx / 2f, visPx / 2f, visPx / 2f, Path.Direction.CW) }
        val squircle = Path().apply { addRoundRect(RectF(0f, 0f, visPx.toFloat(), visPx.toFloat()), visPx * 0.30f, visPx * 0.30f, Path.Direction.CW) }
        // panels 2 and 3 are placed in the strip to the right of panel 1; masks are in the 72 dp window
        c.save(); c.translate(size.toFloat(), 0f)
        c.translate(0f, off.toFloat()); c.save(); c.clipPath(circle); c.translate(-off.toFloat(), -off.toFloat()); c.drawBitmap(bg, 0f, 0f, null); c.drawBitmap(fg, 0f, 0f, null); c.restore()
        c.translate(visPx.toFloat(), 0f); c.save(); c.clipPath(squircle); c.translate(-off.toFloat(), -off.toFloat()); c.drawBitmap(bg, 0f, 0f, null); c.drawBitmap(fg, 0f, 0f, null); c.restore()
        // panel 4: themed (monochrome) icon: the mono layer tinted light on a dark tonal circle, as Android 13+ does
        c.translate(visPx.toFloat(), 0f); c.save(); c.clipPath(circle)
        c.drawColor(0xFF2B2630.toInt())
        c.translate(-off.toFloat(), -off.toFloat())
        val mono = icon.monochrome!!
        mono.setBounds(0, 0, size, size)
        mono.colorFilter = PorterDuffColorFilter(0xFFE8DEF8.toInt(), PorterDuff.Mode.SRC_IN)
        mono.draw(c)
        c.restore(); c.restore()

        val out = ByteArrayOutputStream()
        sheet.compress(Bitmap.CompressFormat.PNG, 100, out)
        val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        log("PNG bytes ${out.size()}, base64 length ${b64.length}, size ${sheet.width}x${sheet.height}")
        b64.chunked(3000).forEachIndexed { i, chunk -> log("PNGCHUNK $i $chunk") }
        log("PNGDONE")
    }
}
