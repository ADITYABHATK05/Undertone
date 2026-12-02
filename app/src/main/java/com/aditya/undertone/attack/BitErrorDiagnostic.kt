package com.aditya.undertone.attack

import com.aditya.undertone.crypto.CryptoBox
import com.aditya.undertone.stego.LsbCodec
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.cos
import kotlin.random.Random

/**
 * Measures how badly each attack damages the hidden LSB stream, so we know how many byte errors an
 * error-correcting code would have to fix. Pure Kotlin; JPEG needs a [JpegCodec] from the platform.
 *
 * The stream is read from the attacked image the way Reveal reads it: R, G, B least-significant bits,
 * pixel by pixel in row-major order, most significant bit first. A bit "flips" when that bit differs
 * from the embedded one. For crop (and any size change) the read therefore starts at the wrong pixel,
 * which is exactly what the real decoder would see.
 */
object BitErrorDiagnostic {
    val INTENSITIES = doubleArrayOf(0.0, 0.10, 0.25, 0.50, 1.0)

    /** Same shape of stream Hide produces for a 15-byte message: 6 header bytes + 49 AES-GCM overhead + 15. */
    const val HEADER_BYTES = 6
    const val MESSAGE_BYTES = 15
    val STREAM_BYTES = HEADER_BYTES + CryptoBox.OVERHEAD_BYTES + MESSAGE_BYTES

    class Cell(
        val attack: AttackType,
        val intensity: Double,
        /** Fraction of the hidden bits that differ, averaged over the trials. */
        val bitErrorRate: Double,
        /** Bytes of the stream with at least one flipped bit: what a byte-oriented code must correct. */
        val meanByteErrors: Double,
        val maxByteErrors: Int,
        /** Of the 6 header bytes (magic + length). */
        val meanHeaderByteErrors: Double,
        /** False when the attack could not run (JPEG without a codec). */
        val measured: Boolean = true,
    )

    /**
     * A smooth 600x800 test pattern (the cover used in the earlier device tests).
     * r = 128 + 100 sin(x/9), g = 110 + 90 cos(y/11), b = 150 + 80 sin((x+y)/13).
     */
    fun defaultCover(width: Int = 600, height: Int = 800): Raster = Raster(
        width, height,
        IntArray(width * height) { i ->
            val x = i % width
            val y = i / width
            val r = (128 + 100 * sin(x / 9.0)).toInt().coerceIn(0, 255)
            val g = (110 + 90 * cos(y / 11.0)).toInt().coerceIn(0, 255)
            val b = (150 + 80 * sin((x + y) / 13.0)).toInt().coerceIn(0, 255)
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        },
    )

    /** The first [byteCount] bytes of the LSB stream of [raster], in the order LsbCodec writes them. */
    fun readStream(raster: Raster, byteCount: Int): ByteArray {
        val out = ByteArray(byteCount)
        for (bit in 0 until byteCount * 8) {
            val pixel = bit / 3
            if (pixel >= raster.pixels.size) break               // ran off the end of a small image: reads as zeros
            val shift = 16 - 8 * (bit % 3)
            val value = (raster.pixels[pixel] ushr shift) and 1
            out[bit ushr 3] = (out[bit ushr 3].toInt() or (value shl (7 - (bit and 7)))).toByte()
        }
        return out
    }

    /** Runs every attack at every intensity over [trials] differently-seeded streams hidden in [cover]. */
    fun run(cover: Raster = defaultCover(), jpeg: JpegCodec? = null, trials: Int = 10): List<Cell> {
        // Truth streams: LsbCodec.embed of pseudo-random "ciphertext", so the header is the real one.
        val embedded = (0 until trials).map { t ->
            val blob = Random(1000 + t).nextBytes(CryptoBox.OVERHEAD_BYTES + MESSAGE_BYTES)
            Raster(cover.width, cover.height, LsbCodec.embed(cover.pixels, blob))
        }
        val truth = embedded.map { readStream(it, STREAM_BYTES) }

        val cells = ArrayList<Cell>()
        for (type in AttackType.entries) {
            for (intensity in INTENSITIES) {
                if (type == AttackType.JPEG && jpeg == null) {
                    cells += Cell(type, intensity, Double.NaN, Double.NaN, 0, Double.NaN, measured = false)
                    continue
                }
                var bitErrors = 0L
                var byteErrors = 0L
                var maxBytes = 0
                var headerErrors = 0L
                for (t in 0 until trials) {
                    val attacked = Attacks.apply(type, embedded[t], intensity, jpeg)
                    val read = readStream(attacked, STREAM_BYTES)
                    var bytesThisTrial = 0
                    for (i in 0 until STREAM_BYTES) {
                        val diff = (read[i].toInt() xor truth[t][i].toInt()) and 0xFF
                        if (diff != 0) {
                            bytesThisTrial++
                            bitErrors += Integer.bitCount(diff)
                            if (i < HEADER_BYTES) headerErrors++
                        }
                    }
                    byteErrors += bytesThisTrial
                    maxBytes = maxOf(maxBytes, bytesThisTrial)
                }
                cells += Cell(
                    type, intensity,
                    bitErrorRate = bitErrors.toDouble() / (trials.toDouble() * STREAM_BYTES * 8),
                    meanByteErrors = byteErrors.toDouble() / trials,
                    maxByteErrors = maxBytes,
                    meanHeaderByteErrors = headerErrors.toDouble() / trials,
                )
            }
        }
        return cells
    }

    /** Plain-text tables: bit error rate, byte errors (mean/max of the stream), header byte errors. */
    fun format(cells: List<Cell>, trials: Int): String {
        fun table(title: String, cell: (Cell) -> String): String {
            val sb = StringBuilder(title).append('\n')
            sb.append(String.format(Locale.US, "%-8s", "attack"))
            for (i in INTENSITIES) sb.append(String.format(Locale.US, "%13s", "${(i * 100).roundToInt()}%"))
            sb.append('\n')
            for (type in AttackType.entries) {
                sb.append(String.format(Locale.US, "%-8s", type.label))
                for (i in INTENSITIES) {
                    val c = cells.first { it.attack == type && it.intensity == i }
                    sb.append(String.format(Locale.US, "%13s", if (c.measured) cell(c) else "n/a"))
                }
                sb.append('\n')
            }
            return sb.toString()
        }
        return buildString {
            append("Hidden stream: $STREAM_BYTES bytes (${STREAM_BYTES * 8} bits) = $HEADER_BYTES header + ")
            append("${CryptoBox.OVERHEAD_BYTES} AES-GCM overhead + $MESSAGE_BYTES message; $trials trials per cell\n\n")
            append(table("Bit error rate (% of hidden bits flipped)") { String.format(Locale.US, "%.1f%%", it.bitErrorRate * 100) })
            append('\n')
            append(table("Byte errors in the $STREAM_BYTES-byte stream (mean / worst of $trials)") {
                String.format(Locale.US, "%.1f / %d", it.meanByteErrors, it.maxByteErrors)
            })
            append('\n')
            append(table("Header byte errors (mean of $HEADER_BYTES: magic + length)") {
                String.format(Locale.US, "%.1f", it.meanHeaderByteErrors)
            })
        }
    }
}
