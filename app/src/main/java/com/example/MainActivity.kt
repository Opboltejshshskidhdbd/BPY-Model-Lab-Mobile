package com.example

import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.BpyViewModel
import com.example.ui.screens.BpyModelLabScreen
import com.example.ui.theme.BPyModelLabTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // If the app crashed or was killed last time, copy the report so it can be pasted into the chat.
        collectCrashReport()?.let { report ->
            try {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("BPy crash report", report))
                Toast.makeText(this, "Last crash report copied to clipboard. Paste it in the chat.", Toast.LENGTH_LONG).show()
            } catch (_: Throwable) {
            }
        }

        // Configure App Check for Firebase AI Logic
        configureAppCheck(this, intent)

        setContent {
            BPyModelLabTheme {
                val viewModel: BpyViewModel = viewModel()
                BpyModelLabScreen(viewModel = viewModel)
            }
        }
    }

    private fun reasonName(reason: Int): String = when (reason) {
        1 -> "EXIT_SELF"
        2 -> "SIGNALED"
        3 -> "LOW_MEMORY"
        4 -> "CRASH"
        5 -> "CRASH_NATIVE"
        6 -> "ANR"
        7 -> "INITIALIZATION_FAILURE"
        8 -> "PERMISSION_CHANGE"
        9 -> "EXCESSIVE_RESOURCE_USAGE"
        10 -> "USER_REQUESTED"
        11 -> "USER_STOPPED"
        12 -> "DEPENDENCY_DIED"
        13 -> "OTHER"
        14 -> "FREEZER"
        15 -> "PACKAGE_STATE_CHANGE"
        16 -> "PACKAGE_UPDATED"
        else -> "UNKNOWN"
    }

    private fun collectCrashReport(): String? {
        val sb = StringBuilder()
        try {
            filesDir.listFiles { f -> f.name.startsWith("crash_") && f.name.endsWith(".txt") }?.forEach { f ->
                sb.append("== ").append(f.name).append(" ==\n").append(f.readText().takeLast(6000)).append("\n")
                f.delete()
            }
        } catch (_: Throwable) {
        }
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                val prefs = getSharedPreferences("crash_diag", Context.MODE_PRIVATE)
                val last = prefs.getLong("last_exit_ts", 0L)
                var newest = last
                for (r in am.getHistoricalProcessExitReasons(packageName, 0, 8)) {
                    if (r.timestamp <= last) continue
                    newest = maxOf(newest, r.timestamp)
                    // The app kills the :engine process itself after every Blender run; that is normal.
                    if (r.processName.endsWith(":engine") && r.reason == 2 && r.status == 9) continue
                    sb.append("process exit: ").append(r.processName)
                        .append(" reason=").append(reasonName(r.reason))
                        .append(" status=").append(r.status)
                        .append(" memory=").append(r.rss / 1024 / 1024).append("MB")
                        .append(" description=").append(r.description).append("\n")
                }
                prefs.edit().putLong("last_exit_ts", newest).apply()
            } catch (_: Throwable) {
            }
        }
        return if (sb.isBlank()) null else sb.toString()
    }
}
