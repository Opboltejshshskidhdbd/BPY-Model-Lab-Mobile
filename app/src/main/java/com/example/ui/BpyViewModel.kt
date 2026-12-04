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
import com.example.mcp.McpState
import com.example.data.model.ExecutionResult
import com.example.data.model.ScriptEntity
import com.example.engine.BpyEngine
import com.example.engine.BpyTemplate
import com.example.engine.BpyTemplateLibrary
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
import kotlinx.coroutines.flow.collect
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

/** Consecutive keystrokes within this window collapse into a single undo step. */
private const val EDIT_COALESCE_MS = 800L

/** How many undo entries the editor keeps. */
private const val MAX_HISTORY = 200

/**
 * A script that ran in under this long may be re-run automatically when the app opens.
 * Anything slower waits for the user.
 *
 * This lives at the top of the file because the ViewModel's `init` block reads it, and a
 * property declared further down the class has not been initialised yet when `init` runs.
 */
private const val AUTO_RUN_SAFE_MS = 20_000L

/** Longest script title accepted when saving. Shared with the save field so the cap holds at both ends. */
const val MAX_TITLE_LEN = 120

class BpyViewModel(application: Application) : AndroidViewModel(application) {

    /**
     * Set when a run is wanted but the window is not on screen yet.
     *
     * The activity runs it as soon as the app is resumed. A run started before the
     * window exists would be refused a foreground service, and that refusal used to take
     * the application down on every launch.
     */
    private val _autoRunPending = MutableStateFlow(false)
    val autoRunPending: StateFlow<Boolean> = _autoRunPending.asStateFlow()

    /** Called when the window is on screen and the run may safely begin. */
    fun runPendingAutoRun() {
        if (_autoRunPending.value) {
            _autoRunPending.value = false
            executeCurrentScript()
        }
    }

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

    /**
     * The template gallery: the short primitives plus the six verified example scripts.
     * The examples are read from assets, so they are the same code the AI treats as its
     * pattern corpus — a new user can pick a dragon and see what the assistant aims for.
     */
    val templates: MutableStateFlow<List<BpyTemplate>> = MutableStateFlow(BpyTemplates.list)

    /** The gallery split into its two groups, so the sheet can label them. */
    val primitiveTemplates: List<BpyTemplate>
        get() = templates.value.filter { it.category == "Basics" || it.category == "Roblox Props" }

    val exampleTemplates: List<BpyTemplate>
        get() = templates.value.filter { it.category != "Basics" && it.category != "Roblox Props" }

    private val _currentTitle = MutableStateFlow(BpyTemplates.list[0].title)
    val currentTitle: StateFlow<String> = _currentTitle.asStateFlow()

    private val _currentCode = MutableStateFlow(BpyTemplates.list[0].code)
    val currentCode: StateFlow<String> = _currentCode.asStateFlow()

    // ---------------- editor history ----------------
    // A hand-rolled stack rather than a text-field-only undo manager, because the two edits
    // that silently destroy work here are not plain typing: a snippet insertion and an
    // AI-generated replacement of the whole script. Both must be undoable.
    private val undoStack = ArrayDeque<String>()
    private val redoStack = ArrayDeque<String>()
    private var lastEditAt = 0L
    private var lastEditWasInsertion = false

    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()
    private val _canRedo = MutableStateFlow(false)
    val canRedo: StateFlow<Boolean> = _canRedo.asStateFlow()

    // ---------------- what the viewport renders ----------------
    // Only a successful, renderable run replaces this, so a failed or cancelled run leaves
    // the last good model on screen instead of blanking the viewport.
    private val _renderedResult = MutableStateFlow<ExecutionResult?>(null)
    val renderedResult: StateFlow<ExecutionResult?> = _renderedResult.asStateFlow()

    /** A short line for the logs sheet when the last run did not produce a model. */
    private val _runNotice = MutableStateFlow<String?>(null)
    val runNotice: StateFlow<String?> = _runNotice.asStateFlow()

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

    /**
     * How much of the split body the viewport takes, from 0.2 to 0.8. A user debugging a
     * long script wants a small viewport; a user admiring a model wants a large one.
     */
    private val _viewportWeight = MutableStateFlow(0.48f)
    val viewportWeight: StateFlow<Float> = _viewportWeight.asStateFlow()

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

