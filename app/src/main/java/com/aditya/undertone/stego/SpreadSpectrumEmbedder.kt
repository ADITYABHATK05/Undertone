package com.aditya.undertone.stego

import kotlin.random.Random

/**
 * Additive spread spectrum in the 8x8 DCT domain of the luminance channel. Pure Kotlin.
 * [RobustCodec] builds the "Robust" Hide mode on top of this.
 *
 * Every block carries a pseudo-random chip sign (+1 or -1) and nudges its coefficients by
 * +-[Params.amplitude] in the direction of (bit, chip). The decoder correlates the received
 * coefficients with the chip sequence and sums over all copies of a bit, so zero-mean damage such as
 * noise averages out. Unlike QIM it cannot cancel the host image, so the host acts as extra noise
 * (textured photos are harder than a smooth test pattern), but the decision depends only on the
 * SIGN of the correlation, not on the absolute scale that blur and compression change.
 *
 * Blocks are visited in a seeded permutation, so the copies of one bit are scattered over the image.
 * [embed] and [extract] use every block for one payload; [RobustCodec] uses the range functions to give
 * a header and a payload separate sets of blocks.
 */
object SpreadSpectrumEmbedder {
    /** Coefficient shift per block. Noise power added to the image is about amplitude^2 * coefficients / 64 per pixel. */
    const val DEFAULT_AMPLITUDE = 16.0
    const val CHIP_SEED = 0x5EC0DEL

    class Params(
        val amplitude: Double = DEFAULT_AMPLITUDE,
        val coefficients: List<Pair<Int, Int>> = DctEmbedder.MID_PAIR,
        val seed: Long = DctEmbedder.BLOCK_ORDER_SEED,
        val chipSeed: Long = CHIP_SEED,
    ) {
        init {
            require(amplitude > 0.0)
            require(coefficients.isNotEmpty())
        }
    }

    /** What depends only on the image size and the keys: the block visited at step k and that step's chip. */
    internal class Plan(val width: Int, val height: Int, params: Params) {
        val blocks = DctEmbedder.blockCount(width, height)
        val perRow = width / DctEmbedder.BLOCK
        val order: IntArray = DctEmbedder.blockOrder(blocks, params.seed)
        val chips: IntArray = chips(blocks, params.chipSeed)
    }

    fun embed(pixels: IntArray, width: Int, height: Int, payload: ByteArray, params: Params = Params()): IntArray {
        require(pixels.size == width * height)
        val bits = payload.size * 8
        val plan = Plan(width, height, params)
        require(bits in 1..plan.blocks) { "payload of ${payload.size} bytes needs $bits blocks but the image has ${plan.blocks}" }
        val out = pixels.copyOf()
        embedRange(out, plan, payload, 0, plan.blocks, params)
        return out
    }

    fun extract(pixels: IntArray, width: Int, height: Int, byteCount: Int, params: Params = Params()): ByteArray {
        require(pixels.size == width * height)
        val bits = byteCount * 8
        val plan = Plan(width, height, params)
        require(bits in 1..plan.blocks) { "reading $byteCount bytes needs $bits blocks but the image has ${plan.blocks}" }
        return bytesOf(correlate(pixels, plan, bits, 0, plan.blocks, params), invert = false)
    }

