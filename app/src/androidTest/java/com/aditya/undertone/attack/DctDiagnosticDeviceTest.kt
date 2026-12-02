package com.aditya.undertone.attack

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aditya.undertone.android.JpegBitmapCodec
import com.aditya.undertone.stego.DctEmbedder
import com.aditya.undertone.stego.SpreadSpectrumEmbedder
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

/**
 * Runs the robust-embedding diagnostic on a device so the JPEG rows use the real platform codec.
 * Output goes to logcat under the tag "UndertoneDCT".
 */
@RunWith(AndroidJUnit4::class)
class DctDiagnosticDeviceTest {
    private val trials = 10
    private fun log(line: String) = Log.i("UndertoneDCT", line)

    private val low = listOf(1 to 1, 0 to 2)
    private val lowMid = listOf(2 to 1, 1 to 2)

    private fun qim(step: Double, coefs: List<Pair<Int, Int>> = DctEmbedder.MID_PAIR) =
        DctQimStreamEmbedder(DctEmbedder.Params(step = step, coefficients = coefs))

    private fun ss(amp: Double, coefs: List<Pair<Int, Int>> = DctEmbedder.MID_PAIR) =
        SpreadSpectrumStreamEmbedder(SpreadSpectrumEmbedder.Params(amplitude = amp, coefficients = coefs))

    @Test fun jpegRowsAndFullTables() {
        val cover = BitErrorDiagnostic.defaultCover()
        val ladder = BitErrorDiagnostic.INTENSITIES.joinToString("  ") { String.format(Locale.US, "%5s", "${(it * 100).toInt()}%") }

        log("=== JPEG only, real Android codec. bit error rate %   intensities: $ladder")
        for (e in listOf(qim(48.0), qim(64.0), qim(64.0, lowMid), ss(16.0), ss(16.0, low), ss(16.0, lowMid))) {
            val cells = EmbeddingDiagnostic.run(cover, e, JpegBitmapCodec, trials, listOf(AttackType.JPEG))
            val bytes = cells.joinToString("  ") { String.format(Locale.US, "%5.1f", it.meanByteErrors) }
            log(String.format(Locale.US, "%-58s %s    | mean byte errors of 70: %s", e.name, EmbeddingDiagnostic.berRow(cells, AttackType.JPEG), bytes))
        }

        for (e in listOf(qim(64.0), ss(16.0, low))) {
            log("")
            log("=== FULL TABLES (device) for ${e.name}")
            val cells = EmbeddingDiagnostic.run(cover, e, JpegBitmapCodec, trials)
            BitErrorDiagnostic.format(cells, trials).lines().forEach { log(it) }
        }
    }
}
