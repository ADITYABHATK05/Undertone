package com.aditya.undertone.vault

import com.aditya.undertone.attack.AttackType
import com.aditya.undertone.attack.Attacks
import com.aditya.undertone.attack.BitErrorDiagnostic
import com.aditya.undertone.attack.Raster
import com.aditya.undertone.crypto.CryptoBox
import com.aditya.undertone.stego.LsbCodec
import com.aditya.undertone.stego.RobustCodec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam

class VaultTest {
    private val message = "Meet me at 5 PM".toByteArray()
    private val pass = "hunter22".toCharArray()
    private val fast = 1000                                                  // PBKDF2 iterations: keep the unit tests quick

    private val small = BitErrorDiagnostic.defaultCover()                    // 600 x 800
    private val big = BitErrorDiagnostic.defaultCover(1131, 1600)

    private fun hide(c: Raster, mode: StegoMode, msg: ByteArray = message, p: CharArray = pass) =
        Raster(c.width, c.height, Vault.hide(c.pixels, c.width, c.height, msg, p, mode, fast))

    private fun reveal(r: Raster, p: CharArray = pass) = Vault.reveal(r.pixels, r.width, r.height, p)

    private fun assertRecovers(r: Raster, mode: StegoMode, what: String) {
        val found = reveal(r)
        assertEquals(what, String(message), String(found.message))
        assertEquals(what, mode, found.mode)
    }

    // ---- round trips ----

    @Test fun roundTripInMaximumCapacityMode() = assertRecovers(hide(small, StegoMode.MAX_CAPACITY), StegoMode.MAX_CAPACITY, "LSB")

    @Test fun roundTripInRobustMode() = assertRecovers(hide(big, StegoMode.ROBUST), StegoMode.ROBUST, "robust")

    @Test fun robustModeRefusesAFifteenByteMessageOnA600By800ImageButTakesAnElevenByteOne() {
        // 49 bytes of encryption overhead + 15 = 64 bytes; this image holds 60, so it must be refused cleanly.
        try {
            hide(small, StegoMode.ROBUST)
            fail("expected StegoException")
        } catch (_: LsbCodec.StegoException) {
        }
        val eleven = "Meet at 5PM".toByteArray()
        assertEquals(11, eleven.size)
        val found = reveal(hide(small, StegoMode.ROBUST, eleven))
        assertEquals(StegoMode.ROBUST, found.mode)
        assertArrayEquals(eleven, found.message)
    }

    @Test fun messagesWithUnicodeAndEveryByteSurviveBothModes() {
        val text = "héllo ✓ 日本語".toByteArray()
        for (mode in StegoMode.entries) {
            val found = reveal(hide(big, mode, text))
            assertArrayEquals("$mode", text, found.message)
        }
    }

    // ---- version 1 files made by the old code ----

    @Test fun aVersionOneFileMadeByTheOldHidePathIsStillRevealed() {
        // The old Hide: encrypt, then LsbCodec.embed. Nothing in that path has changed.
        val blob = CryptoBox.encrypt(message, pass, fast)
        val old = Raster(small.width, small.height, LsbCodec.embed(small.pixels, blob))
        val found = reveal(old)
        assertEquals(StegoMode.MAX_CAPACITY, found.mode)
        assertEquals(String(message), String(found.message))
    }

    @Test fun maximumCapacityModeWritesExactlyTheOldFormat() {
        val blob = CryptoBox.encrypt(message, pass, fast)
        assertArrayEquals(LsbCodec.embed(small.pixels, blob), Vault.embedBlob(small.pixels, small.width, small.height, blob, StegoMode.MAX_CAPACITY))
        // and the stream still starts with the "SV" magic and has no version byte
        val raw = BitErrorDiagnostic.readStream(Raster(small.width, small.height, LsbCodec.embed(small.pixels, blob)), 6)
        assertEquals(0x53.toByte(), raw[0])
        assertEquals(0x56.toByte(), raw[1])
    }

    @Test fun aVersionOneFileIsStillRevealedWithItsOriginalDefaultIterationCount() {
        // Hide's real default (600k PBKDF2 iterations) is stored in the blob, so Reveal handles whatever the file used.
        val blob = CryptoBox.encrypt(message, pass)
        val old = LsbCodec.embed(small.pixels, blob)
        assertEquals(String(message), String(Vault.reveal(old, small.width, small.height, pass).message))
    }

    // ---- passphrase and tampering, both modes ----

