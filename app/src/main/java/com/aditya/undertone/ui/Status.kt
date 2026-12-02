package com.aditya.undertone.ui

import com.aditya.undertone.android.BitmapAdapter
import com.aditya.undertone.crypto.CryptoBox
import com.aditya.undertone.stego.LsbCodec

sealed interface Status {
    data object Idle : Status
    data class Working(val message: String) : Status
    data class Success(val message: String) : Status
    data class Error(val message: String) : Status
}

/** Maps failures to messages a user can act on. */
internal fun Throwable.toHideMessage(): String = when (this) {
    is BitmapAdapter.ImageException -> message ?: "Couldn't read that image."
    is LsbCodec.StegoException ->
        "The message is too long for this image. Use a shorter message or a larger image."
    is OutOfMemoryError -> "Not enough memory to process this image. Try a smaller one."
    else -> "Something went wrong: ${message ?: javaClass.simpleName}"
}

internal fun Throwable.toRevealMessage(): String = when (this) {
    is CryptoBox.DecryptionException ->
        "Couldn't decrypt. Either the passphrase is wrong, or the image was altered after hiding."
    is LsbCodec.StegoException ->
        "No hidden message found. Use the original PNG saved by Undertone — " +
            "images that were re-compressed, resized or screenshotted lose the data."
    is BitmapAdapter.ImageException -> message ?: "Couldn't read that image."
    is OutOfMemoryError -> "Not enough memory to process this image. Try a smaller one."
    else -> "Something went wrong: ${message ?: javaClass.simpleName}"
}
