package com.aditya.undertone.android

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorSpace
import android.net.Uri
import java.io.ByteArrayOutputStream

/** ARGB_8888 pixels in the layout expected by [com.aditya.undertone.stego.LsbCodec]. */
class PixelImage(val width: Int, val height: Int, val pixels: IntArray)

/** Bridges Android Bitmaps and the Android-free stego package. */
object BitmapAdapter {
    /** Reject huge images up front; several full-size pixel copies are held at once. */
    const val MAX_PIXELS = 20_000_000L

    class ImageException(message: String) : Exception(message)

    /** Reads just the dimensions (cheap; no pixel decode). */
    fun readSize(resolver: ContentResolver, uri: Uri): Pair<Int, Int> {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val stream = resolver.openInputStream(uri) ?: throw ImageException("Couldn't open that image.")
        stream.use { BitmapFactory.decodeStream(it, null, opts) }
        if (opts.outWidth <= 0 || opts.outHeight <= 0) throw ImageException("That file isn't a readable image.")
        return opts.outWidth to opts.outHeight
    }

    /**
     * Decodes [uri] to ARGB pixels in sRGB. With [forceOpaque], alpha is set to 255 so that
     * RGB values (and therefore hidden LSBs) survive PNG encoding; Bitmaps premultiply alpha,
     * which would otherwise destroy the RGB bits of translucent pixels.
     */
    fun decode(resolver: ContentResolver, uri: Uri, forceOpaque: Boolean): PixelImage {
        val (w, h) = readSize(resolver, uri)
        if (w.toLong() * h > MAX_PIXELS) {
            throw ImageException("That image is too large (${w}x$h). Choose one under ${MAX_PIXELS / 1_000_000} megapixels.")
        }
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
            inPremultiplied = false
            inScaled = false
        }
        val stream = resolver.openInputStream(uri) ?: throw ImageException("Couldn't open that image.")
        val bitmap = stream.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: throw ImageException("That file isn't a readable image.")
        try {
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            if (forceOpaque) for (i in pixels.indices) pixels[i] = pixels[i] or (0xFF shl 24)
            return PixelImage(bitmap.width, bitmap.height, pixels)
        } finally {
            bitmap.recycle()
        }
    }

    /** Lossless PNG encoding of [image]. */
    fun encodePng(image: PixelImage): ByteArray {
        val bitmap = Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888)
        try {
            bitmap.setPixels(image.pixels, 0, image.width, 0, 0, image.width, image.height)
            val out = ByteArrayOutputStream()
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                throw ImageException("Couldn't encode the PNG.")
            }
            return out.toByteArray()
        } finally {
            bitmap.recycle()
        }
    }
}
