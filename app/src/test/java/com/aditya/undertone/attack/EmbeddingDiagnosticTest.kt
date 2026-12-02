package com.aditya.undertone.attack

import com.aditya.undertone.stego.DctEmbedder
import com.aditya.undertone.stego.SpreadSpectrumEmbedder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guards for the measured behaviour in the robust-embedding report: if these change, the report's
 * numbers are stale. JPEG needs the device, so it is not covered here.
 */
class EmbeddingDiagnosticTest {
    private val cover = BitErrorDiagnostic.defaultCover()
    private val trials = 3

    private fun ber(e: StreamEmbedder, type: AttackType, intensity: Double): Double =
        EmbeddingDiagnostic.run(cover, e, null, trials, listOf(type), doubleArrayOf(intensity)).single().bitErrorRate

    private val qim64 = DctQimStreamEmbedder()                                       // the prototype defaults (step 64, mid pair)
    private val ssMid16 = SpreadSpectrumStreamEmbedder()                              // amplitude 16, mid pair
    private val ssLow16 = SpreadSpectrumStreamEmbedder(
        SpreadSpectrumEmbedder.Params(amplitude = 16.0, coefficients = listOf(1 to 1, 0 to 2)),
    )

    @Test fun streamHasTheSameShapeAsAHideStream() {
        val s = EmbeddingDiagnostic.streamFor(0)
        assertEquals(BitErrorDiagnostic.STREAM_BYTES, s.size)
        assertEquals(0x53.toByte(), s[0])
        assertEquals(0x56.toByte(), s[1])
        assertEquals(64, s[5].toInt())
    }

    @Test fun noAttackMeansNoErrorsForEveryEmbedder() {
        for (e in listOf(qim64, ssMid16, ssLow16)) {
            for (t in AttackType.entries.filter { it != AttackType.JPEG }) assertEquals("${e.name} $t", 0.0, ber(e, t, 0.0), 0.0)
        }
    }

    @Test fun qimSurvivesFullStrengthNoiseThatDestroysLsb() {
        assertEquals(0.0, ber(qim64, AttackType.NOISE, 1.0), 0.0)
    }

    @Test fun qimDoesNotSurviveEvenTheMildestBlur() {
        assertTrue(ber(qim64, AttackType.BLUR, 0.10) > 0.30)
    }

    @Test fun spreadSpectrumSurvivesNoiseAndLightBlur() {
        assertEquals(0.0, ber(ssMid16, AttackType.NOISE, 1.0), 0.0)
        assertEquals(0.0, ber(ssMid16, AttackType.BLUR, 0.25), 0.0)
    }

    @Test fun lowFrequencySpreadSpectrumSurvivesResizeAndModerateBlur() {
        assertEquals(0.0, ber(ssLow16, AttackType.RESIZE, 1.0), 0.0)
        assertTrue(ber(ssLow16, AttackType.BLUR, 0.50) < 0.05)
    }

    @Test fun cropDefeatsEveryEmbedderBecauseTheBlockGridMoves() {
        for (e in listOf(qim64, ssMid16, ssLow16)) assertTrue(e.name, ber(e, AttackType.CROP, 0.25) > 0.30)
    }

    @Test fun capacityComparisonWithLsb() {
        // 1131 x 1600: LSB holds 678,545 bytes of text; the robust scheme at 13 copies holds 271 bytes in total.
        val dct = DctEmbedder.capacityBytes(1131, 1600, 13)
        assertEquals(271, dct)
        assertTrue(dct * 2000 < 678_545)   // roughly 1/2500 of the LSB capacity
    }
}
