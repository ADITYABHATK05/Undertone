package com.aditya.undertone.attack

import com.aditya.undertone.crypto.CryptoBox
import com.aditya.undertone.stego.LsbCodec
import com.aditya.undertone.vault.StegoMode
import com.aditya.undertone.vault.Vault

sealed interface RecoveryResult {
    /** [mode] is the format the message was found in (Reveal detects it, so does the Attack tab). */
    data class Recovered(val message: String, val mode: StegoMode) : RecoveryResult

    /**
     * [cause] is the exception Reveal would show: [LsbCodec.StegoException] (no hidden data or a
     * corrupt header) or [CryptoBox.DecryptionException] (wrong passphrase or altered image).
     * The UI maps it with the same wording the Reveal tab uses.
     */
    data class NotRecoverable(val cause: Throwable) : RecoveryResult
}

object Recovery {
    /** Same pipeline as Reveal: detect the mode, extract the stream, then decrypt it with [passphrase]. */
    fun attempt(raster: Raster, passphrase: CharArray): RecoveryResult = try {
        val revealed = Vault.reveal(raster.pixels, raster.width, raster.height, passphrase)
        RecoveryResult.Recovered(String(revealed.message, Charsets.UTF_8), revealed.mode)
    } catch (e: LsbCodec.StegoException) {
        RecoveryResult.NotRecoverable(e)
    } catch (e: CryptoBox.DecryptionException) {
        RecoveryResult.NotRecoverable(e)
    }
}

class AttackOutcome(
    val attacked: Raster,
    /** dB, [Double.POSITIVE_INFINITY] if identical, or null if the size changed. */
    val psnr: Double?,
    val recovery: RecoveryResult,
)

object AttackSimulator {
    fun run(
        stego: Raster,
        type: AttackType,
        intensity: Double,
        passphrase: CharArray,
        jpeg: JpegCodec? = null,
    ): AttackOutcome {
        val attacked = Attacks.apply(type, stego, intensity, jpeg)
        return AttackOutcome(attacked, Metrics.psnr(stego, attacked), Recovery.attempt(attacked, passphrase))
    }
}
