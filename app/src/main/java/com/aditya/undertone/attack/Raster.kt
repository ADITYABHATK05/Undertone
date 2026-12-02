package com.aditya.undertone.attack

/**
 * ARGB pixels in the layout of android.graphics.Bitmap.getPixels, row-major.
 * Pure Kotlin so the attack logic can be unit-tested on the JVM.
 */
class Raster(val width: Int, val height: Int, val pixels: IntArray) {
    init {
        require(width > 0 && height > 0) { "Raster must be at least 1x1" }
        require(pixels.size == width * height) { "Expected ${width * height} pixels but got ${pixels.size}" }
    }

    fun copy() = Raster(width, height, pixels.copyOf())
}
