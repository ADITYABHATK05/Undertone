package com.aditya.undertone.vault

import com.aditya.undertone.crypto.CryptoBox
import com.aditya.undertone.stego.LsbCodec
import com.aditya.undertone.stego.RobustCodec

/** How a message is hidden in the image. */
enum class StegoMode(val label: String) {
    /** Format version 2: spread spectrum in the DCT domain. Survives JPEG, noise and light blur; holds little. */
    ROBUST("Robust"),

    /** Format version 1: least-significant bits. Holds the most; any compression or edit destroys it. */
    MAX_CAPACITY("Maximum capacity"),
}

/**
 * Hide and Reveal for both modes, with the passphrase and AES-GCM logic of [CryptoBox] unchanged.
 * Pure Kotlin, so the Attack tab runs exactly the same detection as Reveal.
 *
 * Detection tries version 1 first (the "SV" LSB magic, exactly as old files were read), then version 2
 * (the robust header, both polarities). Only if neither is present is the image treated as having no message.
 */
object Vault {
    class Revealed(val message: ByteArray, val mode: StegoMode)

    /** Largest payload (the encrypted blob) the image can hold in [mode]. */
    fun capacityBytes(mode: StegoMode, width: Int, height: Int): Int = when (mode) {
        StegoMode.MAX_CAPACITY -> LsbCodec.capacityBytes(width * height)
        StegoMode.ROBUST -> RobustCodec.capacityBytes(width, height)
    }

    /** Largest message in bytes: the capacity minus what encryption adds. */
    fun maxMessageBytes(mode: StegoMode, width: Int, height: Int): Int =
        maxOf(0, capacityBytes(mode, width, height) - CryptoBox.OVERHEAD_BYTES)

    /**
     * Encrypts [message] and embeds it. Throws [LsbCodec.StegoException] if it does not fit.
     * [pixels] is not modified.
     */
    fun hide(
        pixels: IntArray,
        width: Int,
        height: Int,
        message: ByteArray,
        passphrase: CharArray,
        mode: StegoMode,
        iterations: Int = CryptoBox.DEFAULT_ITERATIONS,
    ): IntArray {
        val blob = CryptoBox.encrypt(message, passphrase, iterations)
        return embedBlob(pixels, width, height, blob, mode)
    }

    internal fun embedBlob(pixels: IntArray, width: Int, height: Int, blob: ByteArray, mode: StegoMode): IntArray = when (mode) {
        StegoMode.MAX_CAPACITY -> LsbCodec.embed(pixels, blob)
        StegoMode.ROBUST -> RobustCodec.embed(pixels, width, height, blob)
    }

    /**
     * Finds the hidden message, whichever mode wrote it. Throws [LsbCodec.StegoException] if there is neither a
     * version-1 nor a version-2 header, and [CryptoBox.DecryptionException] for a wrong passphrase or damage.
     */
    fun reveal(pixels: IntArray, width: Int, height: Int, passphrase: CharArray): Revealed {
        val lsbBlob = try {
            LsbCodec.extract(pixels)
        } catch (_: LsbCodec.StegoException) {
            null
        }
        if (lsbBlob != null) return Revealed(CryptoBox.decrypt(lsbBlob, passphrase), StegoMode.MAX_CAPACITY)

        val robustBlob = RobustCodec.extract(pixels, width, height)      // throws StegoException: no message
        return Revealed(CryptoBox.decrypt(robustBlob, passphrase), StegoMode.ROBUST)
    }
}