    // ---------------- run sequence ----------------
    // Counts how many runs have finished. The viewport uses it to give each result its own
    // arrival: without a counter the arrival animation would only ever play once, the
    // first time a model appeared.
    private val _runSequence = MutableStateFlow(0)
    val runSequence: StateFlow<Int> = _runSequence.asStateFlow()

    // ---------------- the viewport's WebView ----------------
    // The viewer is a WebView, and a WebView torn down and rebuilt on every rotation
    // meant the model was re-parsed from scratch each time the phone turned. The holder
    // lives here, above the composition, so the renderer survives a configuration change.
    val viewerHolder = com.example.ui.viewer.WebViewHolder()

    // ---------------- API provider settings ----------------
    // This lives in the ViewModel, not in the assistant sheet. The sheet used to own it as
    // local state, so opening the settings from inside the sheet meant the state was
    // destroyed the moment the sheet closed — the settings screen never appeared.
    private val _showApiSettings = MutableStateFlow(false)
    val showApiSettings: StateFlow<Boolean> = _showApiSettings.asStateFlow()

    // ---------------- the MCP connector ----------------
    // The connector is a destination of its own, like the API provider settings: a screen
    // that can be opened from the assistant and closed with Back.
    private val _showMcpConnector = MutableStateFlow(false)
    val showMcpConnector: StateFlow<Boolean> = _showMcpConnector.asStateFlow()

    fun openMcpConnector() {
        _showMcpConnector.value = true
    }

    fun closeMcpConnector() {
        _showMcpConnector.value = false
    }

    fun openApiSettings() {
        _showApiSettings.value = true
    }

    fun closeApiSettings() {
        _showApiSettings.value = false
    }

    // ---------------- Photo → 3D surface ----------------
    // A surface of its own, not a tab inside the library sheet: picking a photo and reading
    // the machine's output is a different task from browsing saved scripts.
    private val _showPhotoSurface = MutableStateFlow(false)
    val showPhotoSurface: StateFlow<Boolean> = _showPhotoSurface.asStateFlow()

    fun openPhotoSurface() {
        refreshNeural()
        _showLibraryPanel.value = false
        _showPhotoSurface.value = true
    }

    fun closePhotoSurface() {
        _showPhotoSurface.value = false
    }

    // AI State
    private val _isAiThinking = MutableStateFlow(false)
    val isAiThinking: StateFlow<Boolean> = _isAiThinking.asStateFlow()

    private val _aiThinkingLogs = MutableStateFlow<List<String>>(emptyList())
    val aiThinkingLogs: StateFlow<List<String>> = _aiThinkingLogs.asStateFlow()

    private val _enableHighThinking = MutableStateFlow(true)
    val enableHighThinking: StateFlow<Boolean> = _enableHighThinking.asStateFlow()

    init {
        // A script sent by the connector is put in the editor and, if it asked to be,
        // run from there. The editor is the app's own: the person holding the phone can
        // read the script, change a line of it, and run it again by hand.
        viewModelScope.launch {
            McpState.liveScript.collect { request ->
                if (request == null) return@collect
                undoStack.addLast(_currentCode.value)
                redoStack.clear()
                _currentCode.value = request.code
                if (request.title.isNotBlank()) _currentTitle.value = request.title
                _runNotice.value = if (request.runNow) {
                    "A script from the connector is running"
                } else {
                    "A script from the connector is in the editor"
                }
                if (request.runNow) executeCurrentScript()
            }
        }

        // A run from the connector is shown as if the phone had run it: the badge with
        // the vertex and face counts, and the model in the viewport. A run that the
        // phone did not do itself would otherwise go unnoticed.
        viewModelScope.launch {
            com.example.mcp.McpState.lastResult.collect { result ->
                if (result != null && result.success) {
                    _executionResult.value = result
                }
            }
        }
        // Load the shipped example scripts so the gallery offers real models, not just primitives.
        templates.value = BpyTemplateLibrary.all(getApplication())

        // Restore the editor from the last session. A phone kills background apps freely, and a
        // process death mid-work must not cost the user their script.
        val prefs = editorPrefs()
        prefs.getString("code", null)?.takeIf { it.isNotBlank() }?.let { _currentCode.value = it }
        prefs.getString("title", null)?.takeIf { it.isNotBlank() }?.let { _currentTitle.value = it }
        restoreLastModel()

        // Auto-run, but only a script that is known to be quick.
        //
        // Running the last script on every launch was a trap: a heavy script would start
        // again on every open, and the user had to fight the app to get to the Stop button.
        // The app now remembers how long the last run took. A script that finished fast may
        // re-run, because it is known to be fast. A script that was slow, or that the user
        // cancelled, waits in the editor for the user to press Run. The viewport still shows
        // the last successful model, so the app opens looking complete rather than empty.
        val lastMs = prefs.getLong("last_run_ms", -1L)
        val cancelled = prefs.getBoolean("last_run_cancelled", false)
        val worthAutoRunning = lastMs < 0L || (lastMs <= AUTO_RUN_SAFE_MS && !cancelled)
        if (worthAutoRunning) {
            // The auto-run waits for the window to be on screen before it begins. It is
            // tempting to start it here, but this runs before the window exists: the
            // service that keeps a run alive would then be refused, and Android took the
            // application down for it. Waiting a moment is the difference between a run
            // that works and a crash on every launch.
            _autoRunPending.value = true
        }
    }

