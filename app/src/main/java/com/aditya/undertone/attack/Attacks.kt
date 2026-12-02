package com.aditya.undertone.attack

import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

/** JPEG needs the platform encoder, so the Android layer supplies it; everything else is pure Kotlin. */
fun interface JpegCodec {
    /** Compress [raster] as JPEG at [quality] (1-100) and decode it back to pixels of the same size. */
    fun roundTrip(raster: Raster, quality: Int): Raster
}

enum class AttackType(val label: String) {
    JPEG("JPEG"),
    CROP("Crop"),
    RESIZE("Resize"),
    BLUR("Blur"),
    NOISE("Noise"),
    ;

    /** The concrete parameter an [intensity] (0.0-1.0) maps to, for display. */
    fun describe(intensity: Double): String = when (this) {
        JPEG -> "JPEG quality ${Attacks.jpegQuality(intensity)}"
        CROP -> "Crop ${(Attacks.cropFraction(intensity) * 100).roundToInt()}% of width and height"
        RESIZE -> "Scale to ${(Attacks.resizeScale(intensity) * 100).roundToInt()}% and back"
        BLUR -> "Box blur radius ${Attacks.blurRadius(intensity)} px"
        NOISE -> "Noise ±${Attacks.noiseAmplitude(intensity)} per channel"
    }
}

/**
 * Image attacks. Every function takes an intensity from 0.0 (no change) to 1.0 (strongest) and
 * returns a new [Raster]; the input is never modified. Alpha is carried through unchanged.
 */
object Attacks {
    const val MIN_JPEG_QUALITY = 5
    const val MAX_CROP_FRACTION = 0.30
    const val MIN_RESIZE_SCALE = 0.25
    const val MAX_BLUR_RADIUS = 6
    const val MAX_NOISE = 32
    const val NOISE_SEED = 20240601L

    fun clamp(intensity: Double): Double = if (intensity.isNaN()) 0.0 else intensity.coerceIn(0.0, 1.0)

    /** 100 at intensity 0, down to 5 at intensity 1. */
    fun jpegQuality(intensity: Double): Int = (100 - clamp(intensity) * (100 - MIN_JPEG_QUALITY)).roundToInt()

    /** Fraction of width and of height removed in total, split between opposite edges. */
    fun cropFraction(intensity: Double): Double = clamp(intensity) * MAX_CROP_FRACTION

    /** 1.0 at intensity 0, down to 0.25 at intensity 1. */
    fun resizeScale(intensity: Double): Double = 1.0 - clamp(intensity) * (1.0 - MIN_RESIZE_SCALE)

    /** 0 px at intensity 0, up to 6 px at intensity 1. */
    fun blurRadius(intensity: Double): Int = (clamp(intensity) * MAX_BLUR_RADIUS).roundToInt()

    /** Largest absolute change to each of R, G and B: intensity * 32. */
    fun noiseAmplitude(intensity: Double): Int = (clamp(intensity) * MAX_NOISE).roundToInt()

    fun croppedSize(width: Int, height: Int, intensity: Double): Pair<Int, Int> {
        val f = cropFraction(intensity)
        return (width - (width * f).roundToInt()).coerceAtLeast(1) to
            (height - (height * f).roundToInt()).coerceAtLeast(1)
    }

    /** Size of the intermediate small image in [resize]. */
    fun resizeTarget(width: Int, height: Int, intensity: Double): Pair<Int, Int> {
        val s = resizeScale(intensity)
        return (width * s).roundToInt().coerceAtLeast(1) to (height * s).roundToInt().coerceAtLeast(1)
    }

    /** Removes the cropped amount from the edges (left/top get the floor of half). */
    fun crop(r: Raster, intensity: Double): Raster {
        val (nw, nh) = croppedSize(r.width, r.height, intensity)
        if (nw == r.width && nh == r.height) return r.copy()
        val left = (r.width - nw) / 2
        val top = (r.height - nh) / 2
        val out = IntArray(nw * nh)
        for (y in 0 until nh) {
            System.arraycopy(r.pixels, (y + top) * r.width + left, out, y * nw, nw)
        }
        return Raster(nw, nh, out)
    }

    /** Scales down to [resizeScale] and back up to the original size, so the pixel grid changes. */
    fun resize(r: Raster, intensity: Double): Raster {
        val (tw, th) = resizeTarget(r.width, r.height, intensity)
        if (tw == r.width && th == r.height) return r.copy()
        return scaleBilinear(scaleBilinear(r, tw, th), r.width, r.height)
    }

    /** Separable box blur (horizontal then vertical), edge pixels clamped. */
    fun blur(r: Raster, intensity: Double): Raster {
        val radius = blurRadius(intensity)
        if (radius == 0) return r.copy()
        val tmp = IntArray(r.pixels.size)
        val out = IntArray(r.pixels.size)
        for (y in 0 until r.height) boxLine(r.pixels, tmp, y * r.width, 1, r.width, radius)
        for (x in 0 until r.width) boxLine(tmp, out, x, r.width, r.height, radius)
        return Raster(r.width, r.height, out)
    }

