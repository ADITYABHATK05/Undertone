package com.aditya.undertone.stego

/**
 * The "Robust" stream format (version 2): spread-spectrum embedding in the low-frequency DCT
 * coefficients (1,1) and (0,2), amplitude 16. Pure Kotlin, no Android imports.
 *
 * The decoder must know how many bits the payload has before it can tell which blocks carry which bit,
 * so the stream is split into two block sets, both scattered over the image by a seeded permutation:
 *
 *   header  - the first [HEADER_BLOCKS] blocks. 6 bytes: 'U' 'T' [FORMAT_VERSION] lengthHi lengthLo crc8,
 *             each bit repeated [HEADER_COPIES] times (twice the payload redundancy), so the length survives
 *             damage that the payload also survives. The CRC covers version and length.
 *   payload - every remaining block. Each payload bit is repeated in at least [PAYLOAD_COPIES] blocks
 *             (more for short payloads: all remaining blocks are used).
 *
 * Version 1 is the unchanged LSB format ("SV" magic, no version byte), so the two are told apart by magic.
 *
 * Polarity: damage such as a box blur of radius 3 flips the sign of the whole signal, which reads every bit
 * inverted, and a larger blur can flip one coefficient but not the other. [extract] therefore tries every
 * combination of per-coefficient signs on the header (all-positive first, then all-negative, then the mixed
 * ones) and accepts the one whose magic, version and CRC are valid.
 *
 * Weighting: once the header is known it is a training sequence. For each coefficient it tells how strongly the
 * embedded signal survived (mean) and how noisy that coefficient is (variance), and the payload is then read with
 * weights mean/variance, so a coefficient that blur flattened or flipped counts for little or counts backwards,
 * instead of dragging down a plain sum. This is decoder-only: the stream format is unchanged.
 */
object RobustCodec {
    const val FORMAT_VERSION = 2

    /** Every payload bit is repeated in at least this many blocks (the figure used in the robustness report). */
    const val PAYLOAD_COPIES = 13

    /** Header bits get twice the redundancy of payload bits. */
    const val HEADER_COPIES = 2 * PAYLOAD_COPIES

    const val AMPLITUDE = 16.0

    /** Low-frequency pair as (u horizontal, v vertical): the most blur- and resize-tolerant choice in the report. */
    val COEFFICIENTS: List<Pair<Int, Int>> = listOf(1 to 1, 0 to 2)

    const val HEADER_BYTES = 6
    const val HEADER_BITS = HEADER_BYTES * 8
    const val HEADER_BLOCKS = HEADER_BITS * HEADER_COPIES

    /** The length field is 16 bits. */
    const val MAX_PAYLOAD_BYTES = 0xFFFF

    private const val MAGIC_0 = 0x55 // 'U'
    private const val MAGIC_1 = 0x54 // 'T'

    private val params = SpreadSpectrumEmbedder.Params(amplitude = AMPLITUDE, coefficients = COEFFICIENTS)

    /** Largest payload (the encrypted blob) that fits with at least [PAYLOAD_COPIES] copies per bit. */
    fun capacityBytes(width: Int, height: Int): Int {
        val usable = DctEmbedder.blockCount(width, height) - HEADER_BLOCKS
        if (usable < 8 * PAYLOAD_COPIES) return 0
        return minOf(MAX_PAYLOAD_BYTES, usable / (8 * PAYLOAD_COPIES))
    }

    /** Returns a new pixel array with [payload] embedded; [pixels] is not modified. */
    fun embed(pixels: IntArray, width: Int, height: Int, payload: ByteArray): IntArray {
        require(pixels.size == width * height)
        val capacity = capacityBytes(width, height)
        if (payload.isEmpty() || payload.size > capacity) {
            throw LsbCodec.StegoException("Payload of ${payload.size} bytes exceeds robust capacity of $capacity bytes")
        }
        val plan = SpreadSpectrumEmbedder.Plan(width, height, params)
        val out = pixels.copyOf()
        SpreadSpectrumEmbedder.embedRange(out, plan, header(payload.size), 0, HEADER_BLOCKS, params)
        SpreadSpectrumEmbedder.embedRange(out, plan, payload, HEADER_BLOCKS, plan.blocks, params)
        return out
    }

    /**
     * Reads a payload written by [embed]. Throws [LsbCodec.StegoException] if there is no valid version-2 header.
     * The result is only as good as the damage allows: the caller's AES-GCM check decides whether it is intact.
     */
    fun extract(pixels: IntArray, width: Int, height: Int): ByteArray {
        require(pixels.size == width * height)
        val plan = SpreadSpectrumEmbedder.Plan(width, height, params)
        if (plan.blocks - HEADER_BLOCKS < 8) throw LsbCodec.StegoException("Image too small")

        val header = SpreadSpectrumEmbedder.chipped(pixels, plan, 0, HEADER_BLOCKS, params)
        for (signs in signPatterns(header.size)) {
            val headerBytes = decodeHeader(header, signs)
            val length = parseHeader(headerBytes) ?: continue
            val bits = length * 8
            if (bits > plan.blocks - HEADER_BLOCKS) continue                  // cannot be a real length for this image
            val weights = learnWeights(header, headerBytes, signs)
            val payload = SpreadSpectrumEmbedder.chipped(pixels, plan, HEADER_BLOCKS, plan.blocks, params)
            return decodePayload(payload, bits, weights)
        }
        throw LsbCodec.StegoException("No hidden data found")
    }

