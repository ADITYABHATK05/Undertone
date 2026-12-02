package com.aditya.undertone.attack

import com.aditya.undertone.stego.DctEmbedder
import com.aditya.undertone.stego.SpreadSpectrumEmbedder
import org.junit.Assume.assumeTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Exploration, not a regression test: prints PSNR per step size and a compact bit-error table per
 * configuration. Skipped unless the environment variable UNDERTONE_SWEEP=1 is set, e.g.
 *   UNDERTONE_SWEEP=1 ./gradlew test --tests "*RobustEmbeddingSweepTest*"
 * The output is in the test report's standard output.
 */
class RobustEmbeddingSweepTest {
    private val pattern = BitErrorDiagnostic.defaultCover()

    /** The test pattern plus seeded texture noise (sigma ~ 10), as a rough stand-in for a photo. */
    private val textured: Raster = run {
        val rnd = Random(77)
        Raster(
            pattern.width, pattern.height,
            IntArray(pattern.pixels.size) { i ->
                val p = pattern.pixels[i]
                fun ch(s: Int) = (((p shr s) and 0xFF) + ((rnd.nextDouble() + rnd.nextDouble() + rnd.nextDouble() - 1.5) * 20).toInt()).coerceIn(0, 255)
                (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
            },
        )
    }

    /** A smooth sky-like gradient: no texture to hide a modulation, so the worst case for visibility. */
    private val smooth: Raster = Raster(
        pattern.width, pattern.height,
        IntArray(pattern.width * pattern.height) { i ->
            val x = i % pattern.width
            val y = i / pattern.width
            (0xFF shl 24) or ((100 + x * 80 / pattern.width) shl 16) or ((140 + y * 60 / pattern.height) shl 8) or 200
        },
    )

    private val low: List<Pair<Int, Int>> = listOf(1 to 1, 0 to 2)
    private val lowMid: List<Pair<Int, Int>> = listOf(2 to 1, 1 to 2)

    private fun qim(step: Double, coefs: List<Pair<Int, Int>> = DctEmbedder.MID_PAIR, soft: Boolean = false) =
        DctQimStreamEmbedder(DctEmbedder.Params(step = step, coefficients = coefs, soft = soft))

    private fun ss(amp: Double, coefs: List<Pair<Int, Int>> = DctEmbedder.MID_PAIR) =
        SpreadSpectrumStreamEmbedder(SpreadSpectrumEmbedder.Params(amplitude = amp, coefficients = coefs))

    @Test fun sweep() {
        assumeTrue(System.getenv("UNDERTONE_SWEEP") == "1")

        println("=== PSNR (dB) of the embedded image vs the original ===")
        println(String.format("%-52s %10s %10s %10s", "embedder", "pattern", "textured", "smooth"))
        val psnrConfigs: List<StreamEmbedder> =
            listOf(16.0, 24.0, 32.0, 48.0, 64.0, 96.0).map { qim(it) } +
                listOf(64.0).map { qim(it, lowMid) } + listOf(64.0).map { qim(it, low) } +
                listOf(8.0, 16.0, 24.0, 32.0).map { ss(it) } + listOf(ss(24.0, low), ss(16.0, low), ss(16.0, lowMid), ss(24.0, lowMid))
        for (e in psnrConfigs) {
            println(
                String.format(
                    java.util.Locale.US, "%-52s %10.2f %10.2f %10.2f", e.name,
                    EmbeddingDiagnostic.embeddingPsnr(pattern, e), EmbeddingDiagnostic.embeddingPsnr(textured, e),
                    EmbeddingDiagnostic.embeddingPsnr(smooth, e),
                ),
            )
        }

        val ladder = BitErrorDiagnostic.INTENSITIES.joinToString("  ") { String.format("%5s", "${(it * 100).toInt()}%") }
        fun ber(title: String, e: StreamEmbedder, cover: Raster = pattern) {
            val cells = EmbeddingDiagnostic.run(cover, e, jpeg = null, trials = 10)
            println("\n--- $title  [${e.name}]   bit error rate %   intensities: $ladder")
            for (t in AttackType.entries.filter { it != AttackType.JPEG }) {
                println(String.format("%-8s %s", t.label, EmbeddingDiagnostic.berRow(cells, t)))
            }
        }

        println("\n=== Bit error rate on the test pattern (JPEG needs the device) ===")
        for (s in listOf(32.0, 48.0, 64.0, 96.0)) ber("QIM mid, majority, step ${s.toInt()}", qim(s))
        ber("QIM mid, SOFT", qim(64.0, soft = true))
        ber("QIM low-mid pair", qim(64.0, lowMid))
        ber("QIM low pair", qim(64.0, low))
        ber("Spread spectrum mid amp 16", ss(16.0))
        ber("Spread spectrum mid amp 24", ss(24.0))
        ber("Spread spectrum low amp 24", ss(24.0, low))
        ber("Spread spectrum low amp 16", ss(16.0, low))
        ber("Spread spectrum low-mid amp 16", ss(16.0, lowMid))
        ber("Spread spectrum low-mid amp 24", ss(24.0, lowMid))

        println("\n=== Same, on the TEXTURED cover (host interference) ===")
        ber("QIM mid, majority, step 64", qim(64.0), textured)
        ber("Spread spectrum mid amp 24", ss(24.0), textured)
    }

    /** Writes a side-by-side crop (2x) of original | QIM 64 | SS mid 16 | SS low 24, plus |difference| x10, to $UNDERTONE_OUT. */
    @Test fun montage() {
        assumeTrue(System.getenv("UNDERTONE_SWEEP") == "1")
        val out = System.getenv("UNDERTONE_OUT") ?: return
        // all about 39 dB, so visibility is the only variable: QIM 48 (39.05), SS mid 16 (39.20), SS low 16 (39.26), SS low-mid 16 (38.95)
        val embedders = listOf(qim(48.0), ss(16.0), ss(16.0, low), ss(16.0, lowMid))
        val covers = listOf(pattern, smooth)
        val cell = 160
        val zoom = 2
        val panel = cell * zoom
        val rows = covers.size * 2
        val img = java.awt.image.BufferedImage(panel * 5, panel * rows, java.awt.image.BufferedImage.TYPE_INT_RGB)
        fun draw(r: Raster, col: Int, row: Int, amplify: Raster? = null) {
            for (y in 0 until panel) for (x in 0 until panel) {
                val sx = 200 + x / zoom
                val sy = 300 + y / zoom
                var p = r.pixels[sy * r.width + sx]
                if (amplify != null) {
                    val q = amplify.pixels[sy * r.width + sx]
                    fun d(s: Int) = (Math.abs(((p shr s) and 0xFF) - ((q shr s) and 0xFF)) * 10).coerceIn(0, 255)
                    p = (d(16) shl 16) or (d(8) shl 8) or d(0)
                }
                img.setRGB(col * panel + x, row * panel + y, p and 0xFFFFFF)
            }
        }
        for ((ci, cover) in covers.withIndex()) {
            draw(cover, 0, ci * 2)
            for ((ei, e) in embedders.withIndex()) {
                val emb = e.embed(cover, EmbeddingDiagnostic.streamFor(0))
                draw(emb, ei + 1, ci * 2)
                draw(emb, ei + 1, ci * 2 + 1, amplify = cover)
            }
        }
        javax.imageio.ImageIO.write(img, "png", java.io.File(out))
    }
}
