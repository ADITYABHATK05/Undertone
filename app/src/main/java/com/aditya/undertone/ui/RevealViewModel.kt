package com.aditya.undertone.ui

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aditya.undertone.android.BitmapAdapter
import com.aditya.undertone.vault.StegoMode
import com.aditya.undertone.vault.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class RevealViewModel(app: Application) : AndroidViewModel(app) {
    var imageUri by mutableStateOf<Uri?>(null)
        private set
    var passphrase by mutableStateOf("")
    var status by mutableStateOf<Status>(Status.Idle)
        private set
    var revealed by mutableStateOf<String?>(null)
        private set

    /** The format the message was found in. The user never chooses it: Reveal detects it. */
    var detectedMode by mutableStateOf<StegoMode?>(null)
        private set

    private val resolver get() = getApplication<Application>().contentResolver

    val canReveal: Boolean
        get() = status !is Status.Working && imageUri != null && passphrase.isNotEmpty()

    fun onImagePicked(uri: Uri) {
        imageUri = uri
        revealed = null
        detectedMode = null
        status = Status.Idle
    }

    fun reveal() {
        val uri = imageUri ?: return
        if (!canReveal) return
        val pass = passphrase.toCharArray()
        revealed = null
        detectedMode = null
        status = Status.Working("Extracting and decrypting…")
        viewModelScope.launch {
            try {
                val found = withContext(Dispatchers.Default) {
                    val image = BitmapAdapter.decode(resolver, uri, forceOpaque = false)
                    Vault.reveal(image.pixels, image.width, image.height, pass)
                }
                detectedMode = found.mode
                revealed = String(found.message, Charsets.UTF_8)
                status = Status.Success("Message decrypted.")
            } catch (e: Throwable) {
                status = Status.Error(e.toRevealMessage())
            } finally {
                pass.fill('\u0000')
            }
        }
    }
}
