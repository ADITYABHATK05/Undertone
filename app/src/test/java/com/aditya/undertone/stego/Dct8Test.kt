package com.aditya.undertone.stego

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class Dct8Test {
    private fun randomBlock(seed: Int) = Random(seed).let { r -> DoubleArray(Dct8.SIZE) { r.nextDouble() * 255 } }

    private fun maxAbsDiff(a: DoubleArray, b: DoubleArray) = a.indices.maxOf { abs(a[it] - b[it]) }

    @Test fun forwardThenInverseReturnsTheInput() {
        for (seed in 1..20) {
            val block = randomBlock(seed)
            val back = Dct8.inverse(Dct8.forward(block))
            assertTrue("seed $seed: ${maxAbsDiff(block, back)}", maxAbsDiff(block, back) < 1e-9)
        }
    }

    @Test fun inverseThenForwardReturnsTheCoefficients() {
        val coef = randomBlock(99)
        val back = Dct8.forward(Dct8.inverse(coef))
        assertTrue(maxAbsDiff(coef, back) < 1e-9)
    }

    @Test fun dcOfAConstantBlockIsEightTimesTheValue() {
        val coef = Dct8.forward(DoubleArray(Dct8.SIZE) { 100.0 })
        assertEquals(800.0, coef[0], 1e-9)               // orthonormal: sum / 8 = 64 * 100 / 8
        for (i in 1 until Dct8.SIZE) assertEquals("coefficient $i", 0.0, coef[i], 1e-9)
    }

    @Test fun energyIsPreserved() {
        val block = randomBlock(7)
        val coef = Dct8.forward(block)
        assertEquals(block.sumOf { it * it }, coef.sumOf { it * it }, 1e-6)
    }

    @Test fun aSingleHorizontalFrequencyVariesOnlyAlongX() {
        val coef = DoubleArray(Dct8.SIZE)
        coef[0 * 8 + 1] = 1.0                            // u = 1 (horizontal), v = 0
        val block = Dct8.inverse(coef)
        for (y in 1 until 8) for (x in 0 until 8) assertEquals(block[x], block[y * 8 + x], 1e-12)
        assertTrue(block[0] > 0 && block[7] < 0)         // one half cosine across the block
        assertEquals(1.0, block.sumOf { it * it }, 1e-12)
    }

    @Test fun theTransformIsLinear() {
        val a = randomBlock(1)
        val b = randomBlock(2)
        val sum = DoubleArray(Dct8.SIZE) { a[it] + 2 * b[it] }
        val ca = Dct8.forward(a)
        val cb = Dct8.forward(b)
        val cs = Dct8.forward(sum)
        for (i in 0 until Dct8.SIZE) assertEquals(ca[i] + 2 * cb[i], cs[i], 1e-9)
    }
}
