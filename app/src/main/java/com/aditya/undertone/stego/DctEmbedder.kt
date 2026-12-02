package com.aditya.undertone.stego

import kotlin.math.round
import kotlin.random.Random

/**
 * Robust-ish embedding in the luminance (Y) channel using 8x8 block DCT and quantisation index
 * modulation (QIM). PROTOTYPE: not wired into Hide or Reveal. Pure Kotlin, no Android imports.
 *
 * Each 8x8 block of Y carries ONE bit. The bit is written into a pair of mid-frequency DCT
 * coefficients by snapping each to one of two interleaved lattices of spacing [Params.step]:
 * bit 0 -> multiples of step, bit 1 -> multiples of step offset by step/2. The decoder measures the
 * distance to each lattice. Every payload bit is repeated across many blocks (all blocks are used,
 * so a short payload gets many copies) and the copies are combined by majority vote.
 *
 * The blocks that carry a given bit are scattered over the whole image by a seeded permutation, so a
 * local patch of damage is spread across many bits instead of wiping out one.
 *
 * Only luminance changes: the same delta is added to R, G and B, so chroma is untouched.
 * Pixels clipped at 0 or 255 lose some of the change, so very dark or very bright regions are weaker.
 * The payload length is not stored: the caller must know it (see the report for the header discussion).
 */
object DctEmbedder {
    const val BLOCK = 8

    /** QIM lattice spacing. Larger survives more damage but is more visible (PSNR ~ 10 log10(384 * 255^2 / step^2)). */
    const val DEFAULT_STEP = 64.0

    /** Seed of the block permutation that spreads each bit's copies over the image. */
    const val BLOCK_ORDER_SEED = 0x5EED0DC7L

    /** Mid-frequency pair as (u horizontal, v vertical). Each carries the block's bit. */
    val MID_PAIR: List<Pair<Int, Int>> = listOf(3 to 2, 2 to 3)

    class Params(
        val step: Double = DEFAULT_STEP,
        val coefficients: List<Pair<Int, Int>> = MID_PAIR,
        val seed: Long = BLOCK_ORDER_SEED,
        /** false: majority vote of per-block decisions. true: sum the per-block distance margins (soft decision). */
        val soft: Boolean = false,
    ) {
        init {
            require(step > 0.0) { "step must be positive" }
            require(coefficients.isNotEmpty()) { "need at least one coefficient" }
            require(coefficients.all { (u, v) -> u in 0 until BLOCK && v in 0 until BLOCK && !(u == 0 && v == 0) }) {
                "coefficients must be AC terms inside the 8x8 block"
            }
        }
    }

    fun blockCount(width: Int, height: Int): Int = (width / BLOCK) * (height / BLOCK)

    /** Payload bits that fit if every bit must be repeated at least [minCopies] times. */
    fun capacityBits(width: Int, height: Int, minCopies: Int): Int {
        require(minCopies >= 1)
        return blockCount(width, height) / minCopies
    }

    fun capacityBytes(width: Int, height: Int, minCopies: Int): Int = capacityBits(width, height, minCopies) / 8

    /** How many blocks carry each bit (at least this many) for a payload of [payloadBytes]. */
    fun copiesFor(width: Int, height: Int, payloadBytes: Int): Int = blockCount(width, height) / (payloadBytes * 8)

    /** Returns a new pixel array with [payload] embedded; [pixels] is not modified. */
    fun embed(pixels: IntArray, width: Int, height: Int, payload: ByteArray, params: Params = Params()): IntArray {
        require(pixels.size == width * height)
        val bits = payload.size * 8
        val blocks = blockCount(width, height)
        require(bits in 1..blocks) { "payload of ${payload.size} bytes needs $bits blocks but the image has $blocks" }

        val perBlock = width / BLOCK
        val order = blockOrder(blocks, params.seed)
        val out = pixels.copyOf()
        val luma = DoubleArray(BLOCK * BLOCK)
        val coef = DoubleArray(Dct8.SIZE)
        val delta = DoubleArray(Dct8.SIZE)
        val spatial = DoubleArray(Dct8.SIZE)

        for (k in 0 until blocks) {
            val block = order[k]
            val bit = bitAt(payload, k % bits)
            val x0 = (block % perBlock) * BLOCK
            val y0 = (block / perBlock) * BLOCK
            for (y in 0 until BLOCK) for (x in 0 until BLOCK) luma[y * BLOCK + x] = luminance(pixels[(y0 + y) * width + x0 + x])
            Dct8.forward(luma, coef)
            delta.fill(0.0)
            for ((u, v) in params.coefficients) {
                val i = v * BLOCK + u
                delta[i] = qim(coef[i], bit, params.step) - coef[i]
            }
            Dct8.inverse(delta, spatial)
            for (y in 0 until BLOCK) for (x in 0 until BLOCK) {
                val index = (y0 + y) * width + x0 + x
                out[index] = shifted(out[index], spatial[y * BLOCK + x])
            }
        }
        return out
    }