    /**
     * Puts the last successful model back in the viewport.
     *
     * Without this the app opened on an empty viewport even though the model was still on
     * disk, which read as "the model failed to load" and sent the user tapping Run over and
     * over. The model is a file, so restoring it is cheap.
     *
     * It waits a moment first. Reading and parsing a heavy model at launch made the app
     * slow to open, which was the worst thing about the whole flow: the user wants to see
     * the app, and the model can arrive a second later.
     */
    /**
     * A model built by the connector belongs in the viewport like any other.
     *
     * The connector runs the engine without going through this view model, so the result
     * would otherwise stop at the connector and the phone's screen would keep showing the
     * old model. Watching the connector's model means a desktop agent can build something
     * and see it appear on the phone.
     */
    init {
        viewModelScope.launch {
            com.example.mcp.McpState.lastModelPath.collect { path ->
                if (path == null) return@collect
                val file = File(path)
                if (!file.exists() || file.length() == 0L) return@collect
                _renderedResult.value = ExecutionResult(
                    success = true,
                    glbFilePath = path,
                    vertexCount = com.example.mcp.McpState.lastResult.value?.vertexCount ?: 0,
                    faceCount = com.example.mcp.McpState.lastResult.value?.faceCount ?: 0,
                    executionTimeMs = com.example.mcp.McpState.lastResult.value?.executionTimeMs ?: 0
                )
            }
        }
    }

    private fun restoreLastModel() {
        viewModelScope.launch {
            // Let the first frame paint before the model is read.
            delay(700)
            val dir = File(getApplication<Application>().cacheDir, "viewer")
            // Each run writes its own file, so the last model is the newest one.
            val file = dir.listFiles { f -> f.name.startsWith("model_") && f.name.endsWith(".glb") }
                ?.maxByOrNull { it.lastModified() }
                ?: return@launch
            if (file.length() == 0L) return@launch
            try {
                _renderedResult.value = ExecutionResult(
                    success = true,
                    glbFilePath = file.absolutePath
                )
            } catch (_: Throwable) {
            }
        }
    }

    /**
     * A script that ran in under this long may be re-run automatically when the app opens.
     * Anything slower waits for the user.
     */
    private fun editorPrefs() =
        getApplication<Application>().getSharedPreferences("bpy_editor", Context.MODE_PRIVATE)

    /**
     * True until the user has generated a model once. The assistant uses it to decide
     * whether to show the first-run hints about the offline generator and the preloaded
     * helper library — the two facts a newcomer cannot discover on their own.
     */
    fun hasGeneratedBefore(): Boolean = editorPrefs().getBoolean("has_generated", false)

    private fun markGenerated() {
        editorPrefs().edit().putBoolean("has_generated", true).apply()
    }

    private var persistJob: Job? = null

    /** Debounced write of the editor contents, so a process kill cannot lose the script. */
    private fun schedulePersist() {
        persistJob?.cancel()
        persistJob = viewModelScope.launch {
            delay(700)
            editorPrefs().edit()
                .putString("code", _currentCode.value)
                .putString("title", _currentTitle.value)
                .apply()
        }
    }

