package com.aditya.undertone.attack

import kotlin.math.log10

object Metrics {
    /**
     * Peak signal-to-noise ratio in dB between [original] and [attacked], over the R, G and B
     * channels (alpha is ignored). Returns null when the sizes differ, and
     * [Double.POSITIVE_INFINITY] when the images are identical.
     */
    fun psnr(original: Raster, attacked: Raster): Double? {
        if (original.width != attacked.width || original.height != attacked.height) return null
        var squaredError = 0L
        for (i in original.pixels.indices) {
            val a = original.pixels[i]
            val b = attacked.pixels[i]
            val dr = ((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)
            val dg = ((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)
            val db = (a and 0xFF) - (b and 0xFF)
            squaredError += dr * dr + dg * dg + db * db
        }
        if (squaredError == 0L) return Double.POSITIVE_INFINITY
        val mse = squaredError.toDouble() / (3.0 * original.pixels.size)
        return 10.0 * log10(255.0 * 255.0 / mse)
    }
}
