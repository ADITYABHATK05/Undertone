package com.aditya.undertone.attack

import com.aditya.undertone.stego.DctEmbedder
import com.aditya.undertone.stego.SpreadSpectrumEmbedder
import kotlin.random.Random

/** Any scheme that hides a byte stream in a [Raster], so the same attack diagnostic can compare them. */
interface StreamEmbedder {
    val name: String
    fun embed(cover: Raster, stream: ByteArray): Raster
    fun extract(image: Raster, byteCount: Int): ByteArray
}

class DctQimStreamEmbedder(private val params: DctEmbedder.Params = DctEmbedder.Params(), label: String? = null) : StreamEmbedder {
    override val name = label ?: "DCT-QIM step ${params.step.toInt()} ${params.coefficients} ${if (params.soft) "soft" else "majority"}"
    override fun embed(cover: Raster, stream: ByteArray) =
        Raster(cover.width, cover.height, DctEmbedder.embed(cover.pixels, cover.width, cover.height, stream, params))

    override fun extract(image: Raster, byteCount: Int) =
        DctEmbedder.extract(image.pixels, image.width, image.height, byteCount, params)
}

class SpreadSpectrumStreamEmbedder(
    private val params: SpreadSpectrumEmbedder.Params = SpreadSpectrumEmbedder.Params(),
    label: String? = null,
) : StreamEmbedder {
    override val name = label ?: "Spread-spectrum amplitude ${params.amplitude.toInt()} ${params.coefficients}"
    override fun embed(cover: Raster, stream: ByteArray) =
        Raster(cover.width, cover.height, SpreadSpectrumEmbedder.embed(cover.pixels, cover.width, cover.height, stream, params))

    override fun extract(image: Raster, byteCount: Int) =
        SpreadSpectrumEmbedder.extract(image.pixels, image.width, image.height, byteCount, params)
}

/** The same measurement as [BitErrorDiagnostic], for an arbitrary [StreamEmbedder]. */
object EmbeddingDiagnostic {
    /** A stream shaped like Hide's for a 15-byte message: "SV" magic, 4-byte length (64), 64 pseudo-random bytes. */
    fun streamFor(trial: Int): ByteArray {
        val blob = Random(1000 + trial).nextBytes(BitErrorDiagnostic.STREAM_BYTES - BitErrorDiagnostic.HEADER_BYTES)
        return byteArrayOf(0x53, 0x56, 0, 0, 0, blob.size.toByte()) + blob
    }

    /** PSNR in dB of the cover after embedding the trial-0 stream (dB, or infinity if nothing changed). */
    fun embeddingPsnr(cover: Raster, embedder: StreamEmbedder): Double =
        Metrics.psnr(cover, embedder.embed(cover, streamFor(0)))!!

    fun run(
        cover: Raster,
        embedder: StreamEmbedder,
        jpeg: JpegCodec? = null,
        trials: Int = 10,
        attacks: List<AttackType> = AttackType.entries,
        intensities: DoubleArray = BitErrorDiagnostic.INTENSITIES,
    ): List<BitErrorDiagnostic.Cell> {
        val n = BitErrorDiagnostic.STREAM_BYTES
        val streams = (0 until trials).map { streamFor(it) }
        val embedded = streams.map { embedder.embed(cover, it) }
        val cells = ArrayList<BitErrorDiagnostic.Cell>()
        for (type in attacks) {
            for (intensity in intensities) {
                if (type == AttackType.JPEG && jpeg == null) {
                    cells += BitErrorDiagnostic.Cell(type, intensity, Double.NaN, Double.NaN, 0, Double.NaN, measured = false)
                    continue
                }
                var bitErrors = 0L
                var byteErrors = 0L
                var maxBytes = 0
                var headerErrors = 0L
                for (t in 0 until trials) {
                    val attacked = Attacks.apply(type, embedded[t], intensity, jpeg)
                    val read = embedder.extract(attacked, n)
                    var bytesThisTrial = 0
                    for (i in 0 until n) {
                        val diff = (read[i].toInt() xor streams[t][i].toInt()) and 0xFF
                        if (diff != 0) {
                            bytesThisTrial++
                            bitErrors += Integer.bitCount(diff)
                            if (i < BitErrorDiagnostic.HEADER_BYTES) headerErrors++
                        }
                    }
                    byteErrors += bytesThisTrial
                    maxBytes = maxOf(maxBytes, bytesThisTrial)
                }
                cells += BitErrorDiagnostic.Cell(
                    type, intensity,
                    bitErrorRate = bitErrors.toDouble() / (trials.toDouble() * n * 8),
                    meanByteErrors = byteErrors.toDouble() / trials,
                    maxByteErrors = maxBytes,
                    meanHeaderByteErrors = headerErrors.toDouble() / trials,
                )
            }
        }
        return cells
    }

    /** Compact one-line-per-attack view: bit error rate (%) at each intensity. */
    fun berRow(cells: List<BitErrorDiagnostic.Cell>, type: AttackType): String =
        BitErrorDiagnostic.INTENSITIES.joinToString("  ") { i ->
            val c = cells.first { it.attack == type && it.intensity == i }
            if (c.measured) String.format(java.util.Locale.US, "%5.1f", c.bitErrorRate * 100) else "  n/a"
        }
}
