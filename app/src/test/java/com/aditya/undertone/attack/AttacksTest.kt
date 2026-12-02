package com.aditya.undertone.attack

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class AttacksTest {
    private fun noisy(w: Int, h: Int, seed: Int = 1): Raster {
        val rnd = Random(seed)
        return Raster(w, h, IntArray(w * h) { (0xFF shl 24) or rnd.nextInt(0x1000000) })
    }

    /** A gradient, so that resampling visibly changes it. */
    private fun gradient(w: Int, h: Int) =
        Raster(w, h, IntArray(w * h) { i -> (0xFF shl 24) or (((i % w) * 255 / w) shl 16) or (((i / w) * 255 / h) shl 8) or 0x40 })

    private fun channel(p: Int, shift: Int) = (p shr shift) and 0xFF

    // ---- parameter mapping ----

    @Test fun intensityMapsToDocumentedParameters() {
        assertEquals(100, Attacks.jpegQuality(0.0))
        assertEquals(5, Attacks.jpegQuality(1.0))
        assertEquals(0.0, Attacks.cropFraction(0.0), 0.0)
        assertEquals(0.30, Attacks.cropFraction(1.0), 1e-12)
        assertEquals(1.0, Attacks.resizeScale(0.0), 0.0)
        assertEquals(0.25, Attacks.resizeScale(1.0), 1e-12)
        assertEquals(0, Attacks.blurRadius(0.0))
        assertEquals(6, Attacks.blurRadius(1.0))
        assertEquals(0, Attacks.noiseAmplitude(0.0))
        assertEquals(32, Attacks.noiseAmplitude(1.0))
    }

    @Test fun intensityIsClamped() {
        assertEquals(5, Attacks.jpegQuality(7.0))
        assertEquals(100, Attacks.jpegQuality(-3.0))
        assertEquals(100, Attacks.jpegQuality(Double.NaN))
    }

    // ---- crop ----

    @Test fun cropDimensions() {
        assertEquals(100 to 80, Attacks.croppedSize(100, 80, 0.0))
        assertEquals(85 to 68, Attacks.croppedSize(100, 80, 0.5))
        assertEquals(70 to 56, Attacks.croppedSize(100, 80, 1.0))
        val r = Attacks.crop(noisy(100, 80), 1.0)
        assertEquals(70, r.width)
        assertEquals(56, r.height)
        assertEquals(70 * 56, r.pixels.size)
    }

    @Test fun cropRemovesFromTheEdgesAndKeepsTheCentre() {
        val src = gradient(100, 80)
        val r = Attacks.crop(src, 1.0)                 // 30 px of width, 24 px of height removed
        val left = (100 - 70) / 2
        val top = (80 - 56) / 2
        assertEquals(src.pixels[top * 100 + left], r.pixels[0])
        assertEquals(src.pixels[(top + 55) * 100 + left + 69], r.pixels[55 * 70 + 69])
    }

    @Test fun cropAtZeroIsAnExactCopy() {
        val src = noisy(20, 10)
        val r = Attacks.crop(src, 0.0)
        assertArrayEquals(src.pixels, r.pixels)
        assertFalse(r.pixels === src.pixels)
    }

    @Test fun cropNeverProducesAnEmptyImage() {
        val r = Attacks.crop(noisy(2, 2), 1.0)
        assertTrue(r.width >= 1 && r.height >= 1)
    }

    // ---- resize ----

    @Test fun resizeTargetSizes() {
        assertEquals(100 to 80, Attacks.resizeTarget(100, 80, 0.0))
        assertEquals(25 to 20, Attacks.resizeTarget(100, 80, 1.0))
        assertEquals(63 to 50, Attacks.resizeTarget(100, 80, 0.5))      // 62.5 -> 63, 50.0
    }

    @Test fun resizeKeepsTheOriginalSizeButChangesThePixelGrid() {
        val src = gradient(100, 80)
        val r = Attacks.resize(src, 1.0)
        assertEquals(100, r.width)
        assertEquals(80, r.height)
        assertFalse(src.pixels.contentEquals(r.pixels))
    }

    @Test fun resizeAtZeroIsAnExactCopy() {
        val src = noisy(40, 30)
        assertArrayEquals(src.pixels, Attacks.resize(src, 0.0).pixels)
    }

    @Test fun resizeOfAFlatImageStaysFlat() {
        val flat = Raster(20, 20, IntArray(400) { 0xFF4080C0.toInt() })
        assertArrayEquals(flat.pixels, Attacks.resize(flat, 1.0).pixels)
    }

    // ---- blur ----

    @Test fun boxBlurOfAnImpulseSpreadsItOverThreePixels() {
        // R channel: [0, 0, 255, 0, 0], radius 1 -> window of 3 with clamped ends
        val px = IntArray(5) { (0xFF shl 24) or (if (it == 2) 255 shl 16 else 0) }
        val out = Attacks.blur(Raster(5, 1, px), 1.0 / 6)        // intensity 1/6 -> radius 1
        assertEquals(listOf(0, 85, 85, 85, 0), out.pixels.map { channel(it, 16) })
        assertTrue(out.pixels.all { channel(it, 8) == 0 && channel(it, 0) == 0 && channel(it, 24) == 0xFF })
    }

    @Test fun boxBlurKeepsAFlatImageFlat() {
        val flat = Raster(9, 7, IntArray(63) { 0xFF102030.toInt() })
        assertArrayEquals(flat.pixels, Attacks.blur(flat, 1.0).pixels)
    }

    @Test fun boxBlurIsSeparableAcrossBothAxes() {
        // A single bright pixel in the middle of a 7x7 image becomes a 3x3 block at radius 1.
        val px = IntArray(49) { 0xFF000000.toInt() }
        px[3 * 7 + 3] = 0xFF000000.toInt() or (90 shl 16)
        val out = Attacks.blur(Raster(7, 7, px), 1.0 / 6)
        for (y in 0 until 7) for (x in 0 until 7) {
            val inBlock = abs(x - 3) <= 1 && abs(y - 3) <= 1
            assertEquals("($x,$y)", if (inBlock) 10 else 0, channel(out.pixels[y * 7 + x], 16))   // 90 / 9
        }
    }

    @Test fun boxBlurAtZeroIsAnExactCopy() {
        val src = noisy(12, 12)
        assertArrayEquals(src.pixels, Attacks.blur(src, 0.0).pixels)
    }

    @Test fun boxBlurChangesANoisyImageAtFullIntensity() {
        val src = noisy(30, 30)
        assertFalse(src.pixels.contentEquals(Attacks.blur(src, 1.0).pixels))
    }

    // ---- noise ----

    @Test fun noiseIsReproducibleForTheSameSeed() {
        val src = noisy(16, 16)
        assertArrayEquals(Attacks.noise(src, 0.5, seed = 7).pixels, Attacks.noise(src, 0.5, seed = 7).pixels)
        assertFalse(Attacks.noise(src, 0.5, seed = 7).pixels.contentEquals(Attacks.noise(src, 0.5, seed = 8).pixels))
    }

    @Test fun noiseStaysWithinTheAmplitudeAndLeavesAlphaAlone() {
        val src = Raster(20, 20, IntArray(400) { 0xFF808080.toInt() })
        val out = Attacks.noise(src, 1.0)
        var maxDiff = 0
        for (i in src.pixels.indices) {
            assertEquals(0xFF, channel(out.pixels[i], 24))
            for (shift in intArrayOf(16, 8, 0)) maxDiff = maxOf(maxDiff, abs(channel(out.pixels[i], shift) - 0x80))
        }
        assertTrue("max diff $maxDiff", maxDiff in 1..32)
    }

    @Test fun noiseClampsAtTheEndsOfTheRange() {
        val black = Raster(10, 10, IntArray(100) { 0xFF000000.toInt() })
        val white = Raster(10, 10, IntArray(100) { 0xFFFFFFFF.toInt() })
        assertTrue(Attacks.noise(black, 1.0).pixels.all { channel(it, 16) in 0..32 })
        assertTrue(Attacks.noise(white, 1.0).pixels.all { channel(it, 16) in 223..255 })
    }

    @Test fun noiseAtZeroIsAnExactCopy() {
        val src = noisy(8, 8)
        assertArrayEquals(src.pixels, Attacks.noise(src, 0.0).pixels)
    }

    // ---- describe / dispatch ----

    @Test fun describeShowsTheConcreteParameter() {
        assertEquals("JPEG quality 100", AttackType.JPEG.describe(0.0))
        assertEquals("JPEG quality 5", AttackType.JPEG.describe(1.0))
        assertEquals("Crop 30% of width and height", AttackType.CROP.describe(1.0))
        assertEquals("Scale to 25% and back", AttackType.RESIZE.describe(1.0))
        assertEquals("Box blur radius 6 px", AttackType.BLUR.describe(1.0))
        assertEquals("Noise ±32 per channel", AttackType.NOISE.describe(1.0))
    }

    @Test fun applyPassesTheJpegQualityToTheCodec() {
        var seen = -1
        val codec = JpegCodec { r, q -> seen = q; r.copy() }
        Attacks.apply(AttackType.JPEG, noisy(4, 4), 1.0, codec)
        assertEquals(5, seen)
        Attacks.apply(AttackType.JPEG, noisy(4, 4), 0.0, codec)
        assertEquals(100, seen)
    }

    @Test(expected = IllegalArgumentException::class)
    fun jpegWithoutACodecIsRejected() {
        Attacks.apply(AttackType.JPEG, noisy(4, 4), 0.5, null)
    }

    @Test fun attacksNeverModifyTheirInput() {
        val src = noisy(24, 24)
        val before = src.pixels.copyOf()
        for (t in AttackType.entries) {
            if (t != AttackType.JPEG) Attacks.apply(t, src, 1.0)
        }
        assertArrayEquals(before, src.pixels)
        assertNotEquals(0, before.size)
    }
}
