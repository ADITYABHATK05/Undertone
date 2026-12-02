package com.aditya.undertone.crypto

import com.aditya.undertone.stego.LsbCodec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
import org.junit.Test

class CryptoBoxTest {
    private val fast = 1000 // keep unit tests quick; production default is DEFAULT_ITERATIONS
    private val pw = "correct horse".toCharArray()

    @Test fun roundTrip() {
        val msg = "Meet me at 5 PM ✓".toByteArray()
        assertArrayEquals(msg, CryptoBox.decrypt(CryptoBox.encrypt(msg, pw, fast), pw))
    }

    @Test fun roundTripEmpty() {
        assertArrayEquals(ByteArray(0), CryptoBox.decrypt(CryptoBox.encrypt(ByteArray(0), pw, fast), pw))
    }

    @Test fun defaultIterationsRoundTrip() {
        val msg = "x".toByteArray()
        assertArrayEquals(msg, CryptoBox.decrypt(CryptoBox.encrypt(msg, pw), pw))
    }

    @Test fun wrongPassphraseFails() {
        val blob = CryptoBox.encrypt("hi".toByteArray(), pw, fast)
        try {
            CryptoBox.decrypt(blob, "wrong".toCharArray())
            fail("expected DecryptionException")
        } catch (_: CryptoBox.DecryptionException) {
        }
    }

    @Test fun tamperedCiphertextFails() {
        val blob = CryptoBox.encrypt("hello world".toByteArray(), pw, fast)
        blob[blob.size - 20] = (blob[blob.size - 20].toInt() xor 1).toByte()
        try {
            CryptoBox.decrypt(blob, pw)
            fail("expected DecryptionException")
        } catch (_: CryptoBox.DecryptionException) {
        }
    }

    @Test fun tamperedHeaderFails() {
        for (idx in listOf(0, 5, 21)) { // version, salt, iv
            val blob = CryptoBox.encrypt("hello".toByteArray(), pw, fast)
            blob[idx] = (blob[idx].toInt() xor 1).toByte()
            try {
                CryptoBox.decrypt(blob, pw)
                fail("expected DecryptionException at idx $idx")
            } catch (_: CryptoBox.DecryptionException) {
            }
        }
    }

    @Test fun truncatedInputFails() {
        try {
            CryptoBox.decrypt(ByteArray(10), pw)
            fail("expected DecryptionException")
        } catch (_: CryptoBox.DecryptionException) {
        }
    }

    @Test fun absurdIterationCountRejected() {
        val blob = CryptoBox.encrypt("hi".toByteArray(), pw, fast)
        blob[1] = 0x7F // ~2 billion iterations: must be rejected, not run
        try {
            CryptoBox.decrypt(blob, pw)
            fail("expected DecryptionException")
        } catch (_: CryptoBox.DecryptionException) {
        }
    }

    @Test fun saltAndIvAreRandomPerCall() {
        val a = CryptoBox.encrypt("same".toByteArray(), pw, fast)
        val b = CryptoBox.encrypt("same".toByteArray(), pw, fast)
        assertFalse(a.contentEquals(b))
    }

    @Test fun cryptoThenStegoPipeline() {
        val px = IntArray(5000) { 0xFF000000.toInt() or (it * 7919) }
        val blob = CryptoBox.encrypt("top secret".toByteArray(), pw, fast)
        val recovered = LsbCodec.extract(LsbCodec.embed(px, blob))
        assertArrayEquals("top secret".toByteArray(), CryptoBox.decrypt(recovered, pw))
    }
}
