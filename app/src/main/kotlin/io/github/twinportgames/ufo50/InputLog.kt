package io.github.twinportgames.ufo50

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A small text log of input and focus events (controllers found, companion shown, focus lost and reclaimed), in the app's external
 * files folder as logs/input.log so it can be pulled from a release build: the Duo's logcat keeps errors only. No key presses
 * beyond the first few after each resume, nothing personal; the file starts over when it passes 256 KB.
 */
class InputLog(context: Context) {
    private val file = File(File(context.getExternalFilesDir(null) ?: context.filesDir, "logs"), "input.log")
    private val time = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)

    fun line(text: String) {
        try {
            file.parentFile?.mkdirs()
            if (file.length() > MAX_BYTES) file.delete()
            file.appendText("${time.format(Date())} $text\n")
        } catch (e: Exception) { /* a log must never break input */ }
    }

    private companion object { const val MAX_BYTES = 256 * 1024L }
}
