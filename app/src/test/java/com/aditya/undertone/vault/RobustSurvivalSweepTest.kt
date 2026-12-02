package com.aditya.undertone.vault

import com.aditya.undertone.attack.AttackType
import com.aditya.undertone.attack.Attacks
import com.aditya.undertone.attack.BitErrorDiagnostic
import com.aditya.undertone.attack.Raster
import com.aditya.undertone.stego.LsbCodec
import com.aditya.undertone.stego.RobustCodec
import org.junit.Assume.assumeTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Exploration, not a regression test: for the Robust format, how many payload bits are wrong after each
 * attack, for several image sizes and message lengths (that is, several copy counts).
 * Skipped unless UNDERTONE_SWEEP=1. AES-GCM needs every bit right, so any non-zero count means "not recovered".
 */
class RobustSurvivalSweepTest {
    private fun blobOf(n: Int, seed: Int) = Random(seed).nextBytes(n)

    private fun wrongBits(a: ByteArray, b: ByteArray): Int {
        var n = 0
        for (i in a.indices) n += Integer.bitCount((a[i].toInt() xor b[i].toInt()) and 0xFF)
        return n
    }

    private fun bitsWrong(blob: ByteArray, read: () -> ByteArray): String = try {
        val got = read()
        if (got.size != blob.size) "len?" else wrongBits(blob, got).toString()
    } catch (_: LsbCodec.StegoException) {
        "nohdr"
    }

    /** "plain/weighted": wrong payload bits with the old equal-weight decoder and with the header-trained one. */
    private fun cell(r: Raster, blob: ByteArray, type: AttackType, i: Double): String {
        val a = Attacks.apply(type, r, i)
        val plain = bitsWrong(blob) { RobustCodec.extractUnweighted(a.pixels, a.width, a.height) }
        val weighted = bitsWrong(blob) { RobustCodec.extract(a.pixels, a.width, a.height) }
        return "$plain/$weighted"
    }

    @Test fun sweep() {
        assumeTrue(System.getenv("UNDERTONE_SWEEP") == "1")
        val cases = listOf(
            Triple("600x800, blob at capacity (60 B)", BitErrorDiagnostic.defaultCover(), 60),
            Triple("1131x1600, blob 64 B (message 15)", BitErrorDiagnostic.defaultCover(1131, 1600), 64),
            Triple("1131x1600, blob at capacity (259 B)", BitErrorDiagnostic.defaultCover(1131, 1600), 259),
        )
        val attacks = listOf(
            "blur r1" to (AttackType.BLUR to 1.0 / 6), "blur r2" to (AttackType.BLUR to 2.0 / 6), "blur r3" to (AttackType.BLUR to 0.5),
            "blur r4" to (AttackType.BLUR to 4.0 / 6), "blur r5" to (AttackType.BLUR to 5.0 / 6), "blur r6" to (AttackType.BLUR to 1.0), "noise 10%" to (AttackType.NOISE to 0.1), "noise 100%" to (AttackType.NOISE to 1.0),
            "resize 50%" to (AttackType.RESIZE to 0.5), "resize 100%" to (AttackType.RESIZE to 1.0),
        )
        for ((name, cover, n) in cases) {
            val copies = (DctSizes.blocks(cover) - RobustCodec.HEADER_BLOCKS) / (n * 8)
            println("\n$name  (~$copies copies per payload bit)   wrong payload bits, old decoder / weighted decoder (0 = AES-GCM would pass)")
            for (trial in 0 until 5) {
                val blob = blobOf(n, 100 + trial)
                val stego = Raster(cover.width, cover.height, RobustCodec.embed(cover.pixels, cover.width, cover.height, blob))
                println("  trial $trial: " + attacks.joinToString("  ") { (label, a) -> "$label=${cell(stego, blob, a.first, a.second)}" })
            }
        }
    }

    /** How often does blur radius 3 leave at least one wrong payload bit (so AES-GCM would reject it)? */
    @Test fun blurRadiusThreeFailureRate() {
        assumeTrue(System.getenv("UNDERTONE_SWEEP") == "1")
        val cover = BitErrorDiagnostic.defaultCover(1131, 1600)
        for ((label, n) in listOf("64 B blob (15-byte message), ~52 copies" to 64, "128 B blob, ~26 copies" to 128, "259 B blob = capacity, ~13 copies" to 259)) {
            var failures = 0
            val runs = 40
            for (seed in 0 until runs) {
                val blob = blobOf(n, 5000 + seed)
                val stego = RobustCodec.embed(cover.pixels, cover.width, cover.height, blob)
                val a = Attacks.apply(AttackType.BLUR, Raster(cover.width, cover.height, stego), 0.5)
                val ok = try { wrongBits(blob, RobustCodec.extract(a.pixels, a.width, a.height)) == 0 } catch (_: LsbCodec.StegoException) { false }
                if (!ok) failures++
            }
            println("blur r3, 1131x1600, $label: $failures of $runs runs fail")
        }
    }
}

private object DctSizes {
    fun blocks(r: Raster) = (r.width / 8) * (r.height / 8)
}
