package com.example.ui.viewer

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import java.io.File
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ui.theme.EditorBackground
import org.json.JSONObject

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun Model3DViewer(
    meshJson: String?,
    glbBase64: String?,
    glbUrl: String? = null,
    isWireframe: Boolean = false,
    autoRotate: Boolean = false,
    showGrid: Boolean = true,
    showReferenceDummy: Boolean = false,
    cameraPreset: String = "iso",
    modifier: Modifier = Modifier,
    holder: WebViewHolder? = null,
    onModelLoaded: ((vertices: Int, faces: Int) -> Unit)? = null
) {
    // The holder lives above the composable when the caller can hold it, so a rotation
    // does not tear down the renderer and re-parse the model.
    val localHolder = remember { WebViewHolder() }
    val webViewHolder = holder ?: localHolder

    // The viewport is the app's output. A screen-reader user needs to know what is on it and
    // how big it is, so the description is built from the geometry the viewer reports back
    // rather than left as an unlabelled WebView.
    var stats by remember { mutableStateOf(0 to 0) }
    var loaded by remember { mutableStateOf(false) }

    // The description is built a piece at a time. Concatenating `+ if(...) else ""` chains
    // parsed in a way that dropped "Rotating." whenever wireframe was on: the trailing
    // condition belonged to the else branch of the first one.
    val viewerDescription = when {
        !loaded -> "3D viewport. No model loaded yet."
        stats.first > 0 -> buildString {
            append("3D viewport. Model with ${stats.first} vertices and ${stats.second} faces.")
            if (isWireframe) append(" Wireframe view.")
            if (autoRotate) append(" Rotating.")
        }
        else -> "3D viewport. Model loaded."
    }

    // The viewport sits on the room's own ground, not on a cool navy. A blue-grey here
    // broke the one rule the whole app is built around: everything is warm except the
    // signals, which only report machine state.
    Box(modifier = modifier.background(EditorBackground)) {
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .semantics {
                    contentDescription = viewerDescription
                    liveRegion = LiveRegionMode.Polite
                },
            factory = { context ->
                WebView(context).apply {
                    setBackgroundColor(AndroidColor.TRANSPARENT)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = true
                    settings.allowContentAccess = true
                    settings.allowFileAccessFromFileURLs = true
                    settings.allowUniversalAccessFromFileURLs = true

                    addJavascriptInterface(object {
                        @JavascriptInterface
                        fun onModelStats(verts: Int, faces: Int) {
                            onModelLoaded?.invoke(verts, faces)
                            post { stats = verts to faces; loaded = true }
                        }

                        @JavascriptInterface
                        fun onViewerReady() {
                            post {
                                webViewHolder.isReady = true
                                loaded = true
                                webViewHolder.loadModel(meshJson, glbBase64, glbUrl)
                                webViewHolder.setWireframe(isWireframe)
                                webViewHolder.setAutoRotate(autoRotate)
                                webViewHolder.toggleGrid(showGrid)
                                webViewHolder.toggleReferenceFigure(showReferenceDummy)
                                webViewHolder.setCameraPreset(cameraPreset)
                            }
                        }
                    }, "AndroidBridge")

                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            webViewHolder.isReady = true
                            webViewHolder.loadModel(meshJson, glbBase64, glbUrl)
                            webViewHolder.setWireframe(isWireframe)
                            webViewHolder.setAutoRotate(autoRotate)
                            webViewHolder.toggleGrid(showGrid)
                            webViewHolder.toggleReferenceFigure(showReferenceDummy)
                            webViewHolder.setCameraPreset(cameraPreset)
                        }
                    }

                    loadUrl("file:///android_asset/viewer.html")
                    // The holder may be older than this WebView. Forgetting what was sent
                    // means this one hears the model and every toggle it needs.
                    webViewHolder.attach(this)
                }
            },
            update = {
                if (webViewHolder.isReady) {
                    webViewHolder.loadModel(meshJson, glbBase64, glbUrl)
                    webViewHolder.setWireframe(isWireframe)
                    webViewHolder.setAutoRotate(autoRotate)
                    webViewHolder.toggleGrid(showGrid)
                    webViewHolder.toggleReferenceFigure(showReferenceDummy)
                    webViewHolder.setCameraPreset(cameraPreset)
                }
            }
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            // A WebView the holder owns outlives this composition: the activity may be
            // recreated and the holder will hand the same renderer to the new one.
            // Destroying it here left the new WebView with a holder that still believed
            // the model had already been sent, so the viewport came back blank.
            //
            // A WebView this composition created for itself is destroyed with it.
            if (holder == null) {
                webViewHolder.webView?.destroy()
                webViewHolder.webView = null
            }
        }
    }
}

