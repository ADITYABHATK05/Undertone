package com.aditya.undertone.stego

import com.aditya.undertone.attack.BitErrorDiagnostic
import com.aditya.undertone.attack.Raster
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.random.Random

class RobustCodecTest {
    private val cover = BitErrorDiagnostic.defaultCover()                    // 600 x 800
    private fun payload(n: Int, seed: Int = 1) = Random(seed).nextBytes(n)

    private fun embed(c: Raster, data: ByteArray) = RobustCodec.embed(c.pixels, c.width, c.height, data)
    private fun extract(px: IntArray, c: Raster) = RobustCodec.extract(px, c.width, c.height)

    // ---- constants and capacity ----

    @Test fun copiesCountsAreNamedConstants() {
        assertEquals(13, RobustCodec.PAYLOAD_COPIES)
        assertEquals(26, RobustCodec.HEADER_COPIES)
        assertEquals(48 * 26, RobustCodec.HEADER_BLOCKS)
        assertEquals(listOf(1 to 1, 0 to 2), RobustCodec.COEFFICIENTS)
        assertEquals(16.0, RobustCodec.AMPLITUDE, 0.0)
        assertEquals(2, RobustCodec.FORMAT_VERSION)
    }

    @Test fun capacityIsTheBlocksLeftAfterTheHeaderDividedByEightBitsTimesThirteenCopies() {
        // 600 x 800: 7500 blocks - 1248 header = 6252 -> 6252 / 104 = 60
        assertEquals(60, RobustCodec.capacityBytes(600, 800))
        // 1131 x 1600: 28200 - 1248 = 26952 -> 26952 / 104 = 259
        assertEquals(259, RobustCodec.capacityBytes(1131, 1600))
        assertEquals(0, RobustCodec.capacityBytes(64, 64))                    // 64 blocks: smaller than the header
        assertEquals(0, RobustCodec.capacityBytes(7, 7))
    }

    @Test fun anImageHoldsExactlyItsCapacityAndNotOneByteMore() {
        val cap = RobustCodec.capacityBytes(600, 800)
        val data = payload(cap, 7)
        assertArrayEquals(data, extract(embed(cover, data), cover))
        try {
            embed(cover, payload(cap + 1))
            fail("expected StegoException")
        } catch (_: LsbCodec.StegoException) {
        }
    }

    @Test fun anEmptyPayloadIsRejected() {
        try {
            embed(cover, ByteArray(0))
            fail("expected StegoException")
        } catch (_: LsbCodec.StegoException) {
        }
    }

    // ---- header ----

    @Test fun headerRoundTripsAndStartsWithMagicAndVersion() {
        val h = RobustCodec.header(1234)
        assertEquals(RobustCodec.HEADER_BYTES, h.size)
        assertEquals('U'.code.toByte(), h[0])
        assertEquals('T'.code.toByte(), h[1])
        assertEquals(2.toByte(), h[2])
        assertEquals(1234, RobustCodec.parseHeader(h))
    }

    @Test fun anyDamagedHeaderByteIsRejected() {
        val h = RobustCodec.header(300)
        for (i in h.indices) {
            for (flip in intArrayOf(0x01, 0x80, 0xFF)) {
                val bad = h.copyOf()
                bad[i] = (bad[i].toInt() xor flip).toByte()
                assertNull("byte $i xor $flip", RobustCodec.parseHeader(bad))
            }
        }
    }

    @Test fun lengthZeroAndWrongSizesAreRejected() {
        assertNull(RobustCodec.parseHeader(ByteArray(5)))
        assertNull(RobustCodec.parseHeader(ByteArray(6)))
    }

    @Test fun crc8MatchesTheStandardCheckValue() {
        assertEquals(0xF4, RobustCodec.crc8("123456789".toByteArray()).toInt() and 0xFF)
    }

    // ---- embed / extract ----

    @Test fun roundTripAtZeroAttack() {
        for (n in listOf(1, 16, 49, 60)) {
            val data = payload(n, n)
            assertArrayEquals("$n bytes", data, extract(embed(cover, data), cover))
        }
    }

    @Test fun roundTripOnALargerImageWithManyMoreCopies() {
        val big = BitErrorDiagnostic.defaultCover(1131, 1600)
        val data = payload(64, 5)                                   // 64 bytes in 259 of room
        assertArrayEquals(data, extract(embed(big, data), big))
    }

    @Test fun embeddingDoesNotModifyItsInput() {
        val before = cover.pixels.copyOf()
        embed(cover, payload(40))
        assertArrayEquals(before, cover.pixels)
    }