    /** Decodes the first [byteCount] bytes. Always returns bytes; wrong or damaged input just gives wrong bits. */
    fun extract(pixels: IntArray, width: Int, height: Int, byteCount: Int, params: Params = Params()): ByteArray {
        require(pixels.size == width * height)
        val bits = byteCount * 8
        val blocks = blockCount(width, height)
        require(bits in 1..blocks) { "reading $byteCount bytes needs $bits blocks but the image has $blocks" }

        val perBlock = width / BLOCK
        val order = blockOrder(blocks, params.seed)
        val ones = IntArray(bits)
        val total = IntArray(bits)
        val margin = DoubleArray(bits)
        val luma = DoubleArray(BLOCK * BLOCK)
        val coef = DoubleArray(Dct8.SIZE)
        val scale = params.step * params.step

        for (k in 0 until blocks) {
            val block = order[k]
            val x0 = (block % perBlock) * BLOCK
            val y0 = (block / perBlock) * BLOCK
            for (y in 0 until BLOCK) for (x in 0 until BLOCK) luma[y * BLOCK + x] = luminance(pixels[(y0 + y) * width + x0 + x])
            Dct8.forward(luma, coef)
            var d0 = 0.0
            var d1 = 0.0
            for ((u, v) in params.coefficients) {
                val c = coef[v * BLOCK + u]
                val e0 = c - qim(c, 0, params.step)
                val e1 = c - qim(c, 1, params.step)
                d0 += e0 * e0
                d1 += e1 * e1
            }
            val i = k % bits
            total[i]++
            if (d1 < d0) ones[i]++
            margin[i] += (d0 - d1) / scale
        }

        val out = ByteArray(byteCount)
        for (i in 0 until bits) {
            val one = if (params.soft) margin[i] > 0.0 else ones[i] * 2 > total[i]
            if (one) out[i ushr 3] = (out[i ushr 3].toInt() or (1 shl (7 - (i and 7)))).toByte()
        }
        return out
    }

    internal fun qim(c: Double, bit: Int, step: Double): Double {
        val offset = if (bit == 1) step / 2 else 0.0
        return round((c - offset) / step) * step + offset
    }

    internal fun luminance(argb: Int): Double =
        0.299 * ((argb shr 16) and 0xFF) + 0.587 * ((argb shr 8) and 0xFF) + 0.114 * (argb and 0xFF)

    /** Adds [delta] to R, G and B (so only luminance changes), rounding and clamping to 0-255. */
    internal fun shifted(argb: Int, delta: Double): Int {
        fun ch(shift: Int) = (((argb shr shift) and 0xFF) + delta).let { Math.round(it).toInt() }.coerceIn(0, 255)
        return (argb and (0xFF shl 24)) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    internal fun bitAt(bytes: ByteArray, index: Int): Int = (bytes[index ushr 3].toInt() ushr (7 - (index and 7))) and 1

    /** A seeded Fisher-Yates shuffle of 0 until n: position k in the result is the block that carries copy k. */
    internal fun blockOrder(n: Int, seed: Long): IntArray {
        val order = IntArray(n) { it }
        val rnd = Random(seed)
        for (i in n - 1 downTo 1) {
            val j = rnd.nextInt(i + 1)
            val t = order[i]
            order[i] = order[j]
            order[j] = t
        }
        return order
    }
}
