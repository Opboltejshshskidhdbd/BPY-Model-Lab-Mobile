package com.example.mcp

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings

/**
 * Whether this phone is letting the app work in the background.
 *
 * Android's default, "Optimised", lets the system kill the app's processes once it is
 * idle in the background. The engine runs in a process of its own, so a run started from
 * a desktop client while the phone lay on a table was killed within a couple of seconds:
 * the script had barely started before the process was gone, and the only symptom was an
 * error saying the engine had exited unexpectedly.
 *
 * "Unrestricted" — battery optimisation turned off for this app — is what makes a run
 * survive. The setting is the user's to make, so the app checks it, says plainly what is
 * needed, and offers the one tap that opens the right screen.
 */
object BackgroundAccess {

    /**
     * True when the app is exempt from battery optimisation.
     *
     * If the check cannot be made the answer is yes: refusing to run because a query
     * failed would be worse than running and finding out.
     */
    fun isUnrestricted(context: Context): Boolean = try {
        val manager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            ?: return true
        manager.isIgnoringBatteryOptimizations(context.packageName)
    } catch (_: Throwable) {
        true
    }

    /** A plain sentence saying what is wrong and what to do about it. */
    fun explanation(): String =
        "This phone is set to Optimised battery usage, which lets Android kill a script " +
            "that is running in the background. A run started from a desktop client stops " +
            "after a second or two.\n\n" +
            "To change it: Settings → Apps → BPy Model Lab → Battery → Unrestricted.\n" +
            "The \"Background usage\" switch in the notification shade is a different " +
            "setting and does not do this."

    /**
     * The screen that asks for the exemption.
     *
     * The direct request shows one dialog with one button, which is far better than the
     * list of every app on the phone. It needs a permission, so the list is kept as the
     * way back if the request is refused.
     */
    fun requestIntent(context: Context): Intent = try {
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
            .setData(Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    } catch (_: Throwable) {
        listIntent(context)
    }

    /** The list of every app's battery settings, for when the direct request is refused. */
    fun listIntent(context: Context): Intent = Intent(
        Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