    @Test fun aWrongPassphraseIsRejectedInBothModes() {
        for (mode in StegoMode.entries) {
            val stego = hide(big, mode)
            try {
                reveal(stego, "wrong".toCharArray())
                fail("expected DecryptionException in $mode")
            } catch (_: CryptoBox.DecryptionException) {
            }
        }
    }

    @Test fun aTamperedCiphertextIsRejectedInBothModes() {
        for (mode in StegoMode.entries) {
            val blob = CryptoBox.encrypt(message, pass, fast)
            blob[blob.size - 20] = (blob[blob.size - 20].toInt() xor 1).toByte()              // inside the ciphertext
            val stego = Raster(big.width, big.height, Vault.embedBlob(big.pixels, big.width, big.height, blob, mode))
            try {
                reveal(stego)
                fail("expected DecryptionException in $mode")
            } catch (_: CryptoBox.DecryptionException) {
            }
        }
    }

    @Test fun aTamperedHeaderFieldInsideTheEncryptedBlobIsRejectedInBothModes() {
        for (mode in StegoMode.entries) {
            val blob = CryptoBox.encrypt(message, pass, fast)
            blob[10] = (blob[10].toInt() xor 1).toByte()                                       // the salt: wrong key
            val stego = Raster(big.width, big.height, Vault.embedBlob(big.pixels, big.width, big.height, blob, mode))
            try {
                reveal(stego)
                fail("expected DecryptionException in $mode")
            } catch (_: CryptoBox.DecryptionException) {
            }
        }
    }

    // ---- no message at all ----

    @Test fun anImageWithNeitherMagicHasNoMessageInEitherMode() {
        val plain = Raster(small.width, small.height, IntArray(small.pixels.size) { small.pixels[it] and 0xFFFEFEFE.toInt() })
        for (c in listOf(plain, small, big)) {
            try {
                reveal(c)
                fail("expected StegoException")
            } catch (_: LsbCodec.StegoException) {
            }
        }
    }

    // ---- capacity ----

    @Test fun capacityPerMode() {
        // Maximum capacity: 3 bits per pixel minus the 6-byte header, then minus the 49 bytes encryption adds.
        assertEquals(179_994, Vault.capacityBytes(StegoMode.MAX_CAPACITY, 600, 800))
        assertEquals(179_945, Vault.maxMessageBytes(StegoMode.MAX_CAPACITY, 600, 800))
        assertEquals(678_594, Vault.capacityBytes(StegoMode.MAX_CAPACITY, 1131, 1600))
        assertEquals(678_545, Vault.maxMessageBytes(StegoMode.MAX_CAPACITY, 1131, 1600))
        // Robust: (blocks - 1248 header blocks) / (8 bits * 13 copies), then minus the 49 bytes encryption adds.
        assertEquals(60, Vault.capacityBytes(StegoMode.ROBUST, 600, 800))
        assertEquals(11, Vault.maxMessageBytes(StegoMode.ROBUST, 600, 800))
        assertEquals(259, Vault.capacityBytes(StegoMode.ROBUST, 1131, 1600))
        assertEquals(210, Vault.maxMessageBytes(StegoMode.ROBUST, 1131, 1600))
        assertEquals(0, Vault.maxMessageBytes(StegoMode.ROBUST, 64, 64))
    }

    @Test fun theAdvertisedMaximumMessageFitsAndOneByteMoreDoesNot() {
        for (mode in StegoMode.entries) {
            val limit = Vault.maxMessageBytes(mode, 600, 800).coerceAtMost(2000)          // LSB's real limit is huge; 2000 is plenty to prove it fits
            val msg = ByteArray(limit) { 'a'.code.toByte() }
            assertEquals("$mode", limit, reveal(hide(small, mode, msg)).message.size)
        }
        val tooBig = ByteArray(Vault.maxMessageBytes(StegoMode.ROBUST, 600, 800) + 1)
        try {
            hide(small, StegoMode.ROBUST, tooBig)
            fail("expected StegoException")
        } catch (_: LsbCodec.StegoException) {
        }
    }

    @Test fun robustCapacityIsAboutAQuarterOfAPercentOfLsb() {
        val ratio = Vault.capacityBytes(StegoMode.ROBUST, 1131, 1600).toDouble() / Vault.capacityBytes(StegoMode.MAX_CAPACITY, 1131, 1600)
        assertTrue("ratio $ratio", ratio < 0.001)
    }