    /** Adds a seeded random value in [-amp, +amp] to each of R, G and B, clamped to 0-255. */
    fun noise(r: Raster, intensity: Double, seed: Long = NOISE_SEED): Raster {
        val amp = noiseAmplitude(intensity)
        if (amp == 0) return r.copy()
        val rnd = Random(seed)
        val out = IntArray(r.pixels.size)
        for (i in out.indices) {
            val p = r.pixels[i]
            val red = ((p shr 16) and 0xFF) + rnd.nextInt(-amp, amp + 1)
            val green = ((p shr 8) and 0xFF) + rnd.nextInt(-amp, amp + 1)
            val blue = (p and 0xFF) + rnd.nextInt(-amp, amp + 1)
            out[i] = (p and (0xFF shl 24)) or
                (red.coerceIn(0, 255) shl 16) or (green.coerceIn(0, 255) shl 8) or blue.coerceIn(0, 255)
        }
        return Raster(r.width, r.height, out)
    }

    fun apply(type: AttackType, r: Raster, intensity: Double, jpeg: JpegCodec? = null): Raster = when (type) {
        AttackType.JPEG -> {
            requireNotNull(jpeg) { "JPEG attack needs a JpegCodec" }.roundTrip(r, jpegQuality(intensity))
        }
        AttackType.CROP -> crop(r, intensity)
        AttackType.RESIZE -> resize(r, intensity)
        AttackType.BLUR -> blur(r, intensity)
        AttackType.NOISE -> noise(r, intensity)
    }

    /** One line of the box blur: a sliding window of 2*radius+1 samples per channel with clamped ends. */
    private fun boxLine(src: IntArray, dst: IntArray, start: Int, step: Int, length: Int, radius: Int) {
        val window = 2 * radius + 1
        fun at(i: Int) = src[start + i.coerceIn(0, length - 1) * step]
        var sumR = 0
        var sumG = 0
        var sumB = 0
        for (k in -radius..radius) {
            val p = at(k)
            sumR += (p shr 16) and 0xFF
            sumG += (p shr 8) and 0xFF
            sumB += p and 0xFF
        }
        for (i in 0 until length) {
            val alpha = src[start + i * step] and (0xFF shl 24)
            dst[start + i * step] = alpha or
                (((sumR + window / 2) / window) shl 16) or
                (((sumG + window / 2) / window) shl 8) or
                ((sumB + window / 2) / window)
            val out = at(i - radius)
            val inn = at(i + radius + 1)
            sumR += ((inn shr 16) and 0xFF) - ((out shr 16) and 0xFF)
            sumG += ((inn shr 8) and 0xFF) - ((out shr 8) and 0xFF)
            sumB += (inn and 0xFF) - (out and 0xFF)
        }
    }

    internal fun scaleBilinear(src: Raster, dw: Int, dh: Int): Raster {
        val out = IntArray(dw * dh)
        val xRatio = src.width.toDouble() / dw
        val yRatio = src.height.toDouble() / dh
        val x0 = IntArray(dw)
        val x1 = IntArray(dw)
        val fx = DoubleArray(dw)
        for (x in 0 until dw) {
            val sx = ((x + 0.5) * xRatio - 0.5).coerceIn(0.0, (src.width - 1).toDouble())
            x0[x] = floor(sx).toInt()
            x1[x] = min(x0[x] + 1, src.width - 1)
            fx[x] = sx - x0[x]
        }
        for (y in 0 until dh) {
            val sy = ((y + 0.5) * yRatio - 0.5).coerceIn(0.0, (src.height - 1).toDouble())
            val y0 = floor(sy).toInt()
            val y1 = min(y0 + 1, src.height - 1)
            val fy = sy - y0
            for (x in 0 until dw) {
                val p00 = src.pixels[y0 * src.width + x0[x]]
                val p10 = src.pixels[y0 * src.width + x1[x]]
                val p01 = src.pixels[y1 * src.width + x0[x]]
                val p11 = src.pixels[y1 * src.width + x1[x]]
                out[y * dw + x] = (p00 and (0xFF shl 24)) or
                    (lerp2(p00, p10, p01, p11, 16, fx[x], fy) shl 16) or
                    (lerp2(p00, p10, p01, p11, 8, fx[x], fy) shl 8) or
                    lerp2(p00, p10, p01, p11, 0, fx[x], fy)
            }
        }
        return Raster(dw, dh, out)
    }

    private fun lerp2(p00: Int, p10: Int, p01: Int, p11: Int, shift: Int, fx: Double, fy: Double): Int {
        val a = (p00 shr shift) and 0xFF
        val b = (p10 shr shift) and 0xFF
        val c = (p01 shr shift) and 0xFF
        val d = (p11 shr shift) and 0xFF
        val top = a + (b - a) * fx
        val bottom = c + (d - c) * fx
        return (top + (bottom - top) * fy).roundToInt().coerceIn(0, 255)
    }
}
