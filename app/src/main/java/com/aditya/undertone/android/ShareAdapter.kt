package com.aditya.undertone.android

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException

/**
 * Shares the saved stego PNG as a file: the same bytes that were saved are written to cache/shared and
 * handed to the share sheet as a content:// URI from [FileProvider]. Nothing is re-encoded, and only the PNG
 * bytes are involved (never the passphrase or the message).
 */
object ShareAdapter {
    const val SHARED_DIR = "shared"
    const val FILE_NAME = "undertone.png"

    /** The only folder the provider exposes (see res/xml/file_paths.xml). */
    fun sharedDir(context: Context): File = File(context.cacheDir, SHARED_DIR)

    /** Removes every cached copy so old ones do not pile up. */
    fun clear(context: Context) {
        sharedDir(context).deleteRecursively()
    }

    /** Replaces any cached copy with [png] and returns the file, or null if it could not be written. */
    fun write(context: Context, png: ByteArray): File? = try {
        val dir = sharedDir(context)
        dir.deleteRecursively()
        if (!dir.mkdirs() && !dir.isDirectory) null else File(dir, FILE_NAME).also { it.writeBytes(png) }
    } catch (_: IOException) {
        null
    }

    fun authority(context: Context): String = context.packageName + ".fileprovider"

    fun uriFor(context: Context, file: File): Uri = FileProvider.getUriForFile(context, authority(context), file)

    /** ACTION_SEND for the PNG file: image/png, the content:// stream, and read permission for the receiver. */
    fun sendIntent(context: Context, file: File): Intent {
        val uri = uriFor(context, file)
        return Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(FILE_NAME, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    /** Opens the share sheet. Returns false (never throws) if that was not possible. */
    fun share(context: Context, file: File, title: String = "Share stego PNG"): Boolean = try {
        val chooser = Intent.createChooser(sendIntent(context, file), title)
            .apply { addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        context.startActivity(chooser)
        true
    } catch (_: Exception) {
        false
    }
}