/**
 * The viewer's state, held above the composable.
 *
 * The WebView used to be created and destroyed with the composition, so rotating the
 * phone tore down the renderer and re-parsed the model. Holding the holder here keeps the
 * WebView alive across a configuration change, and the model stays on screen.
 */
class WebViewHolder {
    var webView: WebView? = null
    var isReady = false
    private var lastKey: String? = null

    // The last value sent across the bridge for each toggle. Every recomposition used to
    // fire six evaluateJavascript calls whether or not anything had changed; these make
    // each call happen only when its value actually changed.
    private var lastWireframe: Boolean? = null
    private var lastAutoRotate: Boolean? = null
    private var lastGrid: Boolean? = null
    private var lastRefDummy: Boolean? = null
    private var lastPreset: String? = null

    /**
     * Forgets what was already sent to the WebView.
     *
     * Called when a new WebView is attached. The holder may outlive one: the old one was
     * destroyed with a composition, and the new one has heard nothing. Without this the
     * holder's memory said the model and every toggle were already sent, and the viewport
     * stayed blank until the script was run again.
     */
    fun attach(webView: WebView) {
        if (this.webView !== webView) {
            lastKey = null
            lastWireframe = null
            lastAutoRotate = null
            lastGrid = null
            lastRefDummy = null
            lastPreset = null
        }
        this.webView = webView
        isReady = false
        // The MCP connector can take a screenshot of the viewport, so it needs a way to
        // find the live WebView. The reference is published here, where the WebView is
        // known, rather than from the view model, which does not see it being created.
        com.example.mcp.McpState.webView = webView
    }

    fun loadModel(meshJson: String?, glbBase64: String?, glbUrl: String? = null) {
        // The key has to describe the MODEL, not the place it lives. Each run now writes its
        // own file, but the guard also covers the case where a file is rewritten in place:
        // keying on the path alone meant the second run looked identical to the first and
        // was skipped, so the viewport kept the old model until a restart.
        val currentKey = meshJson?.hashCode()?.toString()
            ?: glbUrl?.let { url ->
                // The file's size and the moment it was written say which model it is.
                val file = runCatching {
                    File(Uri.parse(url).path ?: return@let null)
                }.getOrNull()
                if (file != null) "${file.absolutePath}:${file.length()}:${file.lastModified()}"
                else url
            }
            ?: glbBase64?.hashCode()?.toString()
        if (currentKey == lastKey && lastKey != null) return
        lastKey = currentKey

        if (meshJson != null && meshJson.isNotBlank()) {
            val escaped = JSONObject.quote(meshJson)
            val script = "if (window.loadMeshJson) { window.loadMeshJson($escaped); }"
            webView?.post { webView?.evaluateJavascript(script, null) }
        } else if (glbUrl != null && glbUrl.isNotBlank()) {
            // A file URL. The model never becomes a string, so a heavy model cannot stall
            // the app on the way to the renderer.
            val script = "if (window.loadGlbUrl) { window.loadGlbUrl('$glbUrl'); }"
            webView?.post { webView?.evaluateJavascript(script, null) }
        } else if (glbBase64 != null && glbBase64.isNotBlank()) {
            val script = "if (window.loadGlbBase64) { window.loadGlbBase64('$glbBase64'); }"
            webView?.post { webView?.evaluateJavascript(script, null) }
        }
    }

    fun setWireframe(wireframe: Boolean) {
        if (lastWireframe == wireframe) return
        lastWireframe = wireframe
        val script = "if (window.toggleWireframe) { window.toggleWireframe($wireframe); }"
        webView?.post { webView?.evaluateJavascript(script, null) }
    }

    fun setAutoRotate(rotate: Boolean) {
        if (lastAutoRotate == rotate) return
        lastAutoRotate = rotate
        val script = "if (window.toggleAutoRotate) { window.toggleAutoRotate($rotate); }"
        webView?.post { webView?.evaluateJavascript(script, null) }
    }

    fun toggleGrid(show: Boolean) {
        if (lastGrid == show) return
        lastGrid = show
        val script = "if (window.toggleGrid) { window.toggleGrid($show); }"
        webView?.post { webView?.evaluateJavascript(script, null) }
    }

    fun toggleReferenceFigure(show: Boolean) {
        if (lastRefDummy == show) return
        lastRefDummy = show
        val script = "if (window.toggleReferenceFigure) { window.toggleReferenceFigure($show); }"
        webView?.post { webView?.evaluateJavascript(script, null) }
    }

    fun setCameraPreset(preset: String) {
        if (lastPreset == preset) return
        lastPreset = preset
        val script = "if (window.setCameraPreset) { window.setCameraPreset('$preset'); }"
        webView?.post { webView?.evaluateJavascript(script, null) }
    }

    fun resetCamera() {
        val script = "if (window.resetCamera) { window.resetCamera(); }"
        webView?.post { webView?.evaluateJavascript(script, null) }
    }
}
