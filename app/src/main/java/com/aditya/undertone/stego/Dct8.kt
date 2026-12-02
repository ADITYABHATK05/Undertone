package com.aditya.undertone.stego

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sqrt

/**
 * Orthonormal 8x8 DCT-II, the transform behind JPEG (without the quantisation). Pure Kotlin.
 *
 * Blocks are 64 values in row-major order (index = y * 8 + x). Coefficients are indexed
 * [v * 8 + u], where u is the horizontal and v the vertical frequency; (0, 0) is the DC term.
 * Because the transform is orthonormal, energy is preserved (Parseval) and the inverse is the transpose.
 */
object Dct8 {
    const val N = 8
    const val SIZE = N * N

    /** basis[k][n] = c(k) * cos((2n + 1) k pi / 16), with c(0) = sqrt(1/8) and c(k) = sqrt(2/8). */
    private val basis = Array(N) { k ->
        val scale = if (k == 0) sqrt(1.0 / N) else sqrt(2.0 / N)
        DoubleArray(N) { n -> scale * cos((2 * n + 1) * k * PI / (2 * N)) }
    }

    fun forward(block: DoubleArray, out: DoubleArray = DoubleArray(SIZE)): DoubleArray {
        require(block.size == SIZE && out.size == SIZE)
        val tmp = DoubleArray(SIZE)
        for (y in 0 until N) for (u in 0 until N) {
            var s = 0.0
            for (x in 0 until N) s += block[y * N + x] * basis[u][x]
            tmp[y * N + u] = s
        }
        for (u in 0 until N) for (v in 0 until N) {
            var s = 0.0
            for (y in 0 until N) s += tmp[y * N + u] * basis[v][y]
            out[v * N + u] = s
        }
        return out
    }

    fun inverse(coefficients: DoubleArray, out: DoubleArray = DoubleArray(SIZE)): DoubleArray {
        require(coefficients.size == SIZE && out.size == SIZE)
        val tmp = DoubleArray(SIZE)
        for (v in 0 until N) for (x in 0 until N) {
            var s = 0.0
            for (u in 0 until N) s += coefficients[v * N + u] * basis[u][x]
            tmp[v * N + x] = s
        }
        for (x in 0 until N) for (y in 0 until N) {
            var s = 0.0
            for (v in 0 until N) s += tmp[v * N + x] * basis[v][y]
            out[y * N + x] = s
        }
        return out
    }
}
