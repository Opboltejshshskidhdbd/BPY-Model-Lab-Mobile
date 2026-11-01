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
import com.example.ai.GeminiAiService
import com.example.data.db.AppDatabase
import com.example.data.model.ExecutionResult
import com.example.data.model.ScriptEntity
import com.example.engine.BpyEngine
import com.example.engine.BpyTemplate
import com.example.engine.BpyTemplates
import com.example.engine.NativeBlenderEngine
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream

enum class ViewMode {
    SPLIT,
    CODE_ONLY,
    VIEWER_ONLY
}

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

    private val aiService = GeminiAiService()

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

    fun setAiProvider(provider: AiProvider) {
        _currentAiProvider.value = provider
        AiSettings.setSelectedProvider(provider)
    }

    fun isProviderReady(provider: AiProvider): Boolean {
        return AiServiceFactory.getService(provider).isAvailable
    }

    fun getApiKeyForProvider(provider: AiProvider): String {
        return AiSettings.apiKey(provider)
    }

    fun getModelForProvider(provider: AiProvider): String {
        return AiSettings.model(provider)
    }

    fun getBaseUrlForProvider(provider: AiProvider): String {
        return AiSettings.baseUrl(provider)
    }

    fun saveAiSettings(provider: AiProvider, key: String, model: String, baseUrl: String) {
        AiSettings.setApiKey(provider, key)
        AiSettings.setModel(provider, model)
        if (AiSettings.hasBaseUrl(provider)) {
            AiSettings.setBaseUrl(provider, baseUrl)
        }
    }

    fun executeCurrentScript(forcePreview: Boolean = false) {
        scriptJob = viewModelScope.launch {
            _isExecuting.value = true
            _canFallbackToPreview.value = false

            val robloxOptions = BpyEngine.RobloxPrepOptions(
                enabled = _robloxPrepEnabled.value,
                bakeColors = _robloxBakeColors.value,
                placeOnGround = _robloxPlaceOnGround.value,
                maxTriangles = _robloxMaxTriangles.value.toIntOrNull() ?: 20000,
                targetSize = _robloxTargetSize.value.toFloatOrNull()
            )

            val useNative = !forcePreview && NativeBlenderEngine.isAvailable(getApplication())

            if (useNative) {
                _executionStatus.value = "Running Blender..."
                val result = NativeBlenderEngine.execute(
                    context = getApplication(),
                    script = _currentCode.value,
                    robloxPrep = robloxOptions,
                    onProgress = { progress ->
                        _executionStatus.value = progress
                    }
                )
                _executionResult.value = result
                if (!result.success) {
                    _canFallbackToPreview.value = true
                }
            } else {
                _executionStatus.value = if (forcePreview) "Preview Mode..." else "Running Preview..."
                val result = engine.executeScript(
                    code = _currentCode.value,
                    robloxPrep = robloxOptions
                )
                _executionResult.value = result
            }

            if (isActive) {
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

        viewModelScope.launch {
            _isAiThinking.value = true
            val modelName = when (chosenProvider) {
                AiProvider.GEMINI_FIREBASE -> "Gemini 4 Argon"
                else -> chosenProvider.displayName
            }
            _aiThinkingLogs.value = listOf(
                "Analyzing 3D geometric requirements...",
                "Activating $modelName with High Thinking...",
                "Formulating parametric coordinates & transform matrices...",
                "Generating clean BPY syntax with modifiers..."
            )

            val result = currentAiService.generateBpyScript(prompt, _enableHighThinking.value)
            _isAiThinking.value = false

            result.onSuccess { generatedCode ->
                _currentCode.value = generatedCode
                _currentTitle.value = "AI: " + prompt.take(24)
                _showAiSheet.value = false
                executeCurrentScript()
            }.onFailure { error ->
                Toast.makeText(getApplication(), "AI error: ${error.message}", Toast.LENGTH_LONG).show()
            }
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
                "${context.packageName}.fileprovider",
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
