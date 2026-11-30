package com.example.cleanoutfridge.debug

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.util.Base64

/**
 * Debug-only receiver allowing ADB demo scripts to place arbitrary UTF-8 (including Korean)
 * text onto the device clipboard before sending KEYCODE_PASTE.
 */
class DemoClipboardReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val encoded = intent.getStringExtra(EXTRA_TEXT_B64)
        val decoded = if (!encoded.isNullOrEmpty()) {
            String(Base64.decode(encoded, Base64.DEFAULT), Charsets.UTF_8)
        } else {
            intent.getStringExtra(EXTRA_TEXT).orEmpty()
        }
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText("demo_input", decoded))
    }

    companion object {
        const val EXTRA_TEXT_B64 = "text_b64"
        const val EXTRA_TEXT = "text"
    }
}
