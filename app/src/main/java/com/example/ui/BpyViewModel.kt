package com.example.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.GeminiAiService
import com.example.data.db.AppDatabase
import com.example.data.model.ExecutionResult
import com.example.data.model.ScriptEntity
import com.example.engine.BpyEngine
import com.example.engine.BpyTemplate
import com.example.engine.BpyTemplates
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
    private val aiService = GeminiAiService()

    val savedScripts: StateFlow<List<ScriptEntity>> = scriptDao.getAllScripts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _currentTitle = MutableStateFlow("Procedural Scene")
    val currentTitle: StateFlow<String> = _currentTitle.asStateFlow()

    private val _currentCode = MutableStateFlow(BpyTemplates.list[0].code)
    val currentCode: StateFlow<String> = _currentCode.asStateFlow()

    private val _viewMode = MutableStateFlow(ViewMode.SPLIT)
    val viewMode: StateFlow<ViewMode> = _viewMode.asStateFlow()

    private val _isExecuting = MutableStateFlow(false)
    val isExecuting: StateFlow<Boolean> = _isExecuting.asStateFlow()

    private val _executionResult = MutableStateFlow<ExecutionResult?>(null)
    val executionResult: StateFlow<ExecutionResult?> = _executionResult.asStateFlow()

    private val _isWireframe = MutableStateFlow(false)
    val isWireframe: StateFlow<Boolean> = _isWireframe.asStateFlow()

    private val _autoRotate = MutableStateFlow(false)
    val autoRotate: StateFlow<Boolean> = _autoRotate.asStateFlow()

    private val _showAiSheet = MutableStateFlow(false)
    val showAiSheet: StateFlow<Boolean> = _showAiSheet.asStateFlow()

    private val _showTemplatesDialog = MutableStateFlow(false)
    val showTemplatesDialog: StateFlow<Boolean> = _showTemplatesDialog.asStateFlow()

    private val _showLogsDrawer = MutableStateFlow(false)
    val showLogsDrawer: StateFlow<Boolean> = _showLogsDrawer.asStateFlow()

    private val _showExportDialog = MutableStateFlow(false)
    val showExportDialog: StateFlow<Boolean> = _showExportDialog.asStateFlow()

    private val _isAiThinking = MutableStateFlow(false)
    val isAiThinking: StateFlow<Boolean> = _isAiThinking.asStateFlow()

    private val _aiThinkingLogs = MutableStateFlow<List<String>>(emptyList())
    val aiThinkingLogs: StateFlow<List<String>> = _aiThinkingLogs.asStateFlow()

    private val _enableHighThinking = MutableStateFlow(true)
    val enableHighThinking: StateFlow<Boolean> = _enableHighThinking.asStateFlow()

    init {
        // Run default template on launch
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

    fun setEnableHighThinking(enabled: Boolean) {
        _enableHighThinking.value = enabled
    }

    fun executeCurrentScript() {
        viewModelScope.launch {
            _isExecuting.value = true
            val result = engine.executeScript(_currentCode.value)
            _executionResult.value = result
            _isExecuting.value = false
        }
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
        executeCurrentScript()
    }

    fun saveCurrentScript() {
        viewModelScope.launch {
            val script = ScriptEntity(
                title = _currentTitle.value,
                code = _currentCode.value,
                lastVertexCount = _executionResult.value?.vertexCount ?: 0,
                lastFaceCount = _executionResult.value?.faceCount ?: 0
            )
            scriptDao.insertScript(script)
            Toast.makeText(getApplication(), "Script saved to Library", Toast.LENGTH_SHORT).show()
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
        viewModelScope.launch {
            _isAiThinking.value = true
            _aiThinkingLogs.value = listOf(
                "Analyzing 3D geometric requirements...",
                "Activating Gemini 4 Argon with High Thinking...",
                "Formulating parametric coordinates & transform matrices...",
                "Generating clean BPY syntax with modifiers..."
            )

            val result = aiService.generateBpyScript(prompt, _enableHighThinking.value)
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