    @Test fun anImageWithNoRobustHeaderIsReportedAsHavingNoData() {
        for (c in listOf(cover, BitErrorDiagnostic.defaultCover(300, 300))) {
            try {
                extract(c.pixels, c)
                fail("expected StegoException")
            } catch (_: LsbCodec.StegoException) {
            }
        }
    }

    @Test fun anImageTooSmallToHoldAHeaderIsReportedAsHavingNoData() {
        val tiny = BitErrorDiagnostic.defaultCover(48, 48)
        try {
            extract(tiny.pixels, tiny)
            fail("expected StegoException")
        } catch (_: LsbCodec.StegoException) {
        }
    }

    // ---- polarity ----

    /** Reflects the embedded signal about the cover: every coefficient shift changes sign. */
    private fun inverted(original: Raster, stego: IntArray): IntArray = IntArray(stego.size) { i ->
        fun ch(s: Int) = (2 * ((original.pixels[i] shr s) and 0xFF) - ((stego[i] shr s) and 0xFF)).coerceIn(0, 255)
        (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    @Test fun anImageWhoseSignsAreInvertedStillDecodes() {
        val data = payload(60, 2)
        val stego = embed(cover, data)
        val flipped = inverted(cover, stego)
        assertTrue(!flipped.contentEquals(stego))
        assertArrayEquals(data, extract(flipped, cover))
    }

    /** Flips the sign of ONE embedded coefficient only, as a blur can (the other coefficient keeps its sign). */
    private fun withOneCoefficientFlipped(original: Raster, stego: IntArray, u: Int, v: Int): IntArray {
        val out = stego.copyOf()
        val diff = DoubleArray(Dct8.SIZE)
        val coef = DoubleArray(Dct8.SIZE)
        val spatial = DoubleArray(Dct8.SIZE)
        for (by in 0 until original.height / 8) for (bx in 0 until original.width / 8) {
            for (y in 0 until 8) for (x in 0 until 8) {
                val i = (by * 8 + y) * original.width + bx * 8 + x
                diff[y * 8 + x] = DctEmbedder.luminance(stego[i]) - DctEmbedder.luminance(original.pixels[i])
            }
            Dct8.forward(diff, coef)
            // remove twice the embedded component: its sign is now reversed
            val only = DoubleArray(Dct8.SIZE).also { it[v * 8 + u] = -2 * coef[v * 8 + u] }
            Dct8.inverse(only, spatial)
            for (y in 0 until 8) for (x in 0 until 8) {
                val i = (by * 8 + y) * original.width + bx * 8 + x
                out[i] = DctEmbedder.shifted(out[i], spatial[y * 8 + x])
            }
        }
        return out
    }

    @Test fun aSignFlippedOnOneCoefficientOnlyStillDecodes() {
        val data = payload(60, 12)
        val stego = embed(cover, data)
        val mixed = withOneCoefficientFlipped(cover, stego, 0, 2)
        // A plain sum would have the two coefficients fight each other; the decoder tries the (+,-) sign pattern
        // on the header, finds a valid one, and weights the payload to match.
        assertArrayEquals(data, extract(mixed, cover))
    }

    @Test fun theWeightedDecoderMakesFarFewerErrorsThanThePlainOneUnderBlurAtCapacity() {
        // 1131 x 1600, payload at capacity (13 copies per bit), box blur radius 3 (Attacks intensity 0.5)
        val big = BitErrorDiagnostic.defaultCover(1131, 1600)
        var plainWrong = 0
        var weightedWrong = 0
        for (seed in 0 until 4) {
            val data = payload(RobustCodec.capacityBytes(1131, 1600), 900 + seed)
            val blurred = com.aditya.undertone.attack.Attacks.blur(Raster(1131, 1600, RobustCodec.embed(big.pixels, 1131, 1600, data)), 0.5)
            fun wrong(read: () -> ByteArray) = read().let { got -> data.indices.sumOf { Integer.bitCount((data[it].toInt() xor got[it].toInt()) and 0xFF) } }
            plainWrong += wrong { RobustCodec.extractUnweighted(blurred.pixels, 1131, 1600) }
            weightedWrong += wrong { RobustCodec.extract(blurred.pixels, 1131, 1600) }
        }
        assertTrue("plain=$plainWrong weighted=$weightedWrong", plainWrong >= 100 && weightedWrong * 10 <= plainWrong)
    }

    @Test fun polarityIsAcceptedOnlyWhenTheMagicMatches() {
        // Pure noise reads as 50% wrong either way: neither polarity may produce a "valid" header.
        val rnd = Random(4)
        val noise = Raster(600, 800, IntArray(600 * 800) { (0xFF shl 24) or rnd.nextInt(0x1000000) })
        try {
            extract(noise.pixels, noise)
            fail("expected StegoException")
        } catch (_: LsbCodec.StegoException) {
        }
    }
}
