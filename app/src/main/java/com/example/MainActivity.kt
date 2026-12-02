package com.example

import android.app.ActivityManager
import android.content.Context
import android.widget.Toast
import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.os.Bundle
import java.io.File
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.BuildConfig
import com.example.ui.BpyViewModel
import com.example.ui.screens.BpyModelLabScreen
import com.example.ui.theme.BPyModelLabTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // A crash report is kept for the developer to read. In a debug build it is copied
        // to the clipboard so it can be pasted straight into a conversation; in a release
        // build nothing is shown to the user at all, because a crash is the developer's
        // problem and not something to drop in someone's face on their next launch.
        val report = collectCrashReport()
        if (report != null && BuildConfig.DEBUG) {
            try {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("BPy crash report", report))
                Toast.makeText(this, "Last crash report copied to clipboard.", Toast.LENGTH_LONG).show()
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

    /**
     * Whether the app's own screen is on top.
     *
     * Android does not let an app in the background open an activity, and it says
     * nothing when it refuses. The connector needs to know: a run it started will not
     * start until the app is on screen, and waiting for that is better than failing.
     */
    override fun onResume() {
        super.onResume()
        com.example.mcp.McpState.appInForeground.set(true)
    }

    override fun onPause() {
        com.example.mcp.McpState.appInForeground.set(false)
        super.onPause()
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

    /**
     * Collects a crash report for the developer, without ever showing it to the user.
     *
     * Two things are deliberately NOT reported:
     *  - the `:engine` process. The app starts Blender, waits for it, and kills it after every
     *    run. Its exit is normal operation, not a crash, and reporting it made the app look like
     *    it was crashing on every launch.
     *  - exits the user asked for, or that the system reclaimed under memory pressure.
     *
     * The report is written to `last_crash.txt` so it can be pulled with `adb` when needed.
     */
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
                    // The Blender engine is ours to kill: every run ends that way.
                    if (r.processName.endsWith(":engine")) continue
                    // The user asked for it, or the system reclaimed it under pressure.
                    if (r.reason == 9 || r.reason == 10 || r.reason == 11) continue
                    // Only a genuine failure is worth recording.
                    if (r.reason != 4 && r.reason != 5 && r.reason != 6 &&
                        r.reason != 7 && r.reason != 14
                    ) continue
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
        try {
            if (sb.isNotBlank()) {
                File(filesDir, "last_crash.txt").writeText(sb.toString())
            }
        } catch (_: Throwable) {
        }
        return if (sb.isBlank()) null else sb.toString()
    }
}
