package com.aditya.undertone.attack

import com.aditya.undertone.crypto.CryptoBox
import com.aditya.undertone.stego.LsbCodec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class BitErrorDiagnosticTest {
    private val cover = BitErrorDiagnostic.defaultCover()

    @Test fun readStreamMatchesWhatLsbCodecWrote() {
        val blob = Random(5).nextBytes(64)
        val embedded = LsbCodec.embed(cover.pixels, blob)
        val stream = BitErrorDiagnostic.readStream(Raster(cover.width, cover.height, embedded), 6 + 64)
        assertEquals(0x53.toByte(), stream[0])                       // "SV" magic
        assertEquals(0x56.toByte(), stream[1])
        assertEquals(64, ((stream[2].toInt() and 0xFF) shl 24) or ((stream[3].toInt() and 0xFF) shl 16) or
            ((stream[4].toInt() and 0xFF) shl 8) or (stream[5].toInt() and 0xFF))
        assertArrayEquals(blob, stream.copyOfRange(6, 6 + 64))
        assertArrayEquals(blob, LsbCodec.extract(embedded))          // and it agrees with the real extractor
    }

    @Test fun streamLengthMatchesAHideOutputForAFifteenByteMessage() {
        assertEquals(6 + CryptoBox.OVERHEAD_BYTES + 15, BitErrorDiagnostic.STREAM_BYTES)
        assertEquals(70, BitErrorDiagnostic.STREAM_BYTES)
    }

    /** Prints the table (see the test report's standard output) and checks it for sanity. JPEG needs the device. */
    @Test fun tableForThePureKotlinAttacks() {
        val trials = 10
        val cells = BitErrorDiagnostic.run(cover, jpeg = null, trials = trials)
        println(BitErrorDiagnostic.format(cells, trials))

        fun cell(t: AttackType, i: Double) = cells.first { it.attack == t && it.intensity == i }
        // No attack at 0%: the stream is untouched.
        for (t in AttackType.entries.filter { it != AttackType.JPEG }) {
            assertEquals("$t at 0%", 0.0, cell(t, 0.0).bitErrorRate, 0.0)
            assertEquals("$t at 0%", 0, cell(t, 0.0).maxByteErrors)
        }
        // JPEG is skipped without a codec.
        assertTrue(cells.filter { it.attack == AttackType.JPEG }.none { it.measured })
        // Strong noise flips a large share of the LSBs.
        assertTrue(cell(AttackType.NOISE, 1.0).bitErrorRate > 0.30)
        // Cropping moves the read position, so the stream is mostly wrong.
        assertTrue(cell(AttackType.CROP, 1.0).bitErrorRate > 0.30)
        // Noise does NOT get worse with strength: any odd shift flips an LSB, so every non-zero setting
        // scrambles about half of them (+-3 flips 4/7 = 57%, +-32 flips 32/65 = 49%).
        for (i in BitErrorDiagnostic.INTENSITIES.filter { it > 0.0 }) {
            val ber = cell(AttackType.NOISE, i).bitErrorRate
            assertTrue("noise at $i: $ber", ber in 0.35..0.75)
        }
        assertFalse(cells.any { it.measured && (it.bitErrorRate < 0.0 || it.bitErrorRate > 1.0) })
    }
}
