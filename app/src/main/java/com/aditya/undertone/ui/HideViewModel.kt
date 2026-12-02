package com.aditya.undertone.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aditya.undertone.android.BitmapAdapter
import com.aditya.undertone.android.ShareAdapter
import com.aditya.undertone.vault.StegoMode
import com.aditya.undertone.vault.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class HideViewModel(app: Application) : AndroidViewModel(app) {
    var imageUri by mutableStateOf<Uri?>(null)
        private set

    var imageSize by mutableStateOf<Pair<Int, Int>?>(null)
        private set

    /** How the message is hidden. Maximum capacity is the original LSB format; Robust survives JPEG and noise. */
    var mode by mutableStateOf(StegoMode.MAX_CAPACITY)

    /** Max message size in bytes (UTF-8) for the chosen image in the chosen mode, or null until the size is known. */
    val maxMessageBytes: Int?
        get() = imageSize?.let { (w, h) -> Vault.maxMessageBytes(mode, w, h) }
    var text by mutableStateOf("")
    var passphrase by mutableStateOf("")
    var status by mutableStateOf<Status>(Status.Idle)
        private set

    /** True when an encoded PNG is ready and the UI should open the save dialog. */
    var saveRequested by mutableStateOf(false)
        private set
    private var pendingPng: ByteArray? = null

    /**
     * The cached copy of the last saved PNG that the Share button sends: the very bytes that were saved,
     * never a re-encoded image. Null until a save succeeds, and again once a new message is hidden.
     */
    var shareFile by mutableStateOf<File?>(null)
        private set

    private val resolver get() = getApplication<Application>().contentResolver
    private val busy get() = status is Status.Working

    init {
        // Old shared copies must not pile up: clear them whenever the app starts.
        viewModelScope.launch(Dispatchers.IO) { ShareAdapter.clear(getApplication()) }
    }

    fun onImagePicked(uri: Uri) {
        imageUri = uri
        imageSize = null
        status = Status.Idle
        viewModelScope.launch {
            try {
                val size = withContext(Dispatchers.Default) { BitmapAdapter.readSize(resolver, uri) }
                if (imageUri != uri) return@launch
                imageSize = size
            } catch (e: Exception) {
                if (imageUri == uri) {
                    imageUri = null
                    status = Status.Error(e.toHideMessage())
                }
            }
        }
    }

    val textBytes: Int get() = text.toByteArray(Charsets.UTF_8).size

    val canHide: Boolean
        get() = !busy && imageUri != null && maxMessageBytes != null && text.isNotEmpty() &&
            passphrase.isNotEmpty() && textBytes <= (maxMessageBytes ?: 0)

    fun hide() {
        val uri = imageUri ?: return
        if (!canHide) return
        val message = text.toByteArray(Charsets.UTF_8)
        val pass = passphrase.toCharArray()
        val chosenMode = mode
        status = Status.Working("Encrypting and embedding…")
        shareFile = null                                   // a new message replaces the old shared copy
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { ShareAdapter.clear(getApplication()) }
                val png = withContext(Dispatchers.Default) {
                    val image = BitmapAdapter.decode(resolver, uri, forceOpaque = true)
                    val stego = Vault.hide(image.pixels, image.width, image.height, message, pass, chosenMode)
                    BitmapAdapter.encodePng(com.aditya.undertone.android.PixelImage(image.width, image.height, stego))
                }
                pendingPng = png
                status = Status.Working("Choose where to save the PNG…")
                saveRequested = true
            } catch (e: Throwable) {
                status = Status.Error(e.toHideMessage())
            } finally {
                pass.fill('\u0000')
            }
        }
    }

    fun onSaveLaunched() {
        saveRequested = false
    }

    /** Opens the share sheet for the saved PNG, as a file. Shows a short error instead of crashing if it cannot. */
    fun share(context: Context) {
        val file = shareFile ?: return
        if (!file.exists()) shareFile = null                // the system may have cleared the cache
        else if (ShareAdapter.share(context, file)) return
        status = Status.Error("Couldn't open the share sheet. The PNG is saved: share it from your Files app.")
    }

    /** Called with the CreateDocument result; null means the user cancelled. */
    fun onSaveResult(uri: Uri?) {
        val png = pendingPng
        if (uri == null || png == null) {
            pendingPng = null
            status = Status.Error("Save cancelled — nothing was written.")
            return
        }
        viewModelScope.launch {
            try {
                val cached = withContext(Dispatchers.IO) {
                    val out = resolver.openOutputStream(uri, "wt") ?: error("Couldn't open the destination file.")
                    out.use { it.write(png) }
                    // The same bytes again, for the Share button. If this fails the save still counts; there is just no Share.
                    ShareAdapter.write(getApplication(), png)
                }
                shareFile = cached
                status = Status.Success(
                    "Saved. Share it as a file/document, not as a photo — " +
                        "apps that re-compress photos will destroy the hidden message.",
                )
            } catch (e: Exception) {
                status = Status.Error("Couldn't save the file: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                pendingPng = null
            }
        }
    }
}
