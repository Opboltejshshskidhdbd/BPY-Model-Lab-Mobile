package com.example.mcp

import android.webkit.WebView
import com.example.data.model.ExecutionResult

/**
 * The little the MCP server needs from the app it lives in.
 *
 * A service has no view model, so the app publishes the few things an outside caller can
 * act on: the script in the editor, the last run's result, and the viewport. The bridge is
 * deliberately small — the engine itself needs nothing from the UI, so a script can be run
 * whether the app is on screen or not.
 */
object McpState {
    /** The script currently in the editor, mirrored by the view model. */
    @Volatile var currentCode: String = ""

    /** The title of that script, if it has one. */
    @Volatile var currentTitle: String = ""

    /** The last run's result, so a caller can ask what just happened. */
    @Volatile var lastResult: ExecutionResult? = null

    /** Where the last model's bytes live, for the `bpy://model.glb` resource. */
    @Volatile var lastModelPath: String? = null

    /** The viewport's WebView, when one exists. Used only for a screenshot, on the main thread. */
    @Volatile var webView: WebView? = null

    /**
     * True while a run is in flight.
     *
     * An AtomicBoolean because a second caller must not start another run while the first
     * is writing to the same output files: `compareAndSet` makes the check and the claim
     * one step, so two callers cannot both slip through.
     */
    val running = java.util.concurrent.atomic.AtomicBoolean(false)
}