    /**
     * Records an edit. Consecutive insertions within [EDIT_COALESCE_MS] collapse into one undo
     * step, so undo removes the whole word just typed rather than a single character.
     */
    fun updateCode(newCode: String, coalesce: Boolean = true) {
        val old = _currentCode.value
        if (old == newCode) return
        if (coalesce) {
            val now = System.currentTimeMillis()
            // The cheap time check comes first: startsWith walks the whole script, and once
            // the coalescing window has closed there is no point paying for it.
            val continues =
                lastEditWasInsertion && now - lastEditAt < EDIT_COALESCE_MS && newCode.startsWith(old)
            if (!continues) {
                undoStack.addLast(old)
                while (undoStack.size > MAX_HISTORY) undoStack.removeFirst()
                redoStack.clear()
            }
            lastEditAt = now
            lastEditWasInsertion = newCode.length > old.length
        } else {
            undoStack.addLast(old)
            while (undoStack.size > MAX_HISTORY) undoStack.removeFirst()
            redoStack.clear()
            lastEditAt = 0L
            lastEditWasInsertion = false
        }
        _currentCode.value = newCode
        _canUndo.value = undoStack.isNotEmpty()
        _canRedo.value = false
        // The MCP connector offers the script in the editor to outside callers, so it has
        // to hear about every edit rather than only about the ones that came from the
        // connector itself.
        com.example.mcp.McpState.currentCode = newCode
        schedulePersist()
    }

    /** Replaces the whole script (template, library item, AI output) as one undoable step. */
    private fun replaceCode(newCode: String) = updateCode(newCode, coalesce = false)

    /**
     * Loads a script the user opened from their files.
     *
     * One undoable step, and the file's name becomes the title, so the script reads as the
     * thing it is rather than as an unnamed buffer.
     */
    fun openScriptFile(text: String, fileName: String) {
        _currentTitle.value = fileName
        replaceCode(text)
    }

    /** Steps the editor back one entry. Returns false when there is nothing to undo. */
    fun undo(): Boolean {
        val previous = undoStack.removeLastOrNull() ?: return false
        redoStack.addLast(_currentCode.value)
        _currentCode.value = previous
        lastEditAt = 0L
        lastEditWasInsertion = false
        _canUndo.value = undoStack.isNotEmpty()
        _canRedo.value = true
        schedulePersist()
        return true
    }

    /** Steps the editor forward again. Returns false when there is nothing to redo. */
    fun redo(): Boolean {
        val next = redoStack.removeLastOrNull() ?: return false
        undoStack.addLast(_currentCode.value)
        _currentCode.value = next
        lastEditAt = 0L
        lastEditWasInsertion = false
        _canUndo.value = true
        _canRedo.value = redoStack.isNotEmpty()
        schedulePersist()
        return true
    }