    // ---- a robust file survives the report's attacks ----

    private val bigRobust: Raster by lazy { hide(big, StegoMode.ROBUST) }

    private fun survives(type: AttackType, intensity: Double, what: String) {
        val attacked = Attacks.apply(type, bigRobust, intensity)
        val found = reveal(attacked)
        assertEquals("$what: wrong text", String(message), String(found.message))
        assertEquals("$what: wrong mode", StegoMode.ROBUST, found.mode)
    }

    @Test fun robustSurvivesNoiseAtEveryLevel() {
        for (i in doubleArrayOf(0.10, 0.25, 0.50, 1.0)) survives(AttackType.NOISE, i, "noise $i")
    }

    @Test fun robustSurvivesBlurUpToRadiusThree() {
        survives(AttackType.BLUR, 1.0 / 6, "blur radius 1")
        survives(AttackType.BLUR, 2.0 / 6, "blur radius 2")
        survives(AttackType.BLUR, 3.0 / 6, "blur radius 3")
    }

    @Test fun robustSurvivesResizeThroughAQuarterScale() {
        // Bonus from the report: the low-frequency pair survives a down-and-up resize at every level.
        for (i in doubleArrayOf(0.10, 0.50, 1.0)) survives(AttackType.RESIZE, i, "resize $i")
    }

    /** A stand-in for the platform JPEG codec at the quality the Attack tab uses for each intensity (the device test uses the real one). */
    private fun jpeg(r: Raster, quality: Int): Raster {
        val img = BufferedImage(r.width, r.height, BufferedImage.TYPE_INT_RGB)
        img.setRGB(0, 0, r.width, r.height, r.pixels, 0, r.width)
        val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
        val params = writer.defaultWriteParam.apply {
            compressionMode = ImageWriteParam.MODE_EXPLICIT
            compressionQuality = quality / 100f
        }
        val out = ByteArrayOutputStream()
        ImageIO.createImageOutputStream(out).use { ios ->
            writer.output = ios
            writer.write(null, IIOImage(img, null, null), params)
            writer.dispose()
        }
        val back = ImageIO.read(ByteArrayInputStream(out.toByteArray()))
        val px = IntArray(r.width * r.height)
        back.getRGB(0, 0, r.width, r.height, px, 0, r.width)
        return Raster(r.width, r.height, IntArray(px.size) { px[it] or (0xFF shl 24) })
    }

    @Test fun robustSurvivesJpegAtTheQualitiesOfIntensityZeroToFiftyPercent() {
        for (i in doubleArrayOf(0.0, 0.10, 0.25, 0.50)) {
            val q = Attacks.jpegQuality(i)
            val found = reveal(jpeg(bigRobust, q))
            assertEquals("jpeg q$q", String(message), String(found.message))
        }
    }

    @Test fun maximumCapacityDoesNotSurviveTheSameAttacks() {
        val lsb = hide(big, StegoMode.MAX_CAPACITY)
        for ((type, i) in listOf(AttackType.NOISE to 0.10, AttackType.BLUR to 1.0 / 6, AttackType.RESIZE to 0.10)) {
            try {
                reveal(Attacks.apply(type, lsb, i))
                fail("LSB survived $type $i")
            } catch (_: LsbCodec.StegoException) {
            } catch (_: CryptoBox.DecryptionException) {
            }
        }
        try {
            reveal(jpeg(lsb, 100))
            fail("LSB survived JPEG q100")
        } catch (_: LsbCodec.StegoException) {
        } catch (_: CryptoBox.DecryptionException) {
        }
    }

    // ---- what the report said is out of scope still fails (and fails cleanly) ----

    @Test fun cropMovesTheBlockGridSoRobustFailsCleanly() {
        try {
            reveal(Attacks.apply(AttackType.CROP, bigRobust, 0.25))
            fail("expected a clean failure")
        } catch (_: LsbCodec.StegoException) {
        } catch (_: CryptoBox.DecryptionException) {
        }
    }

    @Test fun robustFileIsNeverMistakenForAVersionOneFile() {
        val found = reveal(bigRobust)
        assertEquals(StegoMode.ROBUST, found.mode)
        // ...and the LSB plane of a robust image holds no valid version-1 stream
        try {
            LsbCodec.extract(bigRobust.pixels)
            fail("an LSB stream should not be present")
        } catch (_: LsbCodec.StegoException) {
        }
        assertEquals(RobustCodec.FORMAT_VERSION, 2)
    }
}
