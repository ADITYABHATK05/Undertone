package com.aditya.undertone.stego

import com.aditya.undertone.attack.BitErrorDiagnostic
import com.aditya.undertone.attack.Metrics
import com.aditya.undertone.attack.Raster
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class DctEmbedderTest {
    private val cover = BitErrorDiagnostic.defaultCover()           // 600 x 800
    private fun payload(n: Int, seed: Int = 1) = Random(seed).nextBytes(n)

    /** Mid-range random colours, so nothing clips at 0 or 255. */
    private fun midRangeCover(w: Int, h: Int, seed: Int = 3): Raster {
        val r = Random(seed)
        return Raster(w, h, IntArray(w * h) { (0xFF shl 24) or ((40 + r.nextInt(176)) shl 16) or ((40 + r.nextInt(176)) shl 8) or (40 + r.nextInt(176)) })
    }

    private fun embed(c: Raster, data: ByteArray, p: DctEmbedder.Params = DctEmbedder.Params()) =
        DctEmbedder.embed(c.pixels, c.width, c.height, data, p)

    private fun extract(px: IntArray, c: Raster, n: Int, p: DctEmbedder.Params = DctEmbedder.Params()) =
        DctEmbedder.extract(px, c.width, c.height, n, p)

    // ---- QIM round trip at 0% attack ----

    @Test fun roundTripOnTheTestPattern() {
        val data = payload(70)
        assertArrayEquals(data, extract(embed(cover, data), cover, 70))
    }

    @Test fun roundTripOnRandomMidRangeImagesOfSeveralSizes() {
        for ((w, h, n) in listOf(Triple(128, 128, 16), Triple(256, 200, 40), Triple(100, 50, 5))) {
            val c = midRangeCover(w, h)
            val data = payload(n, seed = w)
            assertArrayEquals("$w x $h", data, extract(embed(c, data), c, n))
        }
    }

    @Test fun roundTripForAllZeroAllOnesAndRandomPayloads() {
        for (data in listOf(ByteArray(40), ByteArray(40) { 0xFF.toByte() }, payload(40, 5))) {
            assertArrayEquals(data, extract(embed(cover, data), cover, 40))
        }
    }

    @Test fun softDecodingAlsoRoundTrips() {
        val p = DctEmbedder.Params(soft = true)
        val data = payload(70, 9)
        assertArrayEquals(data, extract(embed(cover, data, p), cover, 70, p))
    }

    @Test fun otherStepsAndCoefficientPairsRoundTrip() {
        val data = payload(30, 11)
        for (p in listOf(
            DctEmbedder.Params(step = 32.0),
            DctEmbedder.Params(step = 96.0),
            DctEmbedder.Params(coefficients = listOf(2 to 1, 1 to 2)),
            DctEmbedder.Params(coefficients = listOf(1 to 1, 0 to 2)),
        )) {
            assertArrayEquals(data, extract(embed(cover, data, p), cover, 30, p))
        }
    }

    // ---- what embedding does to the image ----

    @Test fun embeddingKeepsTheSizeAndAlphaAndDoesNotModifyTheInput() {
        val before = cover.pixels.copyOf()
        val out = embed(cover, payload(70))
        assertEquals(cover.pixels.size, out.size)
        assertArrayEquals(before, cover.pixels)
        assertTrue(out.all { (it ushr 24) == 0xFF })
    }

    @Test fun onlyLuminanceChanges() {
        // The same delta goes into R, G and B, so colour differences move by rounding only (<= 1).
        val c = midRangeCover(64, 64)
        val out = embed(c, payload(8))
        for (i in c.pixels.indices) {
            fun d(p: Int, a: Int, b: Int) = ((p shr a) and 0xFF) - ((p shr b) and 0xFF)
            assertTrue(abs(d(out[i], 16, 8) - d(c.pixels[i], 16, 8)) <= 1)
            assertTrue(abs(d(out[i], 8, 0) - d(c.pixels[i], 8, 0)) <= 1)
        }
    }

    @Test fun theDefaultStepStaysAboveThirtyFiveDecibels() {
        val psnr = Metrics.psnr(cover, Raster(cover.width, cover.height, embed(cover, payload(70))))!!
        assertTrue("psnr=$psnr", psnr > 35.0)
    }

    @Test fun psnrFallsAsTheStepGrows() {
        fun psnr(step: Double) =
            Metrics.psnr(cover, Raster(cover.width, cover.height, embed(cover, payload(70), DctEmbedder.Params(step = step))))!!
        assertTrue(psnr(16.0) > psnr(32.0) && psnr(32.0) > psnr(64.0) && psnr(64.0) > psnr(96.0))
    }

    @Test fun pixelsOutsideWholeBlocksAreUntouched() {
        val c = midRangeCover(100, 50)                   // 12 x 6 blocks cover 96 x 48; 4 columns and 2 rows are left over
        val out = embed(c, payload(4))
        for (y in 0 until 50) for (x in 0 until 100) {
            if (x >= 96 || y >= 48) assertEquals("($x,$y)", c.pixels[y * 100 + x], out[y * 100 + x])
        }
    }

    @Test fun theSamePayloadAndKeyGiveTheSameImage() {
        val data = payload(20)
        assertArrayEquals(embed(cover, data), embed(cover, data))
    }

    @Test fun readingWithTheWrongBlockOrderGivesGarbage() {
        val data = payload(70, 4)
        val stego = embed(cover, data)
        val wrong = extract(stego, cover, 70, DctEmbedder.Params(seed = 12345L))
        var wrongBits = 0
        for (i in data.indices) wrongBits += Integer.bitCount((data[i].toInt() xor wrong[i].toInt()) and 0xFF)
        assertTrue("wrong bits: $wrongBits of 560", wrongBits in 150..410)
    }

    // ---- the QIM lattice itself ----

    @Test fun qimSnapsToTheRightLattice() {
        val step = 10.0
        for (c in listOf(-37.3, -4.9, 0.0, 3.2, 12.6, 99.9)) {
            val zero = DctEmbedder.qim(c, 0, step)
            val one = DctEmbedder.qim(c, 1, step)
            assertEquals(0.0, zero / step - Math.rint(zero / step), 1e-9)                        // multiple of step
            assertEquals(0.0, (one - step / 2) / step - Math.rint((one - step / 2) / step), 1e-9) // offset by half a step
            assertTrue(abs(zero - c) <= step / 2 + 1e-9 && abs(one - c) <= step / 2 + 1e-9)
        }
    }

    // ---- capacity ----

    @Test fun blockCountIgnoresPartialBlocks() {
        assertEquals(7500, DctEmbedder.blockCount(600, 800))
        assertEquals(28200, DctEmbedder.blockCount(1131, 1600))      // 141 x 200
        assertEquals(12 * 6, DctEmbedder.blockCount(100, 50))
        assertEquals(0, DctEmbedder.blockCount(7, 100))
    }

    @Test fun capacityShrinksAsTheRequiredRepetitionGrows() {
        assertEquals(7500 / 13 / 8, DctEmbedder.capacityBytes(600, 800, 13))    // 72 bytes
        assertEquals(28200 / 13 / 8, DctEmbedder.capacityBytes(1131, 1600, 13)) // 271 bytes
        assertEquals(28200 / 8 / 8, DctEmbedder.capacityBytes(1131, 1600, 8))   // 440 bytes
        assertEquals(28200 / 25 / 8, DctEmbedder.capacityBytes(1131, 1600, 25)) // 141 bytes
        assertTrue(DctEmbedder.capacityBytes(1131, 1600, 13) < 678_545 / 2000)   // vastly below LSB's 678,545
        assertEquals(13, DctEmbedder.copiesFor(600, 800, 70))
    }

    @Test fun aPayloadThatNeedsMoreBlocksThanTheImageHasIsRejected() {
        val tiny = midRangeCover(32, 32)                 // 16 blocks = 16 bits
        assertArrayEquals(ByteArray(2), extract(embed(tiny, ByteArray(2)), tiny, 2))   // 16 bits fits exactly
        try {
            embed(tiny, ByteArray(3))
            org.junit.Assert.fail("expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
        }
        try {
            extract(tiny.pixels, tiny, 3)
            org.junit.Assert.fail("expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test fun paramsRejectNonsense() {
        for (build in listOf<() -> Any>(
            { DctEmbedder.Params(step = 0.0) },
            { DctEmbedder.Params(coefficients = emptyList()) },
            { DctEmbedder.Params(coefficients = listOf(0 to 0)) },       // DC would shift the brightness of whole blocks
            { DctEmbedder.Params(coefficients = listOf(8 to 1)) },
        )) {
            try {
                build()
                org.junit.Assert.fail("expected IllegalArgumentException")
            } catch (_: IllegalArgumentException) {
            }
        }
        assertFalse(DctEmbedder.MID_PAIR.contains(0 to 0))
    }
}
