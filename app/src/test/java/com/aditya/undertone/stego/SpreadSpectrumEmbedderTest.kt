package com.aditya.undertone.stego

import com.aditya.undertone.attack.BitErrorDiagnostic
import com.aditya.undertone.attack.Metrics
import com.aditya.undertone.attack.Raster
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SpreadSpectrumEmbedderTest {
    private val cover = BitErrorDiagnostic.defaultCover()
    private fun payload(n: Int, seed: Int = 1) = Random(seed).nextBytes(n)

    @Test fun roundTripAtZeroAttack() {
        val data = payload(70)
        for (p in listOf(
            SpreadSpectrumEmbedder.Params(),
            SpreadSpectrumEmbedder.Params(coefficients = listOf(1 to 1, 0 to 2)),
            SpreadSpectrumEmbedder.Params(amplitude = 24.0, coefficients = listOf(2 to 1, 1 to 2)),
        )) {
            val stego = SpreadSpectrumEmbedder.embed(cover.pixels, cover.width, cover.height, data, p)
            assertArrayEquals(data, SpreadSpectrumEmbedder.extract(stego, cover.width, cover.height, 70, p))
        }
    }

    @Test fun defaultAmplitudeStaysNearThirtyNineDecibels() {
        val stego = SpreadSpectrumEmbedder.embed(cover.pixels, cover.width, cover.height, payload(70))
        val psnr = Metrics.psnr(cover, Raster(cover.width, cover.height, stego))!!
        assertTrue("psnr=$psnr", psnr > 38.0)
    }

    @Test fun wrongChipKeyGivesGarbage() {
        val data = payload(70, 3)
        val stego = SpreadSpectrumEmbedder.embed(cover.pixels, cover.width, cover.height, data)
        val wrong = SpreadSpectrumEmbedder.extract(
            stego, cover.width, cover.height, 70, SpreadSpectrumEmbedder.Params(chipSeed = 42L),
        )
        var wrongBits = 0
        for (i in data.indices) wrongBits += Integer.bitCount((data[i].toInt() xor wrong[i].toInt()) and 0xFF)
        assertTrue("wrong bits: $wrongBits of 560", wrongBits in 150..410)
    }
}
