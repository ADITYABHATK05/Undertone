package com.aditya.undertone.attack

import com.aditya.undertone.crypto.CryptoBox
import com.aditya.undertone.stego.LsbCodec
import com.aditya.undertone.vault.StegoMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class AttackSimulatorTest {
    private val message = "Meet me at 5 PM"
    private val pass = "hunter22".toCharArray()
    private val identityJpeg = JpegCodec { r, _ -> r.copy() }

    /** A random cover with [message] hidden in it, exactly as Hide would produce (fast PBKDF2 for tests). */
    private fun stego(w: Int = 120, h: Int = 120): Raster {
        val rnd = Random(3)
        val cover = IntArray(w * h) { (0xFF shl 24) or rnd.nextInt(0x1000000) }
        val blob = CryptoBox.encrypt(message.toByteArray(), pass, 1000)
        return Raster(w, h, LsbCodec.embed(cover, blob))
    }

    private fun run(type: AttackType, intensity: Double, passphrase: CharArray = pass, src: Raster = stego()) =
        AttackSimulator.run(src, type, intensity, passphrase, identityJpeg)

    // ---- intensity 0 round trip ----

    @Test fun everyAttackAtIntensityZeroRecoversTheMessage() {
        for (type in AttackType.entries) {
            val outcome = run(type, 0.0)
            assertEquals("$type", RecoveryResult.Recovered(message, StegoMode.MAX_CAPACITY), outcome.recovery)
        }
    }

    @Test fun intensityZeroLeavesTheImageIdenticalSoPsnrIsInfinite() {
        for (type in AttackType.entries) {
            assertEquals("$type", Double.POSITIVE_INFINITY, run(type, 0.0).psnr!!, 0.0)
        }
    }

    // ---- strong attacks break the unprotected LSB stream ----

    @Test fun strongNoiseBlurAndCropAreNotRecoverable() {
        for (type in listOf(AttackType.NOISE, AttackType.BLUR, AttackType.CROP, AttackType.RESIZE)) {
            val result = run(type, 1.0).recovery
            assertTrue("$type -> $result", result is RecoveryResult.NotRecoverable)
        }
    }

    @Test fun strongAttacksFailWithTheSameExceptionsRevealUses() {
        val causes = listOf(AttackType.NOISE, AttackType.BLUR, AttackType.CROP, AttackType.RESIZE)
            .map { (run(it, 1.0).recovery as RecoveryResult.NotRecoverable).cause }
        assertTrue(causes.all { it is LsbCodec.StegoException || it is CryptoBox.DecryptionException })
    }

    // ---- errors map to the existing causes ----

    @Test fun wrongPassphraseIsADecryptionFailure() {
        val result = run(AttackType.NOISE, 0.0, passphrase = "nope".toCharArray()).recovery
        assertTrue(result is RecoveryResult.NotRecoverable)
        assertTrue((result as RecoveryResult.NotRecoverable).cause is CryptoBox.DecryptionException)
    }

    @Test fun anImageWithNoHiddenDataIsAStegoFailure() {
        val rnd = Random(9)
        val plain = Raster(60, 60, IntArray(3600) { (0xFF shl 24) or (rnd.nextInt(0x1000000) and 0xFEFEFE) })
        val result = run(AttackType.BLUR, 0.0, src = plain).recovery
        assertTrue((result as RecoveryResult.NotRecoverable).cause is LsbCodec.StegoException)
    }

    // ---- metrics wiring ----

    @Test fun cropReportsNoPsnrBecauseTheSizeChanged() {
        val outcome = run(AttackType.CROP, 0.5)
        assertNull(outcome.psnr)
        assertTrue(outcome.attacked.width < 120 && outcome.attacked.height < 120)
    }

    @Test fun resizeBlurAndNoiseReportAFinitePsnr() {
        for (type in listOf(AttackType.RESIZE, AttackType.BLUR, AttackType.NOISE)) {
            val psnr = run(type, 1.0).psnr
            assertNotNull("$type", psnr)
            assertTrue("$type psnr=$psnr", psnr!!.isFinite() && psnr > 0.0)
        }
    }

    @Test fun strongerNoiseLowersPsnr() {
        val weak = run(AttackType.NOISE, 0.25).psnr!!
        val strong = run(AttackType.NOISE, 1.0).psnr!!
        assertTrue("weak=$weak strong=$strong", strong < weak)
    }

    @Test fun jpegAttackUsesTheSuppliedCodecAndRecoveryRunsOnItsOutput() {
        // A codec that flips every LSB stands in for lossy compression.
        val lossy = JpegCodec { r, _ -> Raster(r.width, r.height, IntArray(r.pixels.size) { r.pixels[it] xor 0x010101 }) }
        val outcome = AttackSimulator.run(stego(), AttackType.JPEG, 1.0, pass, lossy)
        assertTrue(outcome.recovery is RecoveryResult.NotRecoverable)
        assertEquals(20 * Math.log10(255.0), outcome.psnr!!, 1e-9)                      // every channel off by exactly 1
    }
}
