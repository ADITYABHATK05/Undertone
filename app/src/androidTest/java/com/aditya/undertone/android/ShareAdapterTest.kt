package com.aditya.undertone.android

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/** The share plumbing on a real device: cache file, FileProvider configuration, intent shape, failure path. */
@RunWith(AndroidJUnit4::class)
class ShareAdapterTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val png = Random(11).nextBytes(5000)          // stands in for the saved PNG bytes

    @After fun cleanUp() = ShareAdapter.clear(ctx)

    @Test fun writesTheExactBytesIntoCacheShared() {
        val file = ShareAdapter.write(ctx, png)
        assertNotNull(file)
        file!!
        assertEquals(File(ctx.cacheDir, "shared"), file.parentFile)
        assertEquals("undertone.png", file.name)
        assertArrayEquals(png, file.readBytes())
    }

    @Test fun writingAgainReplacesTheOldCopy() {
        ShareAdapter.write(ctx, png)
        val newer = Random(12).nextBytes(321)
        ShareAdapter.write(ctx, newer)
        val files = ShareAdapter.sharedDir(ctx).listFiles().orEmpty()
        assertEquals(1, files.size)
        assertArrayEquals(newer, files[0].readBytes())
    }

    @Test fun clearRemovesEveryCachedCopy() {
        ShareAdapter.write(ctx, png)
        File(ShareAdapter.sharedDir(ctx), "stray.png").writeBytes(byteArrayOf(1, 2, 3))
        ShareAdapter.clear(ctx)
        assertTrue(ShareAdapter.sharedDir(ctx).listFiles().orEmpty().isEmpty())
        ShareAdapter.clear(ctx)                            // clearing an already-empty cache is fine
    }

    @Test fun theUriIsAContentUriFromOurProviderAndServesTheSameBytes() {
        val file = ShareAdapter.write(ctx, png)!!
        val uri = ShareAdapter.uriFor(ctx, file)
        assertEquals("content", uri.scheme)
        assertEquals(ctx.packageName + ".fileprovider", uri.authority)
        val read = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        assertArrayEquals(png, read)
        assertEquals("image/png", ctx.contentResolver.getType(uri) ?: "image/png")
    }

    @Test fun theProviderExposesOnlyCacheShared() {
        // Anything outside cache/shared must be refused: other cache files, app files, the parent of shared/.
        val outside = listOf(
            File(ctx.filesDir, "secret.png"),
            File(ctx.cacheDir, "other.png"),
            File(ctx.cacheDir, "shared/../other.png"),
            File(ctx.dataDir, "shared_prefs/x.xml"),
        )
        for (f in outside) {
            try {
                FileProvider.getUriForFile(ctx, ShareAdapter.authority(ctx), f)
                fail("provider must not expose $f")
            } catch (_: IllegalArgumentException) {
            }
        }
        // ...and the shared folder itself works.
        assertNotNull(ShareAdapter.uriFor(ctx, File(ShareAdapter.sharedDir(ctx), "undertone.png")))
    }

    @Test fun theSendIntentIsAFileShareOfAnImagePng() {
        val file = ShareAdapter.write(ctx, png)!!
        val uri = ShareAdapter.uriFor(ctx, file)
        val intent = ShareAdapter.sendIntent(ctx, file)
        assertEquals(Intent.ACTION_SEND, intent.action)
        assertEquals("image/png", intent.type)
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        @Suppress("DEPRECATION")
        assertEquals(uri, intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
        assertNull("no text is sent", intent.getStringExtra(Intent.EXTRA_TEXT))
        val clip: ClipData = intent.clipData!!
        assertEquals(uri, clip.getItemAt(0).uri)
    }

    /** Starts the receiver (a different UID, like another app) with [intent] and returns what it reports. */
    private fun receiverResult(intent: Intent): String? {
        val inst = InstrumentationRegistry.getInstrumentation()
        val latch = CountDownLatch(1)
        var got: String? = null
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, i: Intent) {
                got = i.getStringExtra(ShareReceiverActivity.EXTRA_RESULT)
                latch.countDown()
            }
        }
        ContextCompat.registerReceiver(
            ctx, receiver, IntentFilter(ShareReceiverActivity.ACTION_RESULT), ContextCompat.RECEIVER_EXPORTED,
        )
        try {
            ctx.startActivity(
                intent.setClassName(inst.context.packageName, ShareReceiverActivity::class.java.name)
                    .putExtra(ShareReceiverActivity.EXTRA_REPLY_PACKAGE, ctx.packageName)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            latch.await(15, TimeUnit.SECONDS)
        } finally {
            ctx.unregisterReceiver(receiver)
        }
        return got
    }

    private fun sha256(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    @Test fun anotherAppCanReadTheSharedFileBecauseOfTheGrant() {
        val file = ShareAdapter.write(ctx, png)!!
        val result = receiverResult(ShareAdapter.sendIntent(ctx, file))
        assertEquals("OK:${png.size}:${sha256(png)}", result)
    }

    @Test fun withoutTheGrantAnotherAppCannotReadIt() {
        // Control: the same kind of URI in an extra of an intent that grants nothing. The provider is not exported,
        // so this must fail; it proves the test above passes because of the grant and not by accident.
        // It must NOT be an ACTION_SEND: for that action Android itself turns EXTRA_STREAM into clip data and adds the
        // read-grant flag, so even a "bare" ACTION_SEND would be granted. It also uses its own file, because a grant
        // lingers for the receiving app's task and would otherwise carry over from the previous test.
        ShareAdapter.write(ctx, png)
        val file = File(ShareAdapter.sharedDir(ctx), "never-granted-${System.nanoTime()}.png").also { it.writeBytes(png) }
        val bare = Intent("com.aditya.undertone.test.READ_WITHOUT_GRANT")
            .putExtra(Intent.EXTRA_STREAM, ShareAdapter.uriFor(ctx, file))
        val result = receiverResult(bare)
        assertEquals("FAIL:SecurityException", result)
    }

    @Test fun sharingThatCannotStartReturnsFalseInsteadOfCrashing() {
        // The application context cannot start an activity without NEW_TASK, so this is a guaranteed failure.
        val file = ShareAdapter.write(ctx, png)!!
        assertFalse(ShareAdapter.share(ctx.applicationContext, file))
    }
}
