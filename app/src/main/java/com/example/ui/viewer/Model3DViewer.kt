package com.example.ui.viewer

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color as AndroidColor
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun Model3DViewer(
    glbBase64: String?,
    isWireframe: Boolean = false,
    autoRotate: Boolean = false,
    modifier: Modifier = Modifier,
    onModelLoaded: ((vertices: Int, faces: Int) -> Unit)? = null
) {
    val webViewHolder = remember { WebViewHolder() }

    Box(modifier = modifier.background(Color(0xFF0F172A))) {
        AndroidView(
            factory = { context ->
                WebView(context).apply {
                    setBackgroundColor(AndroidColor.TRANSPARENT)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = true
                    settings.allowContentAccess = true

                    addJavascriptInterface(object {
                        @JavascriptInterface
                        fun onModelStats(verts: Int, faces: Int) {
                            onModelLoaded?.invoke(verts, faces)
                        }
                    }, "AndroidBridge")

                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            webViewHolder.isReady = true
                            glbBase64?.let { uri ->
                                webViewHolder.loadGlb(uri)
                            }
                            webViewHolder.setWireframe(isWireframe)
                            webViewHolder.setAutoRotate(autoRotate)
                        }
                    }

                    loadDataWithBaseURL("https://local.app/", buildViewerHtml(), "text/html", "UTF-8", null)
                    webViewHolder.webView = this
                }
            },
            update = {
                if (webViewHolder.isReady) {
                    glbBase64?.let { uri ->
                        webViewHolder.loadGlb(uri)
                    }
                    webViewHolder.setWireframe(isWireframe)
                    webViewHolder.setAutoRotate(autoRotate)
                }
            },
            modifier = Modifier.fillMaxSize()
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
    private var lastGlb: String? = null

    fun loadGlb(base64Uri: String) {
        if (lastGlb == base64Uri) return
        lastGlb = base64Uri
        val script = "if (window.loadGlbModel) { window.loadGlbModel('$base64Uri'); }"
        webView?.post { webView?.evaluateJavascript(script, null) }
    }

    fun setWireframe(wireframe: Boolean) {
        val script = "if (window.setWireframe) { window.setWireframe($wireframe); }"
        webView?.post { webView?.evaluateJavascript(script, null) }
    }

    fun setAutoRotate(rotate: Boolean) {
        val script = "if (window.setAutoRotate) { window.setAutoRotate($rotate); }"
        webView?.post { webView?.evaluateJavascript(script, null) }
    }

    fun resetCamera() {
        val script = "if (window.resetCamera) { window.resetCamera(); }"
        webView?.post { webView?.evaluateJavascript(script, null) }
    }
}

