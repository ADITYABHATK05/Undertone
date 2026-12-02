package com.aditya.undertone.stego

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.random.Random

class LsbCodecTest {
    private fun image(pixels: Int, seed: Int = 1) = IntArray(pixels) { Random(seed + it).nextInt() or (0xFF shl 24) }

    @Test fun roundTripText() {
        val msg = "Meet me at 5 PM - héllo ✓".toByteArray()
        assertArrayEquals(msg, LsbCodec.extract(LsbCodec.embed(image(1000), msg)))
    }

    @Test fun roundTripEmptyPayload() {
        assertEquals(0, LsbCodec.extract(LsbCodec.embed(image(100), ByteArray(0))).size)
    }

    @Test fun roundTripBinaryAllByteValues() {
        val data = ByteArray(256) { it.toByte() }
        assertArrayEquals(data, LsbCodec.extract(LsbCodec.embed(image(2000), data)))
    }

    @Test fun roundTripExactCapacity() {
        val px = image(400)
        val data = Random(7).nextBytes(LsbCodec.capacityBytes(px.size))
        assertArrayEquals(data, LsbCodec.extract(LsbCodec.embed(px, data)))
    }

    @Test fun overCapacityThrows() {
        val px = image(400)
        try {
            LsbCodec.embed(px, ByteArray(LsbCodec.capacityBytes(px.size) + 1))
            fail("expected StegoException")
        } catch (_: LsbCodec.StegoException) {
        }
    }

    @Test fun onlyLsbsOfRgbChangeAndAlphaUntouched() {
        val px = image(500)
        val out = LsbCodec.embed(px, "secret message".toByteArray())
        for (i in px.indices) {
            assertEquals("alpha at $i", px[i] ushr 24, out[i] ushr 24)
            assertEquals("upper bits at $i", px[i] and 0xFFFEFEFE.toInt(), out[i] and 0xFFFEFEFE.toInt())
        }
    }

    @Test fun embedDoesNotMutateInput() {
        val px = image(200)
        val copy = px.copyOf()
        LsbCodec.embed(px, "x".toByteArray())
        assertArrayEquals(copy, px)
    }

    @Test fun extractFromCleanImageThrows() {
        // LSBs all zero can't contain the magic header.
        try {
            LsbCodec.extract(IntArray(100) { 0xFF000000.toInt() })
            fail("expected StegoException")
        } catch (_: LsbCodec.StegoException) {
        }
    }

    @Test fun extractFromTinyImageThrows() {
        try {
            LsbCodec.extract(IntArray(2))
            fail("expected StegoException")
        } catch (_: LsbCodec.StegoException) {
        }
    }

    @Test fun corruptLengthHeaderThrows() {
        val out = LsbCodec.embed(image(200), "hi".toByteArray())
        // Header bit 16 (top bit of the length) lives in pixel 5, channel G (bit 8). Force it to 1.
        out[5] = out[5] or (1 shl 8)
        try {
            LsbCodec.extract(out)
            fail("expected StegoException")
        } catch (_: LsbCodec.StegoException) {
        }
    }

    @Test fun capacityMath() {
        assertEquals(0, LsbCodec.capacityBytes(0))
        assertEquals(0, LsbCodec.capacityBytes(10))
        assertEquals(1000 * 3 / 8 - 6, LsbCodec.capacityBytes(1000))
        assertTrue(LsbCodec.capacityBytes(Int.MAX_VALUE) > 0)
    }
}