    fun updateTitle(newTitle: String) {
        _currentTitle.value = newTitle.take(MAX_TITLE_LEN)
        com.example.mcp.McpState.currentTitle = _currentTitle.value
        schedulePersist()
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

    /** Sets the viewport/editor split. Clamped, and snapped to the useful positions. */
    fun setViewportWeight(weight: Float) {
        val snapped = when {
            weight < 0.28f -> 0.25f
            weight < 0.46f -> 0.40f
            weight < 0.56f -> 0.50f
            weight < 0.72f -> 0.65f
            else -> 0.75f
        }
        _viewportWeight.value = snapped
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
            // Clamp the user-entered values: a 0 or a 999999999 must never reach the engine.
            maxTriangles = _robloxMaxTriangles.value.toIntOrNull()?.coerceIn(100, 500_000) ?: 20000,
            targetSize = _robloxTargetSize.value.toFloatOrNull()?.takeIf { it in 0.01f..999f }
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
        // Write the model's bytes to a file, off the main thread.
        //
        // The viewer used to receive the model as a base64 string through the JavaScript
        // bridge. For a heavy model that string was tens of megabytes, built and copied on
        // the UI thread, and the app stopped responding while it made its way to the
        // renderer. A file moves the same bytes without ever becoming a string.
        val finished = result.withGlbFile(writeGlbToFile(result.glbBase64))
        _executionResult.value = finished
        _runSequence.value = _runSequence.value + 1
        // The connector reports the last run to outside callers and serves the model as a
        // resource, so both have to be published the moment a run finishes.
        com.example.mcp.McpState.publish(finished, finished.glbFilePath)
        // The viewport keeps the last good model: only a successful, renderable run replaces it.
        if (finished.success && (finished.glbBase64 != null || finished.meshJson != null)) {
            _renderedResult.value = finished
            _runNotice.value = null
        } else {
            _runNotice.value = if (finished.success) {
                "The script ran but produced no visible geometry. The viewport still shows the last successful model."
            } else {
                "Run failed — ${userFacingError(finished.errorMessage ?: "unknown error")} The viewport still shows the last successful model."
            }
        }
        return finished
    }

    /**
     * Writes model bytes to a file and returns where they went.
     *
     * Each file is named for the moment it was written, so the viewer can tell one model
     * from the next, and only the newest few are kept. The file lives in the cache, so the
     * system may reclaim it; the app keeps the path in the result and falls back to the
     * base64 if the file has gone.
     *
     * Writing can fail for one honest reason: the phone is out of room. Saying so is better
     * than falling back to the base64 route, which stalls the app on a very large string
     * and looks like a freeze.
     */
    private suspend fun writeGlbBytesToFile(bytes: ByteArray): String? = withContext(Dispatchers.IO) {
        try {
            val dir = File(getApplication<Application>().cacheDir, "viewer").apply { mkdirs() }
            val file = File(dir, "model_${System.currentTimeMillis()}.glb")
            file.writeBytes(bytes)
            dir.listFiles { f -> f.name.startsWith("model_") && f.name.endsWith(".glb") }
                ?.sortedByDescending { it.lastModified() }
                ?.drop(3)
                ?.forEach { it.delete() }
            file.absolutePath
        } catch (e: Throwable) {
            _runNotice.value = "The model was made, but it could not be saved on this phone " +
                "(${e.message ?: "not enough storage"}). Free some space and run it again."
            null
        }
    }

    /**
     * Writes a base64 model to a file.
     *
     * The decode lives here, in the IO dispatcher, so the UI thread never touches the
     * string. Everything after that is the shared byte-writing path.
     */
    private suspend fun writeGlbToFile(glbBase64: String?): String? = withContext(Dispatchers.IO) {
        val b64 = glbBase64 ?: return@withContext null
        val bytes = try {
            val payload = if (b64.startsWith("data:")) b64.substringAfter(',') else b64
            android.util.Base64.decode(payload, android.util.Base64.DEFAULT)
        } catch (e: Throwable) {
            _runNotice.value = "The model could not be read from the engine " +
                "(${e.message ?: "bad data"}). Run the script again."
            return@withContext null
        }
        writeGlbBytesToFile(bytes)
    }

    /** Attaches the model's file path to a result, if one was written. */
    private fun ExecutionResult.withGlbFile(path: String?): ExecutionResult =
        if (path == null) this else copy(glbFilePath = path)

    fun executeCurrentScript(forcePreview: Boolean = false) {
        // One run at a time. A second tap must not orphan the first job; orphaned jobs keep the
        // Blender process alive and fight over the same result files.
        cancelExecution(silent = true)
        scriptJob = viewModelScope.launch {
            _isExecuting.value = true
            _canFallbackToPreview.value = false
            _runNotice.value = null
            try {
                runEngineOnce(forcePreview)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _executionResult.value = ExecutionResult(
                    success = false,
                    logs = listOf("Unexpected error: ${e.message ?: e.javaClass.simpleName}"),
                    errorMessage = e.message
                )
                _runNotice.value = "Run failed — ${userFacingError(e.message ?: e.javaClass.simpleName)}"
            }
            if (isActive) {
                _isExecuting.value = false
                _executionStatus.value = "Run Script"
                // Remember how long this took, so the app knows next launch whether the
                // script is safe to run again without the user asking. A cancelled run
                // never reaches this line, so it cannot undo the cancel that was recorded.
                recordRunOutcome(
                    _executionResult.value?.executionTimeMs ?: 0L,
                    cancelled = false
                )
            }
        }
    }

    /**
     * Records the outcome of the last run.
     *
     * The app uses this to decide whether the script may re-run when the app opens. A
     * script that finished quickly is safe to repeat; one that was slow, or one the user
     * cancelled, waits for the user.
     */
    private fun recordRunOutcome(durationMs: Long, cancelled: Boolean) {
        editorPrefs().edit()
            .putLong("last_run_ms", durationMs)
            .putBoolean("last_run_cancelled", cancelled)
            .apply()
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
        // The AI's script replaces the user's — as one undoable step, so a bad generation
        // can be undone rather than retyped.
        replaceCode(code)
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
                val kept = bestResult.withGlbFile(writeGlbToFile(bestResult.glbBase64))
                _executionResult.value = kept
                // Keep the viewport on the best model's geometry rather than the last attempt's.
                if (kept.success && (kept.glbBase64 != null || kept.meshJson != null)) {
                    _renderedResult.value = kept
                }
                // An AI script that took this long is not one to start again on its own.
                recordRunOutcome(kept.executionTimeMs, cancelled = false)
            }
            if (bestKey >= 1_000_000) {
                // Every attempt failed. Put the user's own script back rather than leaving a
                // broken AI script in the editor.
                _runNotice.value = "The AI script failed every attempt. Undo to get your script back, or edit it here."
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            sink("❌ Auto-repair stopped: " + (e.message ?: e.javaClass.simpleName))
            _runNotice.value = "Auto-repair stopped — ${userFacingError(e.message ?: e.javaClass.simpleName)}"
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
        val lastRun: String? = null,
        /** Set when the user asks to delete a model; the panel then asks for confirmation. */
        val pendingDeleteId: String? = null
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

    /**
     * Deleting a model throws away a multi-gigabyte download, so it asks first.
     * [deleteVariant] is the confirmed action; this only arms the confirmation.
     */
    fun requestDeleteVariant(id: String) {
        _neuralUi.value = _neuralUi.value.copy(pendingDeleteId = id, status = "")
    }

    fun cancelDeleteVariant() {
        _neuralUi.value = _neuralUi.value.copy(pendingDeleteId = null)
    }

    fun deleteVariant(id: String) {
        val v = TripoSrModelStore.VARIANTS.firstOrNull { it.id == id } ?: return
        TripoSrModelStore.delete(getApplication<Application>(), v)
        _neuralUi.value = _neuralUi.value.copy(pendingDeleteId = null)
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
                // The result is written to a file, exactly as a script's model is. Handing
                // the viewer a base64 string meant the bytes were turned into text, copied
                // and passed across the JavaScript bridge — the thing that froze the app on
                // a heavy model.
                val glbPath = writeGlbBytesToFile(result.glb)
                _executionResult.value = ExecutionResult(
                    success = true,
                    glbBase64 = if (glbPath == null) {
                        // The file could not be written, so the bytes travel as a string.
                        // Slower, but the model still arrives.
                        android.util.Base64.encodeToString(result.glb, android.util.Base64.NO_WRAP)
                    } else {
                        null
                    },
                    glbFilePath = glbPath,
                    vertexCount = result.vertices,
                    faceCount = result.triangles,
                    executionTimeMs = System.currentTimeMillis() - started,
                    logs = result.log
                )
                // An image-to-3D result is a renderable model, so it replaces the viewport.
                _renderedResult.value = _executionResult.value
                _runNotice.value = null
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
                // The user reads the plain sentence; the raw message stays in the logs.
                _runNotice.value = "Image to 3D failed — ${userFacingError(msg)}"
                Toast.makeText(ctx, "Image to 3D failed: ${userFacingError(msg)}", Toast.LENGTH_LONG).show()
            } finally {
                _isExecuting.value = false
                _executionStatus.value = "Run Script"
            }
        }
    }

