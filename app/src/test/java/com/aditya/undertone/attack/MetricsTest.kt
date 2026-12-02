package com.aditya.undertone.attack

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.log10

class MetricsTest {
    private fun solid(w: Int, h: Int, argb: Int) = Raster(w, h, IntArray(w * h) { argb })

    @Test fun identicalImagesGiveInfinity() {
        val a = solid(4, 3, 0xFF336699.toInt())
        assertEquals(Double.POSITIVE_INFINITY, Metrics.psnr(a, a.copy())!!, 0.0)
    }

    @Test fun differenceOfOneOnEveryChannelIs20Log10Of255() {
        // MSE = 1, so PSNR = 10*log10(255^2 / 1) = 48.1308... dB
        val a = solid(5, 5, 0xFF646464.toInt())
        val b = solid(5, 5, 0xFF656565.toInt())
        assertEquals(20 * log10(255.0), Metrics.psnr(a, b)!!, 1e-9)
        assertEquals(48.1308, Metrics.psnr(a, b)!!, 1e-3)
    }

    @Test fun differenceOnOneChannelOnlyAveragesOverThreeChannels() {
        // Only red differs by 1: MSE = 1/3, PSNR = 10*log10(255^2 * 3) = 52.9019... dB
        val a = solid(3, 3, 0xFF646464.toInt())
        val b = solid(3, 3, 0xFF656464.toInt())
        assertEquals(10 * log10(255.0 * 255.0 * 3), Metrics.psnr(a, b)!!, 1e-9)
        assertEquals(52.9019, Metrics.psnr(a, b)!!, 1e-3)
    }

    @Test fun largerErrorsGiveLowerPsnr() {
        val a = solid(4, 4, 0xFF808080.toInt())
        val small = Metrics.psnr(a, solid(4, 4, 0xFF818181.toInt()))!!
        val big = Metrics.psnr(a, solid(4, 4, 0xFF909090.toInt()))!!
        assertTrue(big < small)
    }

    @Test fun differentSizesGiveNull() {
        assertNull(Metrics.psnr(solid(4, 4, 0), solid(4, 5, 0)))
        assertNull(Metrics.psnr(solid(4, 4, 0), solid(3, 4, 0)))
    }

    @Test fun alphaIsIgnored() {
        val a = solid(2, 2, 0xFF123456.toInt())
        val b = solid(2, 2, 0x80123456.toInt())
        assertEquals(Double.POSITIVE_INFINITY, Metrics.psnr(a, b)!!, 0.0)
    }
}
