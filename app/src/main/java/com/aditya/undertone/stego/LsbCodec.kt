package com.aditya.undertone.stego

/**
 * LSB steganography over raw ARGB pixels (the layout of android.graphics.Bitmap.getPixels).
 * No Android imports: callers convert Bitmap <-> IntArray.
 *
 * Embeds 1 bit in the least significant bit of each R, G and B channel (3 bits/pixel),
 * row-major, MSB-first. Alpha is never touched.
 *
 * Stream layout: MAGIC(2) | length(4, big-endian) | payload.
 */
object LsbCodec {
    private val MAGIC = byteArrayOf(0x53, 0x56) // "SV"
    private const val HEADER_BYTES = 6
    private const val BITS_PER_PIXEL = 3

    class StegoException(message: String) : Exception(message)

    /** Max payload bytes that fit in an image with [pixelCount] pixels. */
    fun capacityBytes(pixelCount: Int): Int =
        maxOf(0L, pixelCount.toLong() * BITS_PER_PIXEL / 8 - HEADER_BYTES).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

    /** Returns a new pixel array with [payload] embedded; [pixels] is not modified. */
    fun embed(pixels: IntArray, payload: ByteArray): IntArray {
        if (payload.size > capacityBytes(pixels.size)) {
            throw StegoException("Payload of ${payload.size} bytes exceeds capacity of ${capacityBytes(pixels.size)} bytes")
        }
        val len = payload.size
        val stream = ByteArray(HEADER_BYTES + len)
        MAGIC.copyInto(stream)
        stream[2] = (len ushr 24).toByte()
        stream[3] = (len ushr 16).toByte()
        stream[4] = (len ushr 8).toByte()
        stream[5] = len.toByte()
        payload.copyInto(stream, HEADER_BYTES)

        val out = pixels.copyOf()
        val totalBits = stream.size * 8
        for (bitIdx in 0 until totalBits) {
            val bit = (stream[bitIdx ushr 3].toInt() ushr (7 - (bitIdx and 7))) and 1
            val px = bitIdx / BITS_PER_PIXEL
            val shift = 16 - 8 * (bitIdx % BITS_PER_PIXEL) // R=16, G=8, B=0
            out[px] = (out[px] and (1 shl shift).inv()) or (bit shl shift)
        }
        return out
    }

    /** Extracts a payload previously embedded with [embed]. Throws [StegoException] if none is found. */
    fun extract(pixels: IntArray): ByteArray {
        if (pixels.size.toLong() * BITS_PER_PIXEL < HEADER_BYTES * 8) throw StegoException("Image too small")

        fun readBytes(startByte: Int, count: Int): ByteArray {
            val result = ByteArray(count)
            for (i in 0 until count * 8) {
                val bitIdx = startByte * 8 + i
                val px = bitIdx / BITS_PER_PIXEL
                val shift = 16 - 8 * (bitIdx % BITS_PER_PIXEL)
                val bit = (pixels[px] ushr shift) and 1
                result[i ushr 3] = (result[i ushr 3].toInt() or (bit shl (7 - (i and 7)))).toByte()
            }
            return result
        }

        val header = readBytes(0, HEADER_BYTES)
        if (header[0] != MAGIC[0] || header[1] != MAGIC[1]) throw StegoException("No hidden data found")
        val len = ((header[2].toInt() and 0xFF) shl 24) or ((header[3].toInt() and 0xFF) shl 16) or
            ((header[4].toInt() and 0xFF) shl 8) or (header[5].toInt() and 0xFF)
        if (len < 0 || len > capacityBytes(pixels.size)) throw StegoException("Corrupt length header")
        return readBytes(HEADER_BYTES, len)
    }
}