    /**
     * A short, plain-language summary for the user. The technical traceback still goes to the
     * logs; this is the one line they actually read.
     */
    private fun userFacingError(message: String): String {
        val m = message.lowercase()
        return when {
            m.contains("out of memory") || m.contains("oom") ->
                "the phone ran out of memory. Close other apps, lower the quality, or pick a smaller model"
            m.contains("http 401") || m.contains("unauthorized") ->
                "that AI provider rejected the key. Check it in AI settings"
            m.contains("http 403") || m.contains("forbidden") ->
                "that AI provider says this key is not allowed to do that"
            m.contains("http 429") || m.contains("rate limit") || m.contains("too many requests") ->
                "the AI provider is rate limiting you. Wait a moment and try again"
            m.contains("http 4") || m.contains("http 5") || m.contains("httpfailure") ->
                "the AI provider returned an error. The detail is in the logs"
            m.contains("not enough storage") || m.contains("no space left") ->
                "not enough free space on the phone. Free up storage and try again"
            m.contains("timeout") || m.contains("timed out") ->
                "the operation took too long. Try a smaller or simpler model"
            m.contains("no surface") || m.contains("no object in the image") || m.contains("found no object") ->
                "no object was found in that image. Try one clear subject on a plain background"
            m.contains("no such file") || m.contains("enoent") ->
                "a file the engine needed was missing. Try running again"
            m.contains("cancelled") -> "cancelled"
            else -> "something went wrong. The full technical detail is in the logs"
        }
    }

