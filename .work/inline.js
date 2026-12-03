    // Any failure in here leaves a black screen with nothing to say why. The message is
    // kept where the app can read it and shown on the badge, so the cause is visible
    // instead of guessed at.
    window.__bpyError = null;
    window.__bpyLog = [];
    function noteError(message) {
      window.__bpyError = String(message);
      var badge = document.getElementById('stats-text');
      if (badge) { badge.innerText = "Viewport error: " + String(message).slice(0, 120); badge.style.color = "#E15B4E"; }
    }
    window.addEventListener('error', function (e) {
      noteError((e.message || 'unknown error') + (e.lineno ? ' (line ' + e.lineno + ')' : ''));
    });
    window.addEventListener('unhandledrejection', function (e) {
      noteError('Promise rejected: ' + (e.reason && e.reason.message ? e.reason.message : e.reason));
    });

    let scene, camera, renderer, controls, currentMeshGroup, gridHelper, refFigure;
    let isWireframeMode = false;
    let isAutoRotating = false;
    let isGridVisible = true;
    let showRefDummy = false;
    const STUD = 0.28; // Roblox stud to meter scale

    const PRESETS = {
      iso: { dir: [1, 0.82, 1], up: [0, 1, 0] },
      front: { dir: [0, 0.12, 1], up: [0, 1, 0] },
      side: { dir: [1, 0.12, 0], up: [0, 1, 0] },
      top: { dir: [0, 1, 0.001], up: [0, 0, 1] },
      back: { dir: [0, 0.12, -1], up: [0, 1, 0] },
      left: { dir: [-1, 0.12, 0], up: [0, 1, 0] },
      right: { dir: [1, 0.12, 0], up: [0, 1, 0] },
      // Close in, so a face or a detail is large enough to read. A model photographed
      // from far enough away to fit the whole thing loses every detail on it.
      close: { dir: [0.4, 0.3, 1], up: [0, 1, 0], distance: 0.45 },
      bottom: { dir: [0, -1, 0.001], up: [0, 0, -1] }
    };

    function init() {
      const container = document.getElementById('canvas-container');
      
      scene = new THREE.Scene();
      scene.background = new THREE.Color(0x090807);

      const aspect = window.innerWidth / Math.max(window.innerHeight, 1);
      camera = new THREE.PerspectiveCamera(40, aspect, 0.05, 1000);
      camera.position.set(6, 4.5, 6);

      try {
        // preserveDrawingBuffer keeps the last frame in memory after it is drawn. Without
        // it, reading the canvas back gives an empty image — the buffer is cleared as soon
        // as the frame is presented — so the connector's screenshot of the viewport was
        // always black.
        renderer = new THREE.WebGLRenderer({ antialias: true, alpha: false, preserveDrawingBuffer: true, powerPreference: "high-performance" });
        renderer.setClearColor(0x090807, 1.0);
      } catch (e) {
        noteError("WebGL: " + e.message);
        return;
      }

      renderer.setSize(window.innerWidth, window.innerHeight);
      // Full device pixel ratio, up to 2x. The viewer only draws a frame when something
      // actually changes, so the sharper image costs nothing while the scene is at rest.
      renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2));
      renderer.outputColorSpace = THREE.SRGBColorSpace;
      renderer.toneMapping = THREE.ACESFilmicToneMapping;
      renderer.toneMappingExposure = 1.1;
      renderer.shadowMap.enabled = true;
      renderer.shadowMap.type = THREE.PCFShadowMap;
      container.appendChild(renderer.domElement);

      controls = new THREE.OrbitControls(camera, renderer.domElement);
      controls.enableDamping = true;
      controls.dampingFactor = 0.08;
      controls.screenSpacePanning = true;
      controls.target.set(0, 1.2, 0);
      // Damping means the camera keeps moving after the finger lifts. Each of those
      // movements needs a frame, and nothing else does.
      controls.addEventListener('change', requestRender);


      // Procedural studio environment: without it metallic materials (chrome, steel) render black.
      try {
        const pmrem = new THREE.PMREMGenerator(renderer);
        const envScene = new THREE.Scene();
        const dome = new THREE.SphereGeometry(40, 32, 16);
        const dp = dome.attributes.position;
        const dc = [];
        for (let i = 0; i < dp.count; i++) {
          const y = dp.getY(i) / 40;
          const v = y >= 0 ? 0.55 + 0.8 * y : 0.55 + 0.4 * y;
          dc.push(v * 0.95, v * 0.98, v);
        }
        dome.setAttribute('color', new THREE.Float32BufferAttribute(dc, 3));
        envScene.add(new THREE.Mesh(dome, new THREE.MeshBasicMaterial({ vertexColors: true, side: THREE.BackSide })));
        const softbox = (w, h, pos, r, g, b) => {
          const m = new THREE.Mesh(new THREE.PlaneGeometry(w, h),
            new THREE.MeshBasicMaterial({ color: new THREE.Color(r, g, b), side: THREE.DoubleSide }));
          m.position.set(pos[0], pos[1], pos[2]);
          m.lookAt(0, 0, 0);
          envScene.add(m);
        };
        softbox(30, 12, [0, 20, 12], 6, 6, 6);
        softbox(14, 20, [-24, 8, -8], 3, 3.3, 4);
        softbox(14, 20, [24, 6, -12], 4, 3.4, 2.8);
        scene.environment = pmrem.fromScene(envScene, 0.03).texture;
        // How much the environment contributes. The studio dome is bright, and without
        // this a light surface blows out while a dark one stays muddy.
        if ('environmentIntensity' in scene) scene.environmentIntensity = 0.85;
        pmrem.dispose();
      } catch (e) {
        console.error("environment setup failed:", e);
      }

      // Studio lighting matching Model Lab: a hemisphere for the fill, and the two
      // directional lights below for the shape. An environment alone lights a surface
      // evenly and leaves it flat.
      scene.add(new THREE.HemisphereLight(0xF8F1E6, 0x6B5F52, 1.0));

      const keyLight = new THREE.DirectionalLight(0xFFEED2, 3.0);
      keyLight.position.set(6, 12, 7);
      keyLight.castShadow = true;
      // The shadow map is fitted to the area the model sits in, so the shadows land
      // under the object instead of being cut off or spread so wide they go blocky.
      keyLight.shadow.mapSize.set(1024, 1024);
      const shadowCam = keyLight.shadow.camera;
      shadowCam.near = 0.5;
      shadowCam.far = 60;
      shadowCam.left = -12; shadowCam.right = 12;
      shadowCam.top = 12; shadowCam.bottom = -12;
      keyLight.shadow.bias = -0.0008;
      keyLight.shadow.normalBias = 0.02;
      scene.add(keyLight);
      scene.add(keyLight.target);

      // A cooler light from the other side, so the side in shadow is not black.
      const fillLight = new THREE.DirectionalLight(0xBFD6FF, 0.9);
      fillLight.position.set(-7, 4, -6);
      scene.add(fillLight);

      // Stud/Meter Grid Ground (offset slightly below origin to prevent z-fighting with models)
      gridHelper = new THREE.GridHelper(14, 28, 0xF57921, 0x3A3128);
      gridHelper.position.y = -0.005;
      gridHelper.material.depthWrite = true;
      gridHelper.renderOrder = -1;
      scene.add(gridHelper);

      // Roblox scale reference figure
      refFigure = createReferenceFigure();
      refFigure.visible = false;
      scene.add(refFigure);

      currentMeshGroup = new THREE.Group();
      scene.add(currentMeshGroup);

      window.addEventListener('resize', onResize);
      // Draw the empty stage once so the viewport is never a blank panel.
      requestRender();

      // Notify Android that WebGL viewer is active
      if (window.AndroidBridge && window.AndroidBridge.onViewerReady) {
        window.AndroidBridge.onViewerReady();
      }
    }

    function createReferenceFigure() {
      const group = new THREE.Group();
      const material = new THREE.MeshStandardMaterial({
        color: 0x5CC8D6,
        transparent: true,
        opacity: 0.5,
        roughness: 0.7,
      });
      // Legs, torso, arms, head
      const parts = [
        [1, 2, 1, -0.5, 1],
        [1, 2, 1, 0.5, 1],
        [2, 2, 1, 0, 3],
        [1, 2, 1, -1.5, 3],
        [1, 2, 1, 1.5, 3],
        [1, 1, 1, 0, 4.5],
      ];
      parts.forEach(([w, h, d, x, y]) => {
        const mesh = new THREE.Mesh(new THREE.BoxGeometry(w * STUD, h * STUD, d * STUD), material);
        mesh.position.set(x * STUD, y * STUD, 0);
        group.add(mesh);
      });
      return group;
    }

    // Direct High-Speed Raw Mesh Loading (Instant, 0 parsing failure)
    window.loadMeshJson = function(jsonStr) {
      try {
        const data = typeof jsonStr === "string" ? JSON.parse(jsonStr) : jsonStr;
        clearCurrentModel();

        let totalVerts = 0;
        let totalFaces = 0;

        if (Array.isArray(data.objects)) {
          data.objects.forEach(obj => {
            const geom = new THREE.BufferGeometry();
            const positions = [];
            const colors = [];
            const indices = [];

            // Add vertices
            obj.vertices.forEach(v => {
              positions.push(v[0], v[1], v[2]);
            });

            // Triangulate faces
            obj.faces.forEach(f => {
              if (f.length === 3) {
                indices.push(f[0], f[1], f[2]);
                totalFaces++;
              } else if (f.length === 4) {
                indices.push(f[0], f[1], f[2]);
                indices.push(f[0], f[2], f[3]);
                totalFaces += 2;
              } else if (f.length > 4) {
                for (let i = 1; i < f.length - 1; i++) {
                  indices.push(f[0], f[i], f[i + 1]);
                  totalFaces++;
                }
              }
            });

            totalVerts += obj.vertices.length;

            geom.setAttribute('position', new THREE.Float32BufferAttribute(positions, 3));
            if (indices.length > 0) {
              geom.setIndex(indices);
            }
            geom.computeVertexNormals();

            const col = obj.color || [0.96, 0.47, 0.13];
            const isSmooth = obj.isSmooth === true;
            const mat = new THREE.MeshStandardMaterial({
              color: new THREE.Color(col[0], col[1], col[2]),
              metalness: obj.metallic !== undefined ? obj.metallic : 0.12,
              roughness: obj.roughness !== undefined ? obj.roughness : 0.42,
              wireframe: isWireframeMode,
              flatShading: !isSmooth,
              side: THREE.DoubleSide,
              depthWrite: true,
              depthTest: true,
              transparent: false,
              opacity: 1.0
            });

            const mesh = new THREE.Mesh(geom, mat);
            if (obj.location) mesh.position.set(obj.location[0], obj.location[1], obj.location[2]);
            if (obj.scale) mesh.scale.set(obj.scale[0], obj.scale[1], obj.scale[2]);
            mesh.castShadow = true;
            mesh.receiveShadow = true;
            currentMeshGroup.add(mesh);
          });
        }

        fitCamera('iso');
        updateStats(totalVerts, totalFaces);
        requestRender();
      } catch (err) {
        console.error("loadMeshJson error:", err);
      }
    };

    // Load GLB from a file URL.
    //
    // This is the path a real model takes. Passing the model as a base64 string through the
    // JavaScript bridge was the reason a heavy model froze the app: a ten-megabyte GLB
    // became a fourteen-megabyte string, and that string was built and copied on the UI
    // thread before it ever reached the renderer. Reading the file instead means the
    // bytes never become a string at all.
    window.loadGlbUrl = function(url) {
      try {
        const loader = new THREE.GLTFLoader();
        loader.load(url, function(gltf) {
          clearCurrentModel();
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
              if (child.material) {
                // Materials are left exactly as Blender wrote them. The engine produces
                // correct Principled BSDF materials; the viewer's job is to display
                // them, not to reinterpret them. Forcing transparency, opacity or side
                // on every material is what turned glass into a sheet of white card,
                // and no per-material fix would ever cover the whole Principled shader.
                //
                // The only adjustment is a plane's side, and only for a plane: a plane
                // is a single surface, so it has to be visible from both sides of a
                // window to be looked through. Solid meshes keep whatever side they
                // came with.
                if (child.geometry && child.geometry.type === 'PlaneGeometry') {
                  child.material.side = THREE.DoubleSide;
                }
                if (isWireframeMode) {
                  child.material.wireframe = true;
                }
                child.material.needsUpdate = true;
              }
            }
          });

          currentMeshGroup.add(model);
          fitCamera('iso');
          updateStats(totalVerts, Math.round(totalFaces));
          requestRender();
        }, function(err) {
          console.error("GLTF load error:", err);
        });
      } catch (e) {
        console.error("loadGlbUrl error:", e);
      }
    };

    // Load GLB via ArrayBuffer
    window.loadGlbBase64 = function(base64Data) {
      try {
        let b64 = base64Data;
        if (b64.indexOf(',') > -1) {
          b64 = b64.split(',')[1];
        }
        const binaryString = window.atob(b64);
        const len = binaryString.length;
        const bytes = new Uint8Array(len);
        for (let i = 0; i < len; i++) {
          bytes[i] = binaryString.charCodeAt(i);
        }

        const loader = new THREE.GLTFLoader();
        loader.parse(bytes.buffer, '', function(gltf) {
          clearCurrentModel();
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
              if (child.material) {
                // Materials are left exactly as Blender wrote them. The engine produces
                // correct Principled BSDF materials; the viewer's job is to display
                // them, not to reinterpret them. Forcing transparency, opacity or side
                // on every material is what turned glass into a sheet of white card,
                // and no per-material fix would ever cover the whole Principled shader.
                //
                // The only adjustment is a plane's side, and only for a plane: a plane
                // is a single surface, so it has to be visible from both sides of a
                // window to be looked through. Solid meshes keep whatever side they
                // came with.
                if (child.geometry && child.geometry.type === 'PlaneGeometry') {
                  child.material.side = THREE.DoubleSide;
                }
                if (isWireframeMode) {
                  child.material.wireframe = true;
                }
                child.material.needsUpdate = true;
              }
            }
          });

          currentMeshGroup.add(model);
          fitCamera('iso');
          updateStats(totalVerts, Math.round(totalFaces));
          requestRender();
        }, function(err) {
          console.error("GLTF parse error:", err);
        });
      } catch (e) {
        console.error("loadGlbBase64 error:", e);
      }
    };

    function clearCurrentModel() {
      while (currentMeshGroup.children.length > 0) {
        const c = currentMeshGroup.children[0];
        currentMeshGroup.remove(c);
        if (c.geometry) c.geometry.dispose();
        if (c.material) {
          if (Array.isArray(c.material)) c.material.forEach(m => m.dispose());
          else c.material.dispose();
        }
      }
    }

    function fitCamera(presetKey) {
      if (!currentMeshGroup || currentMeshGroup.children.length === 0) return;
      const box = new THREE.Box3().setFromObject(currentMeshGroup);
      const center = box.getCenter(new THREE.Vector3());
      const size = box.getSize(new THREE.Vector3());

      gridHelper.position.y = box.min.y - 0.005;

      const radius = Math.max(size.length() * 0.5, 0.2);
      const fov = camera.fov * (Math.PI / 180);
      const preset = PRESETS[presetKey] || PRESETS.iso;
      // A preset may pull the camera in closer than the usual fit, which is how a face
      // or a small detail gets photographed instead of being lost in the whole model.
      const distance = (radius / Math.sin(fov / 2)) * 1.25 * (preset.distance || 1);

      const dir = new THREE.Vector3(...preset.dir).normalize();

      camera.up.set(...preset.up);
      camera.position.copy(center).add(dir.multiplyScalar(distance));
      camera.near = Math.max(distance / 500, 0.01);
      camera.far = Math.max(distance * 50, 100);
      camera.updateProjectionMatrix();

      controls.target.copy(center);
      controls.minDistance = Math.max(radius * 0.05, 0.02);
      controls.maxDistance = Math.max(radius * 30, 200);
      controls.update();

      // Update Dimensions HUD
      const dimBadge = document.getElementById('dim-badge');
      const dimText = document.getElementById('dim-text');
      if (dimBadge && dimText) {
        dimBadge.style.display = 'inline-flex';
        const studsX = (size.x / STUD).toFixed(1);
        const studsY = (size.y / STUD).toFixed(1);
        const studsZ = (size.z / STUD).toFixed(1);
        dimText.innerText = `${size.x.toFixed(2)} × ${size.y.toFixed(2)} × ${size.z.toFixed(2)} m (${studsX}×${studsY}×${studsZ} studs)`;
      }
    }

    function updateStats(verts, faces) {
      const statsText = document.getElementById('stats-text');
      if (statsText) {
        statsText.innerText = `${verts} Verts • ${faces} Faces`;
      }
      if (window.AndroidBridge && window.AndroidBridge.onModelStats) {
        window.AndroidBridge.onModelStats(verts, faces);
      }
    }

    window.setCameraPreset = function(name) {
      fitCamera(name);
      requestRender();
    };

    window.toggleWireframe = function(enabled) {
      isWireframeMode = enabled;
      if (currentMeshGroup) currentMeshGroup.traverse(c => {
        if (c.isMesh && c.material) {
          c.material.wireframe = isWireframeMode;
        }
      });
      requestRender();
    };

    window.toggleAutoRotate = function(enabled) {
      isAutoRotating = enabled;
      if (enabled) requestRender();
    };

    window.toggleGrid = function(enabled) {
      isGridVisible = enabled;
      gridHelper.visible = isGridVisible;
      requestRender();
    };

    window.toggleReferenceFigure = function(enabled) {
      showRefDummy = enabled;
      refFigure.visible = showRefDummy;
      requestRender();
    };

    window.resetCamera = function() {
      fitCamera('iso');
      requestRender();
    };

    function onResize() {
      if (!renderer || !camera) return;
      camera.aspect = window.innerWidth / Math.max(window.innerHeight, 1);
      camera.updateProjectionMatrix();
      renderer.setSize(window.innerWidth, window.innerHeight);
      requestRender();
    }

    // ---- render on demand -------------------------------------------------
    // The viewer used to redraw 60 times a second for the whole life of the screen,
    // even when nothing moved. That burns CPU and GPU on a phone and made the rest
    // of the app feel slow. Now a frame is drawn when something actually changes:
    // the model loads, a toggle flips, the camera moves, or auto-rotate is on.
    let rafId = null;

    function requestRender() {
      if (rafId !== null) return;
      rafId = requestAnimationFrame(function () {
        rafId = null;
        drawFrame();
      });
    }

    function drawFrame() {
      if (isAutoRotating && currentMeshGroup) {
        currentMeshGroup.rotation.y += 0.012;
      }
      if (controls) controls.update();
      if (renderer && scene && camera) {
        renderer.render(scene, camera);
      }
      // Auto-rotate is the only thing that needs a frame it did not ask for.
      if (isAutoRotating) requestRender();
    }

    // A backgrounded app should not keep the GPU awake.
    document.addEventListener('visibilitychange', function () {
      if (document.hidden) {
        if (rafId !== null) { cancelAnimationFrame(rafId); rafId = null; }
      } else {
        requestRender();
      }
    });

    window.onload = init;