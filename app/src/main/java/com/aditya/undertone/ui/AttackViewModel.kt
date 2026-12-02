package com.aditya.undertone.ui

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aditya.undertone.android.BitmapAdapter
import com.aditya.undertone.android.JpegBitmapCodec
import com.aditya.undertone.android.previewBitmap
import com.aditya.undertone.android.toRaster
import com.aditya.undertone.attack.AttackSimulator
import com.aditya.undertone.attack.AttackType
import com.aditya.undertone.attack.RecoveryResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AttackUiResult(
    val attackLabel: String,
    val parameter: String,
    val preview: ImageBitmap,
    val width: Int,
    val height: Int,
    /** dB, infinity if identical, null if the size changed. */
    val psnr: Double?,
    val recovery: RecoveryResult,
)

class AttackViewModel(app: Application) : AndroidViewModel(app) {
    var imageUri by mutableStateOf<Uri?>(null)
        private set
    var passphrase by mutableStateOf("")
    var attack by mutableStateOf(AttackType.JPEG)
    var intensity by mutableFloatStateOf(0.5f)
    var status by mutableStateOf<Status>(Status.Idle)
        private set
    var result by mutableStateOf<AttackUiResult?>(null)
        private set

    private val resolver get() = getApplication<Application>().contentResolver

    val canApply: Boolean
        get() = status !is Status.Working && imageUri != null && passphrase.isNotEmpty()

    fun onImagePicked(uri: Uri) {
        imageUri = uri
        result = null
        status = Status.Idle
    }

    fun apply() {
        val uri = imageUri ?: return
        if (!canApply) return
        val pass = passphrase.toCharArray()
        val type = attack
        val strength = intensity.toDouble()
        status = Status.Working("Applying attack…")
        viewModelScope.launch {
            try {
                val ui = withContext(Dispatchers.Default) {
                    val stego = BitmapAdapter.decode(resolver, uri, forceOpaque = false).toRaster()
                    val outcome = AttackSimulator.run(stego, type, strength, pass, JpegBitmapCodec)
                    AttackUiResult(
                        attackLabel = type.label,
                        parameter = type.describe(strength),
                        preview = previewBitmap(outcome.attacked).asImageBitmap(),
                        width = outcome.attacked.width,
                        height = outcome.attacked.height,
                        psnr = outcome.psnr,
                        recovery = outcome.recovery,
                    )
                }
                result = ui
                status = Status.Idle
            } catch (e: Throwable) {
                status = Status.Error(e.toRevealMessage())
            } finally {
                pass.fill('\u0000')
            }
        }
    }
}