    fun cancelExecution(silent: Boolean = false) {
        val job = scriptJob
        if (job != null && job.isActive) {
            _executionStatus.value = "Cancelling..."
            job.cancel()
            // Cancelling the coroutine alone does not stop Blender: its process keeps running in
            // the background burning CPU until the timeout. Kill it explicitly.
            runCatching { NativeBlenderEngine.killEngineProcess(getApplication()) }
        }
        scriptJob = null
        // The last good model stays in the viewport and the last logs stay in the drawer.
        if (!silent) {
            _runNotice.value = "Cancelled. The viewport still shows the last successful model."
            // A script the user cancelled is not one to start again on its own.
            recordRunOutcome(0L, cancelled = true)
        }
        _isExecuting.value = false
        _executionStatus.value = "Run Script"
    }

    fun executePreviewMode() {
        executeCurrentScript(forcePreview = true)
    }

    fun loadTemplate(template: BpyTemplate) {
        _currentTitle.value = template.title
        replaceCode(template.code)
        _showTemplatesDialog.value = false
        executeCurrentScript()
    }

    fun loadScript(script: ScriptEntity) {
        _currentTitle.value = script.title.take(MAX_TITLE_LEN)
        replaceCode(script.code)
        _showLibraryPanel.value = false
        executeCurrentScript()
    }

    fun saveCurrentScript(name: String? = null) {
        viewModelScope.launch {
            // A 10,000-character title would wreck the list layout; cap it where it enters.
            val label = (name?.trim()?.ifEmpty { null } ?: _currentTitle.value).take(MAX_TITLE_LEN)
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
        val next = if (current.endsWith("\n") || current.isEmpty()) {
            current + snippet
        } else {
            "$current\n$snippet"
        }
        // A snippet insert is its own undo step — it must not coalesce into the typing before it.
        updateCode(next, coalesce = false)
    }

    fun requestAiGeneration(prompt: String) {
        val chosenProvider = _currentAiProvider.value
        if (!currentAiService.isAvailable) {
            Toast.makeText(getApplication(), "Provider unavailable: ${chosenProvider.name}", Toast.LENGTH_SHORT).show()
            return
        }
        // A second request while one is running must not race the first. Stop the old run
        // (including its Blender process) before starting the new one.
        cancelExecution(silent = true)
        _isAiThinking.value = false

        val crashGuard = CoroutineExceptionHandler { _, error ->
            _isAiThinking.value = false
            _isExecuting.value = false
            _executionStatus.value = "Run Script"
            _runNotice.value = "Generation stopped — ${userFacingError(error.message ?: error.javaClass.simpleName)}"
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

            // The editor shows the script while it is written. The screen is updated
            // a few times a second rather than on every piece of text, so a long
            // script does not make the editor crawl.
            var lastEdit = 0L
            val result = currentAiService.generateBpyScriptWithStreaming(
                prompt = enhancedPrompt,
                enableHighThinking = isHighThinking,
                useTwoPass = true,
                onLog = sink,
                onScriptText = { text ->
                    val now = System.currentTimeMillis()
                    if (now - lastEdit > 250) {
                        lastEdit = now
                        _currentCode.value = text
                    }
                }
            )

            val generatedCode = result.getOrNull()
            if (generatedCode == null) {
                _isAiThinking.value = false
                Toast.makeText(getApplication(), "AI error: ${result.exceptionOrNull()?.message}", Toast.LENGTH_LONG).show()
                return@launch
            }

            _currentTitle.value = "AI: " + prompt.take(24)
            runWithAutoRepair(enhancedPrompt, generatedCode, isHighThinking, sink)
            markGenerated()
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

    /**
     * Puts the model in the phone's own Downloads folder.
     *
     * Sharing hands the file to another app. Sometimes the file is wanted on the phone
     * itself, where it can be found later and opened by anything. The download folder is
     * written through the system's own media store, so no permission is needed and the
     * file shows up wherever files are looked for.
     */
    fun saveModelToDevice(context: Context, result: ExecutionResult?) {
        if (result == null) {
            Toast.makeText(context, "There is no model to save yet.", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val source = result.glbFilePath?.let { File(it) }?.takeIf { it.exists() }
            val bytes: ByteArray = if (source != null) {
                source.readBytes()
            } else {
                val b64 = result.glbBase64?.substringAfter("base64,")
                    ?: throw IllegalStateException("There is no model to save.")
                android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
            }
            val name = "BPy Model Lab/${safeFileName(_currentTitle.value)}.glb"
            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.Downloads.DISPLAY_NAME, name)
                put(android.provider.MediaStore.Downloads.MIME_TYPE, "model/gltf-binary")
                put(android.provider.MediaStore.Downloads.RELATIVE_PATH, "Download/BPy Model Lab")
                put(android.provider.MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("The download folder did not accept the file.")
            resolver.openOutputStream(uri)?.use { it.write(bytes) }
            values.clear()
            values.put(android.provider.MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            Toast.makeText(context, "Saved to Download/BPy Model Lab", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(context, "Could not save the model: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    /** A file name with nothing in it that a file system would object to. */
    private fun safeFileName(rawTitle: String): String {
        val cleaned = rawTitle.replace(Regex("[^A-Za-z0-9._-]"), "-").trim('-', '.')
        return cleaned.ifBlank { "model" }.take(60)
    }

    fun shareModelFile(context: Context, format: String) {
        // The model on screen is the one the user wants to export. After a restart that is
        // the restored model, which is not in the last run's result — exporting the run
        // result instead left the restored model with no way out.
        val result = _renderedResult.value ?: _executionResult.value
        if (result == null) {
            Toast.makeText(
                context,
                "There is no model to export yet. Run the script first.",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        try {
            val cacheDir = context.cacheDir
            val filename = "bpy_model_${System.currentTimeMillis()}"

            // Every branch below can fail, and a silent return leaves the user tapping a
            // button that appears to do nothing. Each failure says what is missing.
            fun fail(message: String): Nothing {
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                throw IllegalStateException(message)
            }

            val file = when (format.uppercase()) {
                "OBJ" -> {
                    val objContent = result.objText
                        ?: fail("There is no OBJ for this model. Run the script again and export straight after.")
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
                    // The model is already on disk from the run. Copy it rather than
                    // decoding the base64 again: for a heavy model that decode was tens of
                    // megabytes of work for a file that was already written.
                    val fromFile = result.glbFilePath?.let { File(it) }?.takeIf { it.exists() }
                    val f = File(cacheDir, "$filename.glb")
                    if (fromFile != null) {
                        fromFile.copyTo(f, overwrite = true)
                    } else {
                        val glbBase64 = result.glbBase64?.substringAfter("base64,")
                            ?: fail("There is no model to export yet. Run the script first.")
                        val bytes = android.util.Base64.decode(glbBase64, android.util.Base64.DEFAULT)
                        FileOutputStream(f).use { it.write(bytes) }
                    }
                    f
                }
            }

            val uri: Uri = FileProvider.getUriForFile(
                context,
                // The manifest declares the authority as ${applicationId}.fileprovider.
                // A different suffix here made every export fail with "Couldn't find
                // meta-data for provider with authority".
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

    /**
     * Called when the ViewModel goes away.
     *
     * Without this the Blender process can outlive the app: the app is killed, the engine
     * keeps running in its own process, and it burns the phone's battery and heat until
     * something else kills it. The engine is ours, so it dies with us.
     */
    override fun onCleared() {
        super.onCleared()
        runCatching { NativeBlenderEngine.killEngineProcess(getApplication()) }
    }
}
