package com.aditya.undertone.vault

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aditya.undertone.android.JpegBitmapCodec
import com.aditya.undertone.attack.Attacks
import com.aditya.undertone.attack.BitErrorDiagnostic
import com.aditya.undertone.attack.Raster
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * On a real device: Hide and Reveal in both modes, with the platform JPEG codec and the platform's speed.
 * Results go to logcat under "UndertoneVault"; the assertions fail the run if a robust file does not survive.
 */
@RunWith(AndroidJUnit4::class)
class RobustVaultDeviceTest {
    private fun log(s: String) = Log.i("UndertoneVault", s)
    private val message = "Meet me at 5 PM".toByteArray()
    private val pass = "hunter22".toCharArray()

    @Test fun bothModesWithTheRealJpegCodec() {
        val cover = BitErrorDiagnostic.defaultCover(1131, 1600)
        val outcomes = ArrayList<String>()
        for (mode in StegoMode.entries) {
            val t0 = System.nanoTime()
            val stego = Raster(cover.width, cover.height, Vault.hide(cover.pixels, cover.width, cover.height, message, pass, mode, iterations = 1000))
            val hideMs = (System.nanoTime() - t0) / 1_000_000
            val t1 = System.nanoTime()
            val plain = Vault.reveal(stego.pixels, stego.width, stego.height, pass)
            val revealMs = (System.nanoTime() - t1) / 1_000_000
            assertEquals(String(message), String(plain.message))
            assertEquals(mode, plain.mode)
            log("$mode: hide ${hideMs} ms (1000 PBKDF2 iterations), reveal ${revealMs} ms, 1131x1600")

            for (intensity in doubleArrayOf(0.0, 0.10, 0.25, 0.50, 1.0)) {
                val q = Attacks.jpegQuality(intensity)
                val attacked = JpegBitmapCodec.roundTrip(stego, q)
                val verdict = try {
                    val found = Vault.reveal(attacked.pixels, attacked.width, attacked.height, pass)
                    if (String(found.message) == String(message)) "RECOVERED (${found.mode.label})" else "WRONG TEXT"
                } catch (e: Exception) {
                    "not recovered (${e.javaClass.simpleName})"
                }
                outcomes += "$mode  JPEG q$q (intensity ${(intensity * 100).toInt()}%): $verdict"
                log("$mode  JPEG q$q (intensity ${(intensity * 100).toInt()}%): $verdict")
                if (mode == StegoMode.ROBUST && intensity <= 0.50) {
                    assertEquals("robust must survive JPEG q$q", true, verdict.startsWith("RECOVERED"))
                }
            }
        }
    }
}