private fun buildViewerHtml(): String {
    return """
<!DOCTYPE html>
<html>
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1.0, user-scalable=no">
  <style>
    body, html { margin: 0; padding: 0; width: 100%; height: 100%; overflow: hidden; background: #0B1019; }
    canvas { width: 100%; height: 100%; display: block; touch-action: none; }
    #overlay-badge {
      position: absolute;
      bottom: 12px;
      left: 12px;
      font-family: monospace;
      font-size: 11px;
      color: #94A3B8;
      background: rgba(15, 23, 42, 0.75);
      padding: 4px 8px;
      border-radius: 4px;
      border: 1px solid rgba(56, 189, 248, 0.2);
      pointer-events: none;
    }
  </style>
  <script src="https://cdnjs.cloudflare.com/ajax/libs/three.js/r128/three.min.js"></script>
  <script src="https://cdn.jsdelivr.net/npm/three@0.128.0/examples/js/controls/OrbitControls.js"></script>
  <script src="https://cdn.jsdelivr.net/npm/three@0.128.0/examples/js/loaders/GLTFLoader.js"></script>
</head>
<body>
  <div id="overlay-badge">BPy 3D Viewport</div>
  <script>
    let scene, camera, renderer, controls, currentMeshGroup;
    let isWireframeMode = false;
    let isAutoRotating = false;

    function init() {
      scene = new THREE.Scene();
      scene.background = new THREE.Color(0x0B1019);

      camera = new THREE.PerspectiveCamera(45, window.innerWidth / window.innerHeight, 0.1, 1000);
      camera.position.set(7, 5, 8);

      renderer = new THREE.WebGLRenderer({ antialias: true, alpha: true, powerPreference: "high-performance" });
      renderer.setSize(window.innerWidth, window.innerHeight);
      renderer.setPixelRatio(Math.min(window.devicePixelRatio, 2));
      renderer.shadowMap.enabled = true;
      document.body.appendChild(renderer.domElement);

      controls = new THREE.OrbitControls(camera, renderer.domElement);
      controls.enableDamping = true;
      controls.dampingFactor = 0.08;
      controls.target.set(0, 1.5, 0);

      // Studio Lighting
      const ambientLight = new THREE.AmbientLight(0xffffff, 0.65);
      scene.add(ambientLight);

      const keyLight = new THREE.DirectionalLight(0xffffff, 0.9);
      keyLight.position.set(10, 15, 10);
      scene.add(keyLight);

      const fillLight = new THREE.DirectionalLight(0x38BDF8, 0.45);
      fillLight.position.set(-10, 8, -10);
      scene.add(fillLight);

      // Floor Grid
      const grid = new THREE.GridHelper(16, 16, 0xF57921, 0x1E293B);
      grid.position.y = 0;
      scene.add(grid);

      currentMeshGroup = new THREE.Group();
      scene.add(currentMeshGroup);

      // Initial Default Cube
      createFallbackMesh();

      window.addEventListener('resize', onWindowResize, false);
      animate();
    }

    function createFallbackMesh() {
      while(currentMeshGroup.children.length > 0){ 
        currentMeshGroup.remove(currentMeshGroup.children[0]); 
      }
      const geom = new THREE.BoxGeometry(2, 2, 2);
      const mat = new THREE.MeshStandardMaterial({
        color: 0xF57921,
        metalness: 0.3,
        roughness: 0.4,
        wireframe: isWireframeMode
      });
      const mesh = new THREE.Mesh(geom, mat);
      mesh.position.y = 1;
      currentMeshGroup.add(mesh);
    }

    window.loadGlbModel = function(dataUri) {
      if (!dataUri) return;
      const loader = new THREE.GLTFLoader();
      loader.load(dataUri, function(gltf) {
        while(currentMeshGroup.children.length > 0){ 
          currentMeshGroup.remove(currentMeshGroup.children[0]); 
        }
        const model = gltf.scene;

        let totalVerts = 0;
        let totalFaces = 0;

        model.traverse(function(child) {
          if (child.isMesh) {
            child.castShadow = true;
            child.receiveShadow = true;
            if (child.geometry) {
              const pos = child.geometry.attributes.position;
              if (pos) totalVerts += pos.count;
              if (child.geometry.index) {
                totalFaces += child.geometry.index.count / 3;
              } else if (pos) {
                totalFaces += pos.count / 3;
              }
            }
            if (isWireframeMode && child.material) {
              child.material.wireframe = true;
            }
          }
        });

        // Center and frame model
        const box = new THREE.Box3().setFromObject(model);
        const center = box.getCenter(new THREE.Vector3());
        const size = box.getSize(new THREE.Vector3());
        const maxDim = Math.max(size.x, size.y, size.z);

        model.position.x = -center.x;
        model.position.y = -box.min.y;
        model.position.z = -center.z;

        currentMeshGroup.add(model);

        const badge = document.getElementById('overlay-badge');
        if (badge) {
          badge.innerText = `Verts: ` + totalVerts + ` | Faces: ` + Math.round(totalFaces);
        }

        if (window.AndroidBridge && window.AndroidBridge.onModelStats) {
          window.AndroidBridge.onModelStats(totalVerts, Math.round(totalFaces));
        }
      }, undefined, function(error) {
        console.error("GLTF load error:", error);
      });
    };

    window.setWireframe = function(enabled) {
      isWireframeMode = enabled;
      currentMeshGroup.traverse(function(child) {
        if (child.isMesh && child.material) {
          child.material.wireframe = isWireframeMode;
        }
      });
    };

    window.setAutoRotate = function(enabled) {
      isAutoRotating = enabled;
    };

    window.resetCamera = function() {
      camera.position.set(7, 5, 8);
      controls.target.set(0, 1.5, 0);
      controls.update();
    };

    function onWindowResize() {
      camera.aspect = window.innerWidth / window.innerHeight;
      camera.updateProjectionMatrix();
      renderer.setSize(window.innerWidth, window.innerHeight);
    }

    function animate() {
      requestAnimationFrame(animate);
      if (isAutoRotating && currentMeshGroup) {
        currentMeshGroup.rotation.y += 0.012;
      }
      controls.update();
      renderer.render(scene, camera);
    }

    window.onload = init;
  </script>
</body>
</html>
    """.trimIndent()
}
