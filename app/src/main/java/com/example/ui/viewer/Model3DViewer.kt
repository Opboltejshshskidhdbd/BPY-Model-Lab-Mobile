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
    onModelLoaded: ((vertices: Int, faces: Int) -> Unit)? = null
) {
    val webViewHolder = remember { WebViewHolder() }

    // The viewport is the app's output. A screen-reader user needs to know what is on it and
    // how big it is, so the description is built from the geometry the viewer reports back
    // rather than left as an unlabelled WebView.
    var stats by remember { mutableStateOf(0 to 0) }
    var loaded by remember { mutableStateOf(false) }

    val viewerDescription = when {
        !loaded -> "3D viewport. No model loaded yet."
        stats.first > 0 ->
            "3D viewport. Model with ${stats.first} vertices and ${stats.second} faces." +
                if (isWireframe) " Wireframe view." else "" +
                    if (autoRotate) " Rotating." else ""
        else -> "3D viewport. Model loaded."
    }

    Box(modifier = modifier.background(Color(0xFF0B1019))) {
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
                    webViewHolder.webView = this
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
            webViewHolder.webView?.destroy()
            webViewHolder.webView = null
        }
    }
}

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

    fun loadModel(meshJson: String?, glbBase64: String?, glbUrl: String? = null) {
        // The key has to describe the MODEL, not the place it lives. Every run writes to the
        // same file, so keying on the path meant the second run looked identical to the
        // first and was skipped — the viewport kept showing the old model, and only a
        // restart brought the new one up.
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
