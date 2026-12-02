package com.aditya.undertone.vault

import com.aditya.undertone.crypto.CryptoBox
import com.aditya.undertone.stego.LsbCodec
import com.aditya.undertone.stego.RobustCodec
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import javax.imageio.ImageIO

/**
 * Manual check of real files saved by an earlier build. Skipped unless UNDERTONE_OLD_FILE is set.
 *
 *   UNDERTONE_OLD_FILE        one path, or several separated by the OS path separator (";" on Windows)
 *   UNDERTONE_OLD_PASSPHRASE  the passphrase to try (optional: without it only detection is reported)
 *
 * Prints, per file, which format was detected and whether the passphrase decrypts it. It never prints the
 * passphrase or the message, and the passphrase is never written anywhere by this test.
 */
class OldFileCheckTest {
    @Test fun oldFiles() {
        val paths = System.getenv("UNDERTONE_OLD_FILE")
        assumeTrue(paths != null)
        val passphrase = System.getenv("UNDERTONE_OLD_PASSPHRASE")?.takeIf { it.isNotEmpty() }?.toCharArray()
        println("passphrase supplied: ${if (passphrase != null) "yes" else "NO - detection only"}")

        for (path in paths!!.split(File.pathSeparator).filter { it.isNotBlank() }) {
            println("\n--- ${File(path).name}")
            val img = ImageIO.read(File(path))
            val w = img.width
            val h = img.height
            val px = IntArray(w * h)
            img.getRGB(0, 0, w, h, px, 0, w)
            for (i in px.indices) px[i] = px[i] or (0xFF shl 24)

            println("file: ${File(path).length()} bytes, $w x $h px")
            val lsb = try {
                "found, ${LsbCodec.extract(px).size} bytes"
            } catch (e: LsbCodec.StegoException) {
                "none (${e.message})"
            }
            println("version-1 (LSB, \"SV\" magic) stream: $lsb")
            val robust = try {
                "found, ${RobustCodec.extract(px, w, h).size} bytes"
            } catch (e: LsbCodec.StegoException) {
                "none (${e.message})"
            }
            println("version-2 (robust, \"UT\" header) stream: $robust")

            if (passphrase == null) {
                println("decrypt: not attempted")
                continue
            }
            val verdict = try {
                val r = Vault.reveal(px, w, h, passphrase)
                "DECRYPTS - ${r.mode.label} mode, ${r.message.size} bytes of text"
            } catch (e: CryptoBox.DecryptionException) {
                "DOES NOT DECRYPT - a stream was found but this passphrase is wrong (or the file was altered)"
            } catch (e: LsbCodec.StegoException) {
                "NO HIDDEN MESSAGE FOUND"
            }
            println("decrypt: $verdict")
        }
    }
}
