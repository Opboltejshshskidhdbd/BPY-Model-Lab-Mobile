package com.example.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiProvider
import com.example.ai.AiService
import com.example.ai.AiServiceFactory
import com.example.ai.AiSettings
import com.example.ai.BpyPromptEnhancer
import com.example.data.db.AppDatabase
import com.example.data.model.ExecutionResult
import com.example.data.model.ScriptEntity
import com.example.engine.BpyEngine
import com.example.engine.BpyTemplate
import com.example.engine.BpyTemplates
import com.example.engine.NativeBlenderEngine
import com.example.neural.DeviceProfile
import com.example.neural.TripoSrEngine
import com.example.neural.TripoSrModelStore
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream

enum class ViewMode {
    SPLIT,
    CODE_ONLY,
    VIEWER_ONLY
}

private const val MAX_AUTO_REPAIRS = 2

class BpyViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getDatabase(application)
    private val scriptDao = db.scriptDao()
    private val engine = BpyEngine()
    private val _currentAiProvider = MutableStateFlow(loadSavedProvider(application))
    val currentAiProvider: StateFlow<AiProvider> = _currentAiProvider.asStateFlow()

    private val currentAiService: AiService
        get() = AiServiceFactory.getService(_currentAiProvider.value)

    private fun loadSavedProvider(app: Application): AiProvider {
        AiSettings.init(app)
        return AiSettings.selectedProvider()
    }

    val isNativeAvailable: Boolean = NativeBlenderEngine.isAvailable(application)

    val savedScripts: StateFlow<List<ScriptEntity>> = scriptDao.getAllScripts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _currentTitle = MutableStateFlow(BpyTemplates.list[0].title)
    val currentTitle: StateFlow<String> = _currentTitle.asStateFlow()

    private val _currentCode = MutableStateFlow(BpyTemplates.list[0].code)
    val currentCode: StateFlow<String> = _currentCode.asStateFlow()

    private val _viewMode = MutableStateFlow(ViewMode.SPLIT)
    val viewMode: StateFlow<ViewMode> = _viewMode.asStateFlow()

    private val _isExecuting = MutableStateFlow(false)
    val isExecuting: StateFlow<Boolean> = _isExecuting.asStateFlow()

    private val _executionStatus = MutableStateFlow("Run Script")
    val executionStatus: StateFlow<String> = _executionStatus.asStateFlow()

    private var scriptJob: Job? = null

    private val _canFallbackToPreview = MutableStateFlow(false)
    val canFallbackToPreview: StateFlow<Boolean> = _canFallbackToPreview.asStateFlow()

    private val _executionResult = MutableStateFlow<ExecutionResult?>(null)
    val executionResult: StateFlow<ExecutionResult?> = _executionResult.asStateFlow()

    // 3D Viewport Controls
    private val _isWireframe = MutableStateFlow(false)
    val isWireframe: StateFlow<Boolean> = _isWireframe.asStateFlow()

    private val _autoRotate = MutableStateFlow(false)
    val autoRotate: StateFlow<Boolean> = _autoRotate.asStateFlow()

    private val _showGrid = MutableStateFlow(true)
    val showGrid: StateFlow<Boolean> = _showGrid.asStateFlow()

    private val _showRefDummy = MutableStateFlow(false)
    val showRefDummy: StateFlow<Boolean> = _showRefDummy.asStateFlow()

    private val _cameraPreset = MutableStateFlow("iso")
    val cameraPreset: StateFlow<String> = _cameraPreset.asStateFlow()

    // Roblox Prep Pipeline
    private val _robloxPrepEnabled = MutableStateFlow(false)
    val robloxPrepEnabled: StateFlow<Boolean> = _robloxPrepEnabled.asStateFlow()

    private val _robloxBakeColors = MutableStateFlow(true)
    val robloxBakeColors: StateFlow<Boolean> = _robloxBakeColors.asStateFlow()

    private val _robloxPlaceOnGround = MutableStateFlow(true)
    val robloxPlaceOnGround: StateFlow<Boolean> = _robloxPlaceOnGround.asStateFlow()

    private val _robloxMaxTriangles = MutableStateFlow("20000")
    val robloxMaxTriangles: StateFlow<String> = _robloxMaxTriangles.asStateFlow()

    private val _robloxTargetSize = MutableStateFlow("")
    val robloxTargetSize: StateFlow<String> = _robloxTargetSize.asStateFlow()

    // Panels & Modals
    private val _showAiSheet = MutableStateFlow(false)
    val showAiSheet: StateFlow<Boolean> = _showAiSheet.asStateFlow()

    private val _showTemplatesDialog = MutableStateFlow(false)
    val showTemplatesDialog: StateFlow<Boolean> = _showTemplatesDialog.asStateFlow()

    private val _showLogsDrawer = MutableStateFlow(false)
    val showLogsDrawer: StateFlow<Boolean> = _showLogsDrawer.asStateFlow()

    private val _showExportDialog = MutableStateFlow(false)
    val showExportDialog: StateFlow<Boolean> = _showExportDialog.asStateFlow()

    private val _showRobloxPanel = MutableStateFlow(false)
    val showRobloxPanel: StateFlow<Boolean> = _showRobloxPanel.asStateFlow()

    private val _showLibraryPanel = MutableStateFlow(false)
    val showLibraryPanel: StateFlow<Boolean> = _showLibraryPanel.asStateFlow()

    // AI State
    private val _isAiThinking = MutableStateFlow(false)
    val isAiThinking: StateFlow<Boolean> = _isAiThinking.asStateFlow()

    private val _aiThinkingLogs = MutableStateFlow<List<String>>(emptyList())
    val aiThinkingLogs: StateFlow<List<String>> = _aiThinkingLogs.asStateFlow()

    private val _enableHighThinking = MutableStateFlow(true)
    val enableHighThinking: StateFlow<Boolean> = _enableHighThinking.asStateFlow()

    init {
        // Run initial script on startup
        executeCurrentScript()
    }

    fun updateCode(newCode: String) {
        _currentCode.value = newCode
    }

    fun updateTitle(newTitle: String) {
        _currentTitle.value = newTitle
    }

    fun setViewMode(mode: ViewMode) {
        _viewMode.value = mode
    }

    fun toggleWireframe() {
        _isWireframe.value = !_isWireframe.value
    }

    fun toggleAutoRotate() {
        _autoRotate.value = !_autoRotate.value
    }

    fun toggleGrid() {
        _showGrid.value = !_showGrid.value
    }

    fun toggleRefDummy() {
        _showRefDummy.value = !_showRefDummy.value
    }

    fun setCameraPreset(preset: String) {
        _cameraPreset.value = preset
    }

    fun setRobloxPrepEnabled(enabled: Boolean) {
        _robloxPrepEnabled.value = enabled
        executeCurrentScript()
    }

    fun setRobloxBakeColors(bake: Boolean) {
        _robloxBakeColors.value = bake
        if (_robloxPrepEnabled.value) executeCurrentScript()
    }

    fun setRobloxPlaceOnGround(place: Boolean) {
        _robloxPlaceOnGround.value = place
        if (_robloxPrepEnabled.value) executeCurrentScript()
    }

    fun setRobloxMaxTriangles(max: String) {
        _robloxMaxTriangles.value = max
        if (_robloxPrepEnabled.value) executeCurrentScript()
    }

    fun setRobloxTargetSize(size: String) {
        _robloxTargetSize.value = size
        if (_robloxPrepEnabled.value) executeCurrentScript()
    }

    fun setShowAiSheet(show: Boolean) {
        _showAiSheet.value = show
    }

    fun setShowTemplatesDialog(show: Boolean) {
        _showTemplatesDialog.value = show
    }

    fun setShowLogsDrawer(show: Boolean) {
        _showLogsDrawer.value = show
    }

    fun setShowExportDialog(show: Boolean) {
        _showExportDialog.value = show
    }

    fun setShowRobloxPanel(show: Boolean) {
        _showRobloxPanel.value = show
    }

    fun setShowLibraryPanel(show: Boolean) {
        _showLibraryPanel.value = show
    }

    fun setEnableHighThinking(enabled: Boolean) {
        _enableHighThinking.value = enabled
    }

    fun setAiProvider(chosenProvider: AiProvider) {
        _currentAiProvider.value = chosenProvider
        AiSettings.setSelectedProvider(chosenProvider)
    }

    fun isProviderReady(chosenProvider: AiProvider): Boolean {
        return AiServiceFactory.getService(chosenProvider).isAvailable
    }

    fun getApiKeyForProvider(chosenProvider: AiProvider): String {
        return AiSettings.apiKey(chosenProvider)
    }

    fun getModelForProvider(chosenProvider: AiProvider): String {
        return AiSettings.model(chosenProvider)
    }

    fun getBaseUrlForProvider(chosenProvider: AiProvider): String {
        return AiSettings.baseUrl(chosenProvider)
    }

    fun saveAiSettings(chosenProvider: AiProvider, key: String, model: String, baseUrl: String) {
        AiSettings.setApiKey(chosenProvider, key)
        AiSettings.setModel(chosenProvider, model)
        if (AiSettings.hasBaseUrl(chosenProvider)) {
            AiSettings.setBaseUrl(chosenProvider, baseUrl)
        }
    }

    /** Runs the current code once and publishes the result. Used by manual runs and by auto-repair. */
    private suspend fun runEngineOnce(forcePreview: Boolean): ExecutionResult {
        val robloxOptions = BpyEngine.RobloxPrepOptions(
            enabled = _robloxPrepEnabled.value,
            bakeColors = _robloxBakeColors.value,
            placeOnGround = _robloxPlaceOnGround.value,
            maxTriangles = _robloxMaxTriangles.value.toIntOrNull() ?: 20000,
            targetSize = _robloxTargetSize.value.toFloatOrNull()
        )
        val useNative = !forcePreview && NativeBlenderEngine.isAvailable(getApplication())
        val result: ExecutionResult
        if (useNative) {
            _executionStatus.value = "Running Blender..."
            result = NativeBlenderEngine.execute(
                context = getApplication(),
                script = _currentCode.value,
                robloxPrep = robloxOptions,
                onProgress = { progress ->
                    _executionStatus.value = progress
                }
            )
            if (!result.success) {
                _canFallbackToPreview.value = true
            }
        } else {
            _executionStatus.value = if (forcePreview) "Preview Mode..." else "Running Preview..."
            result = engine.executeScript(
                code = _currentCode.value,
                robloxPrep = robloxOptions
            )
        }
        _executionResult.value = result
        return result
    }

    fun executeCurrentScript(forcePreview: Boolean = false) {
        scriptJob = viewModelScope.launch {
            _isExecuting.value = true
            _canFallbackToPreview.value = false
            runEngineOnce(forcePreview)
            if (isActive) {
                _isExecuting.value = false
                _executionStatus.value = "Run Script"
            }
        }
    }

    /** A Python traceback is long and its useful part is the user_script line and the last line. */
    private fun condenseError(message: String): String {
        if (!message.contains("Traceback")) return message.take(600)
        val lines = message.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val scriptLines = lines.filter { it.contains("user_script.py") }.take(3)
        val last = lines.lastOrNull() ?: message.take(300)
        return (scriptLines + last).joinToString(" | ").take(600)
    }

    /** One line per failed statement, or the fatal error, or "no geometry". Empty list means a clean run. */
    private fun scriptProblems(result: ExecutionResult): List<String> {
        val found = LinkedHashSet<String>()
        for (line in result.logs) {
            if (line.startsWith("[skipped]")) found.add(line.removePrefix("[skipped]").trim())
        }
        if (!result.success) {
            found.add(condenseError(result.errorMessage ?: "Execution failed"))
        } else if (result.vertexCount == 0) {
            found.add("The script produced no geometry.")
        }
        return found.take(12)
    }

    /**
     * Runs an AI script; when Blender reports errors, sends them back to the model and runs the fixed
     * script again (up to MAX_AUTO_REPAIRS times). The best version (fewest errors, most geometry) is kept.
     */
    private suspend fun runWithAutoRepair(
        request: String,
        firstCode: String,
        thinking: Boolean,
        sink: (String) -> Unit
    ) {
        var code = firstCode
        _currentCode.value = code
        var bestCode = code
        var bestResult: ExecutionResult? = null
        var bestKey = Int.MAX_VALUE
        var attempt = 0
        try {
            while (true) {
                _isExecuting.value = true
                _canFallbackToPreview.value = false
                if (attempt > 0) delay(1500)
                sink(if (attempt == 0) "▶ Running the script in Blender" else "▶ Running the repaired script (attempt $attempt)")
                val result = runEngineOnce(false)
                val problems = scriptProblems(result)
                val key = (if (result.success) 0 else 1_000_000) + problems.size * 1000 - minOf(result.vertexCount / 100, 999)
                if (problems.isEmpty()) {
                    sink("✅ Ran with no errors (${result.vertexCount} vertices)")
                } else {
                    sink("⚠️ ${problems.size} error(s). First: ${problems.first().take(140)}")
                }
                if (key < bestKey) {
                    bestKey = key
                    bestCode = code
                    bestResult = result
                }
                if (problems.isEmpty() || attempt >= MAX_AUTO_REPAIRS || !currentCoroutineContext().isActive) break
                attempt++
                _executionStatus.value = "Auto-repair $attempt/$MAX_AUTO_REPAIRS..."
                val fixedCode = currentAiService.repairBpyScript(request, code, problems, thinking, sink).getOrNull()
                if (fixedCode.isNullOrBlank() || fixedCode == code) {
                    sink("⚠️ No usable fix came back, keeping the best version")
                    break
                }
                code = fixedCode
                _currentCode.value = code
            }
            if (bestResult != null && bestCode != code) {
                sink("↩ Keeping the best version (earlier attempt had fewer errors)")
                _currentCode.value = bestCode
                _executionResult.value = bestResult
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            sink("❌ Auto-repair stopped: " + (e.message ?: e.javaClass.simpleName))
        }
        _isExecuting.value = false
        _executionStatus.value = "Run Script"
    }

    // ---------------- on-device image to 3D (TripoSR) ----------------

    class NeuralVariantUi(
        val variant: TripoSrModelStore.Variant,
        val installed: Boolean,
        val active: Boolean,
        val assessment: DeviceProfile.Assessment,
        val recommended: Boolean
    )

    data class NeuralUi(
        val device: DeviceProfile.Info? = null,
        val variants: List<NeuralVariantUi> = emptyList(),
        val quality: TripoSrEngine.Quality = TripoSrEngine.Quality.BALANCED,
        val recommendedQuality: TripoSrEngine.Quality = TripoSrEngine.Quality.BALANCED,
        val busy: Boolean = false,
        val downloadingId: String? = null,
        val status: String = "",
        val benchmark: String? = null,
        val lastRun: String? = null
    )

    private val _showNeuralPanel = MutableStateFlow(false)
    val showNeuralPanel: StateFlow<Boolean> = _showNeuralPanel.asStateFlow()
    private val _neuralUi = MutableStateFlow(NeuralUi())
    val neuralUi: StateFlow<NeuralUi> = _neuralUi.asStateFlow()
    private var neuralJob: Job? = null

    private fun neuralPrefs() = getApplication<Application>().getSharedPreferences("neural_models", Context.MODE_PRIVATE)

    fun refreshNeural() {
        val ctx = getApplication<Application>()
        val info = DeviceProfile.read(ctx)
        val best = DeviceProfile.best(info)
        val activeId = TripoSrModelStore.activeId(ctx)
        val rec = DeviceProfile.recommendedQuality(info)
        val saved = neuralPrefs().getString("quality", null)?.let { name ->
            TripoSrEngine.Quality.values().firstOrNull { it.name == name }
        }
        val rows = TripoSrModelStore.VARIANTS.map { v ->
            NeuralVariantUi(
                v, TripoSrModelStore.isInstalled(ctx, v), v.id == activeId,
                DeviceProfile.assess(info, v), best?.id == v.id
            )
        }
        _neuralUi.value = _neuralUi.value.copy(
            device = info, variants = rows, quality = saved ?: rec, recommendedQuality = rec,
            lastRun = neuralPrefs().getString("last_run", null)
        )
    }

    fun openNeuralPanel() {
        refreshNeural()
        _showAiSheet.value = false
        _showNeuralPanel.value = true
    }

    fun closeNeuralPanel() {
        _showNeuralPanel.value = false
    }

    /** True when at least one model is installed, so the image picker can open straight away. */
    fun neuralReady(): Boolean = TripoSrModelStore.anyInstalled(getApplication<Application>())

    fun setNeuralQuality(q: TripoSrEngine.Quality) {
        neuralPrefs().edit().putString("quality", q.name).apply()
        _neuralUi.value = _neuralUi.value.copy(quality = q)
    }

    fun setActiveVariant(id: String) {
        val v = TripoSrModelStore.VARIANTS.firstOrNull { it.id == id } ?: return
        TripoSrModelStore.setActive(getApplication<Application>(), v)
        refreshNeural()
    }

    fun deleteVariant(id: String) {
        val v = TripoSrModelStore.VARIANTS.firstOrNull { it.id == id } ?: return
        TripoSrModelStore.delete(getApplication<Application>(), v)
        refreshNeural()
        _neuralUi.value = _neuralUi.value.copy(status = "${v.title} deleted")
    }

    fun cancelNeuralDownload() {
        neuralJob?.cancel()
    }

    fun downloadVariant(id: String) {
        val v = TripoSrModelStore.VARIANTS.firstOrNull { it.id == id } ?: return
        if (neuralJob?.isActive == true) return
        neuralJob = viewModelScope.launch {
            val ctx = getApplication<Application>()
            _neuralUi.value = _neuralUi.value.copy(busy = true, downloadingId = id, status = "Starting download...")
            try {
                TripoSrModelStore.download(ctx, v) { msg -> _neuralUi.value = _neuralUi.value.copy(status = msg) }
                TripoSrModelStore.setActive(ctx, v)
                refreshNeural()
                _neuralUi.value = _neuralUi.value.copy(status = "${v.title} is ready")
            } catch (e: CancellationException) {
                _neuralUi.value = _neuralUi.value.copy(status = "Download paused: tap Download to resume")
                throw e
            } catch (e: Throwable) {
                _neuralUi.value = _neuralUi.value.copy(status = "Download failed: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                _neuralUi.value = _neuralUi.value.copy(busy = false, downloadingId = null)
            }
        }
    }

    fun runNeuralBenchmark() {
        if (neuralJob?.isActive == true) return
        neuralJob = viewModelScope.launch {
            _neuralUi.value = _neuralUi.value.copy(busy = true, status = "Testing your phone...")
            try {
                val r = withContext(Dispatchers.Default) { DeviceProfile.benchmark(getApplication<Application>()) }
                val text = "CPU single thread %.1f GFLOPS; memory the app could grab right now: %d MB (test took %.1f s)"
                    .format(r.gflops, r.memoryProbeMb, r.seconds)
                _neuralUi.value = _neuralUi.value.copy(benchmark = text, status = "Test finished")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _neuralUi.value = _neuralUi.value.copy(status = "Test failed: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                _neuralUi.value = _neuralUi.value.copy(busy = false)
            }
        }
    }

    /** Picture -> GLB with the active TripoSR model. Opens the model panel instead when no model is installed. */
    fun generateFromImage(uri: Uri) {
        val ctx = getApplication<Application>()
        val model = TripoSrModelStore.active(ctx)
        if (model == null) {
            openNeuralPanel()
            return
        }
        if (_neuralUi.value.device == null) refreshNeural()
        val quality = _neuralUi.value.quality
        _showAiSheet.value = false
        scriptJob = viewModelScope.launch {
            _isExecuting.value = true
            _canFallbackToPreview.value = false
            val started = System.currentTimeMillis()
            try {
                _executionStatus.value = "Reading the image..."
                val bitmap = withContext(Dispatchers.IO) {
                    val resolver = ctx.contentResolver
                    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    resolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
                    var sample = 1
                    while (bounds.outWidth / sample > 2048 || bounds.outHeight / sample > 2048) sample *= 2
                    val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
                    resolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, opts) }
                        ?: throw java.io.IOException("Could not read the image")
                }
                val result = TripoSrEngine(ctx).generate(bitmap, model, quality) { _executionStatus.value = it }
                neuralPrefs().edit().putString(
                    "last_run",
                    "Last run: model ${model.variantId}, ${quality.label}, triplane ${result.triplaneMs / 1000}s, total ${result.totalMs / 1000}s"
                ).apply()
                _executionResult.value = ExecutionResult(
                    success = true,
                    glbBase64 = android.util.Base64.encodeToString(result.glb, android.util.Base64.NO_WRAP),
                    vertexCount = result.vertices,
                    faceCount = result.triangles,
                    executionTimeMs = System.currentTimeMillis() - started,
                    logs = result.log
                )
                _currentTitle.value = "Image to 3D"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                val msg = e.message ?: e.javaClass.simpleName
                _executionResult.value = ExecutionResult(
                    success = false,
                    logs = listOf("Image to 3D failed: $msg"),
                    errorMessage = msg
                )
                Toast.makeText(ctx, "Image to 3D failed: $msg", Toast.LENGTH_LONG).show()
            } finally {
                _isExecuting.value = false
                _executionStatus.value = "Run Script"
            }
        }
    }

    fun cancelExecution() {
        val job = scriptJob ?: return
        _executionStatus.value = "Cancelling..."
        job.cancel()
        scriptJob = null
        _executionResult.value = ExecutionResult(
            success = false,
            logs = listOf("Cancelled by user."),
            errorMessage = "Cancelled by user."
        )
        _isExecuting.value = false
        _executionStatus.value = "Run Script"
    }

    fun executePreviewMode() {
        executeCurrentScript(forcePreview = true)
    }

    fun loadTemplate(template: BpyTemplate) {
        _currentTitle.value = template.title
        _currentCode.value = template.code
        _showTemplatesDialog.value = false
        executeCurrentScript()
    }

    fun loadScript(script: ScriptEntity) {
        _currentTitle.value = script.title
        _currentCode.value = script.code
        _showLibraryPanel.value = false
        executeCurrentScript()
    }

    fun saveCurrentScript(name: String? = null) {
        viewModelScope.launch {
            val label = name?.trim()?.ifEmpty { null } ?: _currentTitle.value
            val script = ScriptEntity(
                title = label,
                code = _currentCode.value,
                lastVertexCount = _executionResult.value?.vertexCount ?: 0,
                lastFaceCount = _executionResult.value?.faceCount ?: 0
            )
            scriptDao.insertScript(script)
            Toast.makeText(getApplication(), "Script '$label' saved to Library", Toast.LENGTH_SHORT).show()
        }
    }

    fun deleteScript(script: ScriptEntity) {
        viewModelScope.launch {
            scriptDao.deleteScript(script)
            Toast.makeText(getApplication(), "Script deleted", Toast.LENGTH_SHORT).show()
        }
    }

    fun insertSnippet(snippet: String) {
        val current = _currentCode.value
        _currentCode.value = if (current.endsWith("\n") || current.isEmpty()) {
            current + snippet
        } else {
            "$current\n$snippet"
        }
    }

    fun requestAiGeneration(prompt: String) {
        val chosenProvider = _currentAiProvider.value
        if (!currentAiService.isAvailable) {
            Toast.makeText(getApplication(), "Provider unavailable: ${chosenProvider.name}", Toast.LENGTH_SHORT).show()
            return
        }

        val crashGuard = CoroutineExceptionHandler { _, error ->
            _isAiThinking.value = false
            _isExecuting.value = false
            _executionStatus.value = "Run Script"
            Toast.makeText(getApplication(), "Unexpected error: ${error.message}", Toast.LENGTH_LONG).show()
        }
        scriptJob = viewModelScope.launch(crashGuard) {
            _isAiThinking.value = true
            _aiThinkingLogs.value = listOf("Initializing generation...")

            // Step 1: Enhance prompt if needed using the current chosenProvider
            val promptEnhancer = BpyPromptEnhancer()
            val enhancedPrompt = promptEnhancer.enhanceIfNeeded(prompt, chosenProvider)

            val isHighThinking = _enableHighThinking.value
            val modelName = when (chosenProvider) {
                AiProvider.GEMINI_FIREBASE -> if (isHighThinking) "gemini-4-argon" else "gemini-3.8-flash"
                else -> AiSettings.model(chosenProvider)
            }
            val modelDisplayName = if (isHighThinking) "$modelName (thinking on)" else modelName

            val logs = mutableListOf<String>()
            logs.add("🤖 Provider: ${chosenProvider.displayName} | $modelDisplayName")
            logs.add("📝 Mode: ${if (enhancedPrompt != prompt) "Enhanced prompt, two-pass" else "Two-pass"}")
            if (enhancedPrompt != prompt) logs.add("🔧 Prompt expanded to ${enhancedPrompt.split(Regex("\\s+")).size} words")
            _aiThinkingLogs.value = logs.toList()

            val sink: (String) -> Unit = { log ->
                // A finished "~✔" status line becomes a normal line before anything new is added.
                if (logs.isNotEmpty() && logs.last().startsWith("~✔")) {
                    logs[logs.size - 1] = logs.last().removePrefix("~")
                }
                // Other "~" lines are live status lines: each one replaces the previous live line.
                if (log.startsWith("~") && logs.isNotEmpty() && logs.last().startsWith("~")) {
                    logs[logs.size - 1] = log
                } else {
                    logs.add(log)
                }
                _aiThinkingLogs.value = logs.toList()
            }

            val result = currentAiService.generateBpyScriptWithStreaming(
                prompt = enhancedPrompt,
                enableHighThinking = isHighThinking,
                useTwoPass = true,
                onLog = sink
            )

            val generatedCode = result.getOrNull()
            if (generatedCode == null) {
                _isAiThinking.value = false
                Toast.makeText(getApplication(), "AI error: ${result.exceptionOrNull()?.message}", Toast.LENGTH_LONG).show()
                return@launch
            }

            _currentTitle.value = "AI: " + prompt.take(24)
            runWithAutoRepair(enhancedPrompt, generatedCode, isHighThinking, sink)
            _isAiThinking.value = false
            _showAiSheet.value = false
        }
    }

    fun generateRobloxLuauSnippet(): String {
        return """
-- Roblox Studio Command Bar Snippet
local InsertService = game:GetService("InsertService")
local Workspace = game:GetService("Workspace")

-- BPy Model Lab: ${_currentTitle.value}
print("Importing ${_currentTitle.value} generated via BPy Model Lab...")
        """.trimIndent()
    }

    fun shareModelFile(context: Context, format: String) {
        val result = _executionResult.value ?: return
        try {
            val cacheDir = context.cacheDir
            val filename = "bpy_model_${System.currentTimeMillis()}"

            val file = when (format.uppercase()) {
                "OBJ" -> {
                    val objContent = result.objText ?: return
                    val f = File(cacheDir, "$filename.obj")
                    f.writeText(objContent)
                    f
                }
                "PY" -> {
                    val f = File(cacheDir, "$filename.py")
                    f.writeText(_currentCode.value)
                    f
                }
                else -> { // GLB
                    val glbBase64 = result.glbBase64?.substringAfter("base64,") ?: return
                    val bytes = android.util.Base64.decode(glbBase64, android.util.Base64.DEFAULT)
                    val f = File(cacheDir, "$filename.glb")
                    FileOutputStream(f).use { it.write(bytes) }
                    f
                }
            }

            val uri: Uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.filechosenProvider",
                file
            )

            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = when (format.uppercase()) {
                    "OBJ" -> "text/plain"
                    "PY" -> "text/x-python"
                    else -> "model/gltf-binary"
                }
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(shareIntent, "Share $format 3D Model"))
        } catch (e: Exception) {
            Toast.makeText(context, "Export error: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }
}