    /**
     * Embeds [payload] into [buffer] (in place) using the blocks visited at steps [from] until [to]; the bit
     * carried at step k is (k - from) mod payloadBits. Blocks are read from [buffer], so ranges must not overlap.
     */
    internal fun embedRange(buffer: IntArray, plan: Plan, payload: ByteArray, from: Int, to: Int, params: Params) {
        val bits = payload.size * 8
        val delta = DoubleArray(Dct8.SIZE)
        val spatial = DoubleArray(Dct8.SIZE)
        for (k in from until to) {
            val block = plan.order[k]
            val sign = plan.chips[k] * (2 * DctEmbedder.bitAt(payload, (k - from) % bits) - 1)
            val x0 = (block % plan.perRow) * DctEmbedder.BLOCK
            val y0 = (block / plan.perRow) * DctEmbedder.BLOCK
            delta.fill(0.0)
            for ((u, v) in params.coefficients) delta[v * DctEmbedder.BLOCK + u] = params.amplitude * sign
            Dct8.inverse(delta, spatial)
            for (y in 0 until DctEmbedder.BLOCK) for (x in 0 until DctEmbedder.BLOCK) {
                val index = (y0 + y) * plan.width + x0 + x
                buffer[index] = DctEmbedder.shifted(buffer[index], spatial[y * DctEmbedder.BLOCK + x])
            }
        }
    }

    /** Correlation statistic per bit over steps [from] until [to]; positive means the bit reads as 1. */
    internal fun correlate(pixels: IntArray, plan: Plan, bits: Int, from: Int, to: Int, params: Params): DoubleArray {
        val stat = DoubleArray(bits)
        val luma = DoubleArray(Dct8.SIZE)
        val coef = DoubleArray(Dct8.SIZE)
        for (k in from until to) {
            val block = plan.order[k]
            val x0 = (block % plan.perRow) * DctEmbedder.BLOCK
            val y0 = (block / plan.perRow) * DctEmbedder.BLOCK
            for (y in 0 until DctEmbedder.BLOCK) for (x in 0 until DctEmbedder.BLOCK) {
                luma[y * DctEmbedder.BLOCK + x] = DctEmbedder.luminance(pixels[(y0 + y) * plan.width + x0 + x])
            }
            Dct8.forward(luma, coef)
            var sum = 0.0
            for ((u, v) in params.coefficients) sum += coef[v * DctEmbedder.BLOCK + u]
            stat[(k - from) % bits] += plan.chips[k] * sum
        }
        return stat
    }

    /**
     * For steps [from] until [to]: [coefficient][step - from] = chip * received coefficient value. A bit's
     * correlation is the signed sum of these over the steps that carry it; keeping the coefficients apart lets a
     * decoder weight them (or flip one) separately, which a plain sum cannot.
     */
    internal fun chipped(pixels: IntArray, plan: Plan, from: Int, to: Int, params: Params): Array<DoubleArray> {
        val out = Array(params.coefficients.size) { DoubleArray(to - from) }
        val luma = DoubleArray(Dct8.SIZE)
        val coef = DoubleArray(Dct8.SIZE)
        for (k in from until to) {
            val block = plan.order[k]
            val x0 = (block % plan.perRow) * DctEmbedder.BLOCK
            val y0 = (block / plan.perRow) * DctEmbedder.BLOCK
            for (y in 0 until DctEmbedder.BLOCK) for (x in 0 until DctEmbedder.BLOCK) {
                luma[y * DctEmbedder.BLOCK + x] = DctEmbedder.luminance(pixels[(y0 + y) * plan.width + x0 + x])
            }
            Dct8.forward(luma, coef)
            for ((j, c) in params.coefficients.withIndex()) {
                out[j][k - from] = plan.chips[k] * coef[c.second * DctEmbedder.BLOCK + c.first]
            }
        }
        return out
    }

    /** Packs the sign of each statistic into bytes (MSB first); [invert] reads every bit the other way round. */
    internal fun bytesOf(stat: DoubleArray, invert: Boolean): ByteArray {
        val out = ByteArray(stat.size / 8)
        for (i in 0 until out.size * 8) {
            val one = (stat[i] > 0.0) != invert
            if (one) out[i ushr 3] = (out[i ushr 3].toInt() or (1 shl (7 - (i and 7)))).toByte()
        }
        return out
    }

    private fun chips(n: Int, seed: Long): IntArray {
        val rnd = Random(seed)
        return IntArray(n) { if (rnd.nextBoolean()) 1 else -1 }
    }
}
