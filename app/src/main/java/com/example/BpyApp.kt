package com.example

import android.app.Application
import android.os.Build
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Runs in every process of the app (main and :engine). It writes the stack trace of any uncaught
 * Java crash to a file, so MainActivity can show it on the next launch.
 */
class BpyApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // The skill library is read lazily, but the context has to be here before the
        // first request, in whichever process it arrives.
        com.example.ai.BpySkills.init(this)
        com.example.ai.AiSettings.init(this)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val process = if (Build.VERSION.SDK_INT >= 28) getProcessName() else "main"
                val tag = process.substringAfter(':', "main")
                val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
                File(filesDir, "crash_$tag.txt").appendText(
                    "$stamp process=$process thread=${thread.name}\n" +
                        Log.getStackTraceString(throwable) + "\n\n"
                )
            } catch (_: Throwable) {
            }
            previous?.uncaughtException(thread, throwable)
        }
    }
}
