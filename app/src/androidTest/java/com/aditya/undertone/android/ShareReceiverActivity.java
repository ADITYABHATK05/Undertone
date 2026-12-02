package com.aditya.undertone.android;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.security.MessageDigest;

/**
 * Test double for "another app" receiving a share: it tries to read the shared stream and reports what happened
 * by broadcast ("OK:size:sha256" or "FAIL:ExceptionName") to the app under test.
 *
 * Plain Java on purpose: this activity runs in the test APK's own process, which does not carry the Kotlin runtime.
 */
public class ShareReceiverActivity extends Activity {
    public static final String ACTION_RESULT = "com.aditya.undertone.test.SHARE_RESULT";
    public static final String EXTRA_RESULT = "result";
    public static final String EXTRA_REPLY_PACKAGE = "replyPackage";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String result;
        try {
            Uri uri = getIntent().getParcelableExtra(Intent.EXTRA_STREAM);
            InputStream in = getContentResolver().openInputStream(uri);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
            in.close();
            byte[] bytes = out.toByteArray();
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder hex = new StringBuilder();
            for (byte b : digest) hex.append(String.format("%02x", b));
            result = "OK:" + bytes.length + ":" + hex;
        } catch (Exception e) {
            result = "FAIL:" + e.getClass().getSimpleName();
        }
        sendBroadcast(
                new Intent(ACTION_RESULT)
                        .setPackage(getIntent().getStringExtra(EXTRA_REPLY_PACKAGE))
                        .putExtra(EXTRA_RESULT, result));
        finish();
    }
}
