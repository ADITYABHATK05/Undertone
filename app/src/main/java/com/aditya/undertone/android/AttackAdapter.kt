package com.aditya.undertone.android

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorSpace
import com.aditya.undertone.attack.JpegCodec
import com.aditya.undertone.attack.Raster
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

fun PixelImage.toRaster() = Raster(width, height, pixels)

/** The platform JPEG encoder/decoder, so the attack matches what a messaging app or gallery would do. */
object JpegBitmapCodec : JpegCodec {
    override fun roundTrip(raster: Raster, quality: Int): Raster {
        val source = Bitmap.createBitmap(raster.width, raster.height, Bitmap.Config.ARGB_8888)
        val bytes = try {
            source.setPixels(raster.pixels, 0, raster.width, 0, 0, raster.width, raster.height)
            val out = ByteArrayOutputStream()
            if (!source.compress(Bitmap.CompressFormat.JPEG, quality, out)) {
                throw BitmapAdapter.ImageException("Couldn't encode the JPEG.")
            }
            out.toByteArray()
        } finally {
            source.recycle()
        }
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
            inScaled = false
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            ?: throw BitmapAdapter.ImageException("Couldn't decode the JPEG.")
        try {
            val pixels = IntArray(decoded.width * decoded.height)
            decoded.getPixels(pixels, 0, decoded.width, 0, 0, decoded.width, decoded.height)
            for (i in pixels.indices) pixels[i] = pixels[i] or (0xFF shl 24)
            return Raster(decoded.width, decoded.height, pixels)
        } finally {
            decoded.recycle()
        }
    }
}

/** A display-sized bitmap of [raster] (longest side at most [maxDim]); the caller owns the result. */
fun previewBitmap(raster: Raster, maxDim: Int = 900): Bitmap {
    val full = Bitmap.createBitmap(raster.width, raster.height, Bitmap.Config.ARGB_8888)
    full.setPixels(raster.pixels, 0, raster.width, 0, 0, raster.width, raster.height)
    val longest = max(raster.width, raster.height)
    if (longest <= maxDim) return full
    val scale = maxDim.toDouble() / longest
    val scaled = Bitmap.createScaledBitmap(
        full,
        max(1, (raster.width * scale).roundToInt()),
        max(1, (raster.height * scale).roundToInt()),
        true,
    )
    if (scaled !== full) full.recycle()
    return scaled
}