    /** The decoder before weighting: equal weights and one polarity for the whole image. Kept to measure the difference. */
    internal fun extractUnweighted(pixels: IntArray, width: Int, height: Int): ByteArray {
        require(pixels.size == width * height)
        val plan = SpreadSpectrumEmbedder.Plan(width, height, params)
        if (plan.blocks - HEADER_BLOCKS < 8) throw LsbCodec.StegoException("Image too small")
        val headerStat = SpreadSpectrumEmbedder.correlate(pixels, plan, HEADER_BITS, 0, HEADER_BLOCKS, params)
        for (invert in booleanArrayOf(false, true)) {
            val length = parseHeader(SpreadSpectrumEmbedder.bytesOf(headerStat, invert)) ?: continue
            val bits = length * 8
            if (bits > plan.blocks - HEADER_BLOCKS) continue
            val stat = SpreadSpectrumEmbedder.correlate(pixels, plan, bits, HEADER_BLOCKS, plan.blocks, params)
            return SpreadSpectrumEmbedder.bytesOf(stat, invert)
        }
        throw LsbCodec.StegoException("No hidden data found")
    }

    /** Every +-1 sign per coefficient, starting with all positive, then all negative (a global inversion). */
    private fun signPatterns(count: Int): List<DoubleArray> {
        val all = (0 until (1 shl count)).map { m -> DoubleArray(count) { j -> if ((m ushr j) and 1 == 0) 1.0 else -1.0 } }
        val allPositive = all.first { p -> p.all { it > 0 } }
        val allNegative = all.first { p -> p.all { it < 0 } }
        return listOf(allPositive, allNegative) + all.filter { it !== allPositive && it !== allNegative }
    }

    private fun decodeHeader(header: Array<DoubleArray>, signs: DoubleArray): ByteArray {
        val stat = DoubleArray(HEADER_BITS)
        for (k in 0 until HEADER_BLOCKS) {
            var sum = 0.0
            for (j in header.indices) sum += signs[j] * header[j][k]
            stat[k % HEADER_BITS] += sum
        }
        return SpreadSpectrumEmbedder.bytesOf(stat, invert = false)
    }

    /**
     * Per coefficient: mean / variance of (the known header bit's sign) * (chip * received value). The mean is how
     * much of the embedded signal arrived (negative if the damage flipped it), the variance is how noisy it is.
     */
    private fun learnWeights(header: Array<DoubleArray>, headerBytes: ByteArray, signs: DoubleArray): DoubleArray {
        val weights = DoubleArray(header.size)
        for (j in header.indices) {
            var sum = 0.0
            var sumSquares = 0.0
            for (k in 0 until HEADER_BLOCKS) {
                val i = k % HEADER_BITS
                val bit = (headerBytes[i ushr 3].toInt() ushr (7 - (i and 7))) and 1
                val x = (2 * bit - 1) * header[j][k]
                sum += x
                sumSquares += x * x
            }
            val mean = sum / HEADER_BLOCKS
            val variance = sumSquares / HEADER_BLOCKS - mean * mean
            weights[j] = if (variance > 1e-9 && mean.isFinite()) mean / variance else signs[j]
        }
        // A degenerate header (nothing arrived on any coefficient): fall back to the signs that decoded it.
        return if (weights.all { it == 0.0 || !it.isFinite() }) signs else weights
    }

    private fun decodePayload(payload: Array<DoubleArray>, bits: Int, weights: DoubleArray): ByteArray {
        val stat = DoubleArray(bits)
        for (t in payload[0].indices) {
            var sum = 0.0
            for (j in payload.indices) sum += weights[j] * payload[j][t]
            stat[t % bits] += sum
        }
        return SpreadSpectrumEmbedder.bytesOf(stat, invert = false)
    }

    internal fun header(length: Int): ByteArray {
        require(length in 1..MAX_PAYLOAD_BYTES)
        val body = byteArrayOf(FORMAT_VERSION.toByte(), (length ushr 8).toByte(), length.toByte())
        return byteArrayOf(MAGIC_0.toByte(), MAGIC_1.toByte()) + body + crc8(body)
    }

    /** The payload length if [h] is a valid version-2 header, otherwise null. */
    internal fun parseHeader(h: ByteArray): Int? {
        if (h.size != HEADER_BYTES) return null
        if (h[0] != MAGIC_0.toByte() || h[1] != MAGIC_1.toByte() || h[2] != FORMAT_VERSION.toByte()) return null
        val body = h.copyOfRange(2, 5)
        if (crc8(body) != h[5]) return null
        val length = ((h[3].toInt() and 0xFF) shl 8) or (h[4].toInt() and 0xFF)
        return if (length == 0) null else length
    }

    /** CRC-8, polynomial 0x07. */
    internal fun crc8(data: ByteArray): Byte {
        var crc = 0
        for (b in data) {
            crc = crc xor (b.toInt() and 0xFF)
            repeat(8) { crc = if (crc and 0x80 != 0) ((crc shl 1) xor 0x07) and 0xFF else (crc shl 1) and 0xFF }
        }
        return crc.toByte()
    }
}
