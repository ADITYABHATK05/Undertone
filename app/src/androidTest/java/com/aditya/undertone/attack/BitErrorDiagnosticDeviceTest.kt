package com.aditya.undertone.attack

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aditya.undertone.android.JpegBitmapCodec
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Runs the bit-error diagnostic on a device so the JPEG rows use the real platform codec.
 * The table is written to logcat under the tag "UndertoneBER".
 */
@RunWith(AndroidJUnit4::class)
class BitErrorDiagnosticDeviceTest {
    @Test fun tableWithTheRealJpegCodec() {
        val trials = 10
        val cells = BitErrorDiagnostic.run(BitErrorDiagnostic.defaultCover(), JpegBitmapCodec, trials)
        BitErrorDiagnostic.format(cells, trials).lines().forEach { Log.i("UndertoneBER", it) }
    }
}
