package com.example.mcp

import android.webkit.WebView
import com.example.data.model.ExecutionResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The little the MCP server needs from the app it lives in.
 *
 * A service has no view model, so the app publishes the few things an outside caller can
 * act on: the script in the editor, the last run's result, and the viewport. The bridge is
 * deliberately small — the engine itself needs nothing from the UI, so a script can be run
 * whether the app is on screen or not.
 *
 * The last model is a flow rather than a plain value because the app's viewport has to
 * pick it up. A model built by the connector is a real model, and it belongs in the
 * viewport like any other; a plain field would leave the app showing the old one.
 */
object McpState {
    /** The script currently in the editor, mirrored by the view model. */
    @Volatile var currentCode: String = ""

    /** The title of that script, if it has one. */
    @Volatile var currentTitle: String = ""

    private val _lastResult = MutableStateFlow<ExecutionResult?>(null)
    /** The last run's result, so a caller can ask what just happened. */
    val lastResult: StateFlow<ExecutionResult?> = _lastResult.asStateFlow()

    private val _lastModelPath = MutableStateFlow<String?>(null)
    /**
     * Where the last model's bytes live, for the `bpy://model.glb` resource.
     *
     * The app watches this: when the connector builds a model, the viewport loads it.
     */
    val lastModelPath: StateFlow<String?> = _lastModelPath.asStateFlow()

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

    /**
     * Whether the app's own screen is on top.
     *
     * Android does not let an app in the background open an activity, and it says
     * nothing when it refuses: the engine's process appears and is killed a moment
     * later. The one thing that fixes it is the app being on screen, so a connector run
     * waits for this rather than failing at once.
     */
    val appInForeground = java.util.concurrent.atomic.AtomicBoolean(false)

    /**
     * Set when a caller asks for the run in progress to stop.
     *
     * The engine is a separate process running Blender, and a script cannot be interrupted
     * from inside it, so the flag is the only way a caller can cut a long run short. The
     * engine's wrapper checks it between steps and ends the run when it is set.
     */
    val stopRequested = java.util.concurrent.atomic.AtomicBoolean(false)

    /**
     * A script that is to be written into the app's own editor and run from there.
     *
     * The connector can run a script on its own, which is quick and works while the
     * phone lies on a table. But the person holding the phone cannot see it happen,
     * cannot change a line of it, and does not get the app's own history and preview.
     * A request of this kind puts the script in the editor instead, so it is there to
     * be read, changed and run by hand.
     */
    data class LiveScript(
        val code: String,
        val title: String,
        val runNow: Boolean,
        /** A number that changes with every request, so the same script can be sent twice. */
        val id: Long
    )

    private val _liveScript = MutableStateFlow<LiveScript?>(null)

    /** The script waiting to be put in the editor, if there is one. */
    val liveScript: StateFlow<LiveScript?> = _liveScript.asStateFlow()

    /** Puts a script in the app's editor. */
    fun requestLiveScript(code: String, title: String, runNow: Boolean) {
        _liveScript.value = LiveScript(code, title, runNow, System.currentTimeMillis())
    }

    internal fun publish(result: ExecutionResult?, modelPath: String?) {
        _lastResult.value = result
        _lastModelPath.value = modelPath
    }
}
