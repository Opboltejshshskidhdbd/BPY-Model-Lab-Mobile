package com.example.ui.screens

import android.content.res.Configuration
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.fadeIn
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import com.example.ui.theme.AtelierMotion
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.RotateRight
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.flow.StateFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.AiProvider
import androidx.compose.ui.res.painterResource
import com.example.R
import com.example.engine.BpyTemplate
import com.example.ui.BpyViewModel
import com.example.ui.MAX_TITLE_LEN
import com.example.ui.ViewMode
import com.example.ui.theme.*
import com.example.ui.theme.InkOnPigment
import com.example.ui.viewer.Model3DViewer

// ---------------------------------------------------------------------
//  Python / bpy syntax highlighting
//  A single-pass scanner: one text style per token kind, mapped to the
//  palette so the editor reads in the atelier's own colours.
// ---------------------------------------------------------------------

/** Python keywords and the BPY helper library's control vocabulary. */
private val PYTHON_KEYWORDS = setOf(
    "and", "as", "assert", "async", "await", "break", "class", "continue",
    "def", "del", "elif", "else", "except", "finally", "for", "from",
    "global", "if", "import", "in", "is", "lambda", "nonlocal", "not",
    "or", "pass", "raise", "return", "try", "while", "with", "yield",
    "False", "None", "True"
)

/** Names that carry meaning in bpy scripts but are not keywords. */
private val PYTHON_BUILTINS = setOf(
    "print", "len", "range", "int", "float", "str", "list", "dict",
    "set", "tuple", "abs", "min", "max", "round", "sorted", "sum",
    "enumerate", "zip", "map", "filter", "isinstance", "type",
    "Vector", "Euler", "Quaternion", "Matrix", "random"
)

/**
 * The same words, bucketed by their first letter.
 *
 * Looking a word up by its first letter turns the comparison from thirty-five checks
 * into one or two, and lets the highlighter match in place without cutting a substring
 * out of the script for every identifier it meets.
 */
private val KEYWORDS_BY_FIRST = PYTHON_KEYWORDS.groupBy { it[0] }.mapValues { it.value.toTypedArray() }
private val BUILTINS_BY_FIRST = PYTHON_BUILTINS.groupBy { it[0] }.mapValues { it.value.toTypedArray() }

private val KEYWORD_STYLE = SpanStyle(color = BlenderOrange, fontWeight = FontWeight.Medium)
private val BUILTIN_STYLE = SpanStyle(color = ElectricIndigo)
private val STRING_STYLE = SpanStyle(color = SignalCyan)
private val COMMENT_STYLE = SpanStyle(color = TextMuted, fontStyle = FontStyle.Italic)
private val NUMBER_STYLE = SpanStyle(color = SuccessGreen)
private val IDENTIFIER_STYLE = SpanStyle(color = TextPrimary)

/**
 * Colours a Python script for the editor. Deliberately simple — no regex
 * state machine, no bracket balancing — so it stays fast on a phone for a
 * 2,000-line script, and so a token can never be styled twice.
 *
 * Colour is not the only code here: comments are also italic, so a reader
 * who cannot distinguish green from cyan still sees structure.
 */
private fun highlightPython(code: String): AnnotatedString {
    val builder = AnnotatedString.Builder()
    builder.append(code)
    val length = code.length

    var index = 0
    while (index < length) {
        val c = code[index]

        // ---- comments run to end of line --------------------------------
        if (c == '#') {
            val end = code.indexOf('\n', index).let { if (it == -1) length else it }
            builder.addStyle(COMMENT_STYLE, index, end)
            index = end
            continue
        }

        // ---- strings: quote, triple-quote, prefix, then consume ----------
        if (c == '"' || c == '\'' || c == 'f' || c == 'r' || c == 'F' || c == 'R') {
            // Find an opening quote, allowing a one-character string prefix.
            var quoteStart = index
            var quoteChar = c
            if (c != '"' && c != '\'') {
                val next = code.getOrNull(index + 1)
                if (next == '"' || next == '\'') {
                    quoteChar = next
                    quoteStart = index + 1
                } else {
                    index++
                    continue
                }
            }
            // Triple-quoted strings swallow newlines; plain strings do not.
            val triple = code.getOrNull(quoteStart + 1) == quoteChar && code.getOrNull(quoteStart + 2) == quoteChar
            val searchFrom = if (triple) quoteStart + 3 else quoteStart + 1
            val end = when (triple) {
                true -> code.indexOf("$quoteChar$quoteChar$quoteChar", searchFrom)
                false -> {
                    // A plain string ends at the matching quote or the end of the line.
                    var i = searchFrom
                    var result = -1
                    while (i < length) {
                        if (code[i] == '\n') break
                        if (code[i] == quoteChar && code[i - 1] != '\\') { result = i + 1; break }
                        i++
                    }
                    result
                }
            }
            val stringEnd = if (end == -1) length else if (triple) end + 3 else end
            builder.addStyle(STRING_STYLE, index, stringEnd.coerceAtMost(length))
            index = stringEnd.coerceAtMost(length)
            continue
        }

        // ---- numbers -----------------------------------------------------
        if (c.isDigit()) {
            var end = index
            while (end < length && (code[end].isDigit() || code[end] == '.' ||
                        code[end] == '_' || code[end].lowercaseChar() == 'e' ||
                        code[end] == 'x' || code[end] == 'b' || code[end] == 'o' ||
                        (code[end] in "0123456789abcdefABCDEF" && end > index + 1 && (code[index + 1] == 'x')))) {
                end++
            }
            builder.addStyle(NUMBER_STYLE, index, end)
            index = end
            continue
        }

        // ---- identifiers: keywords, builtins, everything else ------------
        if (c.isLetter() || c == '_') {
            var end = index
            while (end < length && (code[end].isLetterOrDigit() || code[end] == '_')) end++
            // The word is matched in place rather than cut out of the string. A long script
            // holds thousands of identifiers, and allocating a substring for every one of
            // them on every keystroke was most of the cost of typing.
            val style = when {
                matchesKeyword(code, index, end, KEYWORDS_BY_FIRST) -> KEYWORD_STYLE
                // dotted access (bpy.data.meshes) or a call site reads as a builtin
                matchesKeyword(code, index, end, BUILTINS_BY_FIRST) -> BUILTIN_STYLE
                else -> null
            }
            if (style != null) builder.addStyle(style, index, end)
            index = end
            continue
        }

        index++
    }
    return builder.toAnnotatedString()
}

/**
 * What the text field actually laid out.
 *
 * The gutter is drawn from this: the line offsets say where each visual line begins, and
 * the layout gives the exact baseline of each one. The numbers are therefore aligned by
 * construction rather than by an estimate that can be wrong.
 */
private class EditorLayout(
    val result: androidx.compose.ui.text.TextLayoutResult,
    val offsets: IntArray
)

/**
 * The character offsets of every newline in [code].
 *
 * Cached against the code, so the gutter can ask "which logical line is this visual
 * line?" without walking the script again on every frame.
 */
private fun newlinePositionsOf(code: String): IntArray {
    val out = ArrayList<Int>()
    code.forEachIndexed { index, ch -> if (ch == '\n') out.add(index) }
    return out.toIntArray()
}

/**
 * The logical line number for a character offset: the number of newlines before it,
 * plus one.
 *
 * A binary search, because a long script has thousands of newlines and the gutter asks
 * this once per visible line.
 */
private fun logicalLineAt(offset: Int, newlines: IntArray): Int {
    var lo = 0
    var hi = newlines.size
    while (lo < hi) {
        val mid = (lo + hi) / 2
        if (newlines[mid] < offset) lo = mid + 1 else hi = mid
    }
    return lo + 1
}

/**
 * Whether the word between [start] and [end] is one of [words].
 *
 * The word is compared in place. Cutting it out of the source string first would
 * allocate once per identifier, and a long script has thousands of them.
 *
 * The candidates are bucketed by their first letter, so an ordinary name is compared
 * against one or two words rather than against all thirty-five.
 */
private fun matchesKeyword(
    code: String,
    start: Int,
    end: Int,
    words: Map<Char, Array<String>>
): Boolean {
    val len = end - start
    if (len == 0) return false
    val candidates = words[code[start]] ?: return false
    for (word in candidates) {
        if (word.length == len && code.regionMatches(start, word, 0, len)) return true
    }
    return false
}

/**
 * The largest script the editor will open from a file.
 *
 * A phone can hold a larger file, but nobody is editing a million characters of Python on
 * a six-inch screen, and the editor lays the whole script out at once. Refusing early and
 * saying why is kinder than freezing.
 */
private const val MAX_SCRIPT_CHARS = 400_000

/** An API key is a few dozen characters. Anything longer is a paste mistake. */
private const val MAX_KEY_CHARS = 512

/** A model name is a name. */
private const val MAX_MODEL_NAME_CHARS = 128

/** A base URL is a URL. */
private const val MAX_URL_CHARS = 512

// The editor's snippet lists are fixed data, not state. They used to be rebuilt on
// every recomposition of the editor.
private val HELPER_SNIPPETS = listOf(
    "cube" to "cube(\"Name\", (0, 0, 1), (1, 1, 1), MAT)",
    "cylinder" to "cylinder(\"Name\", (0, 0, 1), radius=0.4, depth=1.4, mat=MAT)",
    "cone" to "cone(\"Name\", (0, 0, 1), radius1=0.8, radius2=0.2, depth=1.0, mat=MAT)",
    "sphere" to "uv_sphere(\"Name\", (0, 0, 1), radius=0.5, mat=MAT)",
    "torus" to "torus(\"Name\", (0, 0, 1), major_radius=1.2, minor_radius=0.25, mat=MAT)",
    "beam" to "beam(\"Name\", (0, 0, 0), (0, 0, 1), width=0.1, mat=MAT)",
    "limb" to "limb(\"Name\", (0, 0, 0), (0, 0, 1), r1=0.1, r2=0.04, mat=MAT)",
    "loft" to "loft(\"Body\", [section((0, y, 0.7), w, h, axis=\"Y\", power=3) for y, w, h in stations], MAT)",
    "sweep" to "sweep(\"Arm\", [shoulder, elbow, hand], [0.07, 0.05, 0.035], MAT)",
    "prism" to "prism(\"Plate\", [(0, 0), (1, 0), (0.5, 1)], depth=0.05, mat=MAT)",
    "ring" to "ring(\"Hoop\", (0, 0, 1), radius=1.0, mat=MAT)",
    "profile" to "parametric_profile([(0, 0.2), (0.5, 0.4), (1, 0.15)], segments=24, mat=MAT)",
    "make_mat" to "MAT = make_mat(\"Steel\", (0.6, 0.62, 0.68), metallic=0.9, roughness=0.35)",
    "make_pbr" to "MAT = make_pbr(\"Carbon\", \"carbon\", (0.1, 0.1, 0.12), (0.05, 0.05, 0.06), metallic=0.8, roughness=0.2)",
    "mirror_x" to "other_side = mirror_x(part, \"PartLeft\")"
)

private val RAW_BPY_SNIPPETS = listOf(
    "bpy.ops." to "bpy.ops.",
    "from_pydata" to "mesh = bpy.data.meshes.new(\"Mesh\")\nmesh.from_pydata(vertices, [], faces)",
    "material" to "mat = bpy.data.materials.new(\"Name\")\nmat.diffuse_color = (0.8, 0.2, 0.1, 1.0)",
    "export" to "bpy.ops.export_scene.gltf(filepath=\"/sdcard/model.glb\")"
)

private val PYTHON_SNIPPETS = listOf(
    "for i in range" to "for i in range(8):\n    ",
    "if / else" to "if condition:\n    ",
    "def" to "def name():\n    ",
    "math.cos" to "math.cos()",
    "math.sin" to "math.sin()",
    "TAB" to "    ",
    "(" to "(",
    ")" to ")",
    "=" to " = ",
    ":" to ":\n    "
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BpyModelLabScreen(
    viewModel: BpyViewModel,
    modifier: Modifier = Modifier
) {
    // The context is needed for opening a file, for sharing a model and for telling the
    // person what went wrong. It was being used here without ever being asked for.
    val context = LocalContext.current

    // The auto-run is a run that was asked for while the window was not on screen yet.
    // It begins on the first resume, when a foreground service will actually be allowed
    // to start. Starting it in the view model's init would have been refused, and that
    // refusal took the application down.
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                viewModel.runPendingAutoRun()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val currentTitle by viewModel.currentTitle.collectAsState()
    // currentCode is deliberately NOT read here. It changes on every keystroke, and a read
    // at this level would invalidate the whole screen — viewport WebView included — on
    // every character. The editor subtree collects it for itself instead.
    val viewMode by viewModel.viewMode.collectAsState()
    val isExecuting by viewModel.isExecuting.collectAsState()
    val executionResult by viewModel.executionResult.collectAsState()
    // The provider the settings screen opens on. The API settings live at the screen level,
    // so the provider they start from has to be readable there too.
    val currentProvider by viewModel.currentAiProvider.collectAsState()
    val renderedResult by viewModel.renderedResult.collectAsState()
    val runNotice by viewModel.runNotice.collectAsState()
    val runSequence by viewModel.runSequence.collectAsState()
    val canUndo by viewModel.canUndo.collectAsState()
    val canRedo by viewModel.canRedo.collectAsState()
    val viewportWeight by viewModel.viewportWeight.collectAsState()

    // 3D Viewport Controls State
    val isWireframe by viewModel.isWireframe.collectAsState()
    val autoRotate by viewModel.autoRotate.collectAsState()
    val showGrid by viewModel.showGrid.collectAsState()
    val showRefDummy by viewModel.showRefDummy.collectAsState()
    val cameraPreset by viewModel.cameraPreset.collectAsState()

    // Panels State
    val showAiSheet by viewModel.showAiSheet.collectAsState()
    val showNeuralPanel by viewModel.showNeuralPanel.collectAsState()
    val showTemplatesDialog by viewModel.showTemplatesDialog.collectAsState()
    val showLogsDrawer by viewModel.showLogsDrawer.collectAsState()
    val showExportDialog by viewModel.showExportDialog.collectAsState()
    val showRobloxPanel by viewModel.showRobloxPanel.collectAsState()
    val showLibraryPanel by viewModel.showLibraryPanel.collectAsState()
    val showPhotoSurface by viewModel.showPhotoSurface.collectAsState()
    val showApiSettings by viewModel.showApiSettings.collectAsState()
    val showMcpConnector by viewModel.showMcpConnector.collectAsState()

    // Open a script from the phone's files, instead of pasting a thousand lines through
    // a keyboard. The picker takes any text file; a .py file is what it is usually for.
    val openScriptFile = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        val chosen = uri ?: return@rememberLauncherForActivityResult
        val text = runCatching {
            context.contentResolver.openInputStream(chosen)?.bufferedReader()?.use { it.readText() }
        }.getOrNull()
        when {
            text == null -> Toast.makeText(
                context,
                "That file could not be read. A .py file saved as plain text works best.",
                Toast.LENGTH_LONG
            ).show()
            // An empty file is a legitimate thing to open; a very large one is not a script
            // anyone is going to edit on a phone.
            text.length > MAX_SCRIPT_CHARS -> Toast.makeText(
                context,
                "That file is ${text.length / 1000} thousand characters — too large to edit on a phone. Open a smaller script.",
                Toast.LENGTH_LONG
            ).show()
            else -> viewModel.openScriptFile(text, chosen.lastPathSegment ?: "script.py")
        }
    }
    val isNativeAvailable = viewModel.isNativeAvailable
    val executionStatus by viewModel.executionStatus.collectAsState()
    val canFallbackToPreview by viewModel.canFallbackToPreview.collectAsState()

    Scaffold(
        modifier = modifier.fillMaxSize().background(ObsidianGround),
        containerColor = ObsidianGround,
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { viewModel.setShowLibraryPanel(true) }
                    ) {
                        Box(
                            modifier = Modifier.size(28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            // The Atelier B: the same mark as the launcher icon, on a tile of
                            // the room so the extrusion still reads against the top bar.
                            // The tint is left unset, because Icon paints a vector in the
                            // local content colour by default — which turned the whole
                            // four-colour mark into one white blob.
                            Icon(
                                painter = painterResource(id = R.drawable.ic_app_mark),
                                contentDescription = "BPy Model Lab",
                                tint = Color.Unspecified,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "BPy Model Lab",
                                    color = TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = SpaceGroteskFontFamily
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Surface(
                                    color = if (isNativeAvailable) SignalCyan.copy(alpha = 0.2f) else BlenderOrange.copy(alpha = 0.2f),
                                    shape = RoundedCornerShape(4.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, if (isNativeAvailable) SignalCyan else BlenderOrange)
                                ) {
                                    Text(
                                        text = if (isNativeAvailable) "REAL 5.3" else "PREVIEW",
                                        color = if (isNativeAvailable) SignalCyan else BlenderOrange,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = RobotoMonoFontFamily,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = currentTitle,
                                color = TextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    // View Mode Switcher
                    IconButton(
                        onClick = {
                            viewModel.setViewMode(
                                when (viewMode) {
                                    ViewMode.SPLIT -> ViewMode.CODE_ONLY
                                    ViewMode.CODE_ONLY -> ViewMode.VIEWER_ONLY
                                    ViewMode.VIEWER_ONLY -> ViewMode.SPLIT
                                }
                            )
                        },
                        modifier = Modifier.testTag("view_mode_toggle")
                    ) {
                        Icon(
                            imageVector = when (viewMode) {
                                ViewMode.SPLIT -> Icons.Default.ViewAgenda
                                ViewMode.CODE_ONLY -> Icons.Default.Code
                                ViewMode.VIEWER_ONLY -> Icons.Default.ViewInAr
                            },
                            contentDescription = "Switch View Mode",
                            tint = SignalCyan
                        )
                    }

                    // AI Assistant Trigger
                    IconButton(
                        onClick = { viewModel.setShowAiSheet(true) },
                        modifier = Modifier.testTag("ai_assistant_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = "AI Script Assistant",
                            tint = BlenderOrange
                        )
                    }

                    // Templates & Library Menu
                    IconButton(
                        onClick = { viewModel.setShowLibraryPanel(true) },
                        modifier = Modifier.testTag("templates_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Layers,
                            contentDescription = "Templates and library",
                            tint = TextPrimary
                        )
                    }

                    // Export Menu
                    IconButton(
                        onClick = { viewModel.setShowExportDialog(true) },
                        modifier = Modifier.testTag("export_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.FileDownload,
                            contentDescription = "Export 3D Model",
                            tint = TextPrimary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = PanelCharcoal,
                    titleContentColor = TextPrimary
                )
            )
        },
        floatingActionButton = {
            // The primary action changes identity when a run starts: Run becomes Cancel, and
            // the label becomes the live status. A fade-through says "this is the same
            // control, now doing something else"; a hard cut looks like two buttons.
            AnimatedContent(
                targetState = isExecuting,
                transitionSpec = {
                    fadeIn(tween(AtelierMotion.FEEDBACK_MS)) togetherWith
                        fadeOut(tween(AtelierMotion.EXIT_MS))
                },
                label = "run action"
            ) { running ->
                if (running) {
                    ExtendedFloatingActionButton(
                        onClick = { viewModel.cancelExecution() },
                        containerColor = ErrorRed,
                        contentColor = InkOnPigment,
                        icon = {
                            Icon(Icons.Default.Stop, contentDescription = "Cancel")
                        },
                        text = {
                            Text(
                                executionStatus,
                                fontWeight = FontWeight.Bold,
                                fontFamily = SpaceGroteskFontFamily
                            )
                        },
                        modifier = Modifier
                            .padding(bottom = 8.dp)
                            .testTag("cancel_script_button")
                    )
                } else {
                    ExtendedFloatingActionButton(
                        onClick = { viewModel.executeCurrentScript() },
                        containerColor = BlenderOrange,
                        contentColor = InkOnPigment,
                        icon = {
                            Icon(Icons.Default.PlayArrow, contentDescription = "Run Script")
                        },
                        text = {
                            Text(
                                "Run Script",
                                fontWeight = FontWeight.Bold,
                                fontFamily = SpaceGroteskFontFamily
                            )
                        },
                        modifier = Modifier
                            .padding(bottom = 8.dp)
                            .testTag("run_script_button")
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(ObsidianGround)
                // When the code editor takes the keyboard, the split shrinks rather than
                // letting the keyboard cover the field being typed into.
                .imePadding()
        ) {
            when (viewMode) {
                ViewMode.SPLIT -> {
                    // The split is draggable: a user debugging a long script wants the editor
                    // large, a user admiring a model wants the viewport large. A fixed guess
                    // serves neither well.
                    // The split is measured against the body height, not the divider's own
                    // height, and it follows the finger while dragging rather than snapping
                    // only at the end.
                    var bodyHeightPx by remember { mutableStateOf(0) }
                    var dragStartWeight by remember { mutableStateOf(0f) }
                    var liveWeight by remember { mutableStateOf(0f) }
                    // The drag distance so far, in pixels. `dragAmount` is the movement since
                    // the previous event, not since the drag began, so it has to be
                    // accumulated. Without this the divider snapped back to the start
                    // position on every frame and fought the finger.
                    var dragTotalPx by remember { mutableStateOf(0f) }
                    var draggingSplit by remember { mutableStateOf(false) }
                    val effectiveWeight =
                        if (draggingSplit) liveWeight.coerceIn(0.2f, 0.8f) else viewportWeight

                    // Landscape is a different shape, not a shorter one.
                    //
                    // The split runs vertically in portrait: the viewport above, the editor
                    // below. Turning the phone gives a body that is short and wide, so a
                    // vertical split leaves both halves about a hundred and eighty pixels
                    // tall — the editor's toolbar alone nearly fills it. In landscape the
                    // split runs the other way: the viewport on the left, the editor on the
                    // right, each with the full height of the screen.
                    //
                    // The structure is chosen from the window's own shape, not from a guess
                    // about the device, so a tablet in split-screen gets it too.
                    val configuration = LocalConfiguration.current
                    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

                    if (isLandscape) {
                        // ---- landscape: side by side --------------------------------
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .onSizeChanged { bodyHeightPx = it.height }
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .weight(effectiveWeight)
                                    .border(1.dp, HairlineUmber)
                            ) {
                                Model3DViewer(
                                    meshJson = renderedResult?.meshJson,
                                    glbBase64 = renderedResult?.glbBase64?.takeIf {
                                        renderedResult?.glbFilePath == null
                                    },
                                    glbUrl = renderedResult?.glbFilePath?.let { "file://$it" },
                                    isWireframe = isWireframe,
                                    autoRotate = autoRotate,
                                    showGrid = showGrid,
                                    showReferenceDummy = showRefDummy,
                                    cameraPreset = cameraPreset,
                                    holder = viewModel.viewerHolder,
                                    modifier = Modifier.fillMaxSize()
                                )
                                ViewportControlsOverlay(
                                    isWireframe = isWireframe,
                                    autoRotate = autoRotate,
                                    showGrid = showGrid,
                                    showRefDummy = showRefDummy,
                                    activePreset = cameraPreset,
                                    onToggleWireframe = { viewModel.toggleWireframe() },
                                    onToggleAutoRotate = { viewModel.toggleAutoRotate() },
                                    onToggleGrid = { viewModel.toggleGrid() },
                                    onToggleRefDummy = { viewModel.toggleRefDummy() },
                                    onSelectPreset = { viewModel.setCameraPreset(it) },
                                    onShowLogs = { viewModel.setShowLogsDrawer(true) },
                                    result = executionResult,
                                    runSequence = runSequence,
                                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
                                )
                            }

                            // The divider is vertical now, so it is dragged sideways. The
                            // strip is 32 dp wide for the same reason the portrait one is
                            // 32 dp tall: a 48 dp strip would eat the width the user is
                            // trying to divide.
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .width(32.dp)
                                    .background(PanelCharcoal)
                                    .pointerInput(bodyHeightPx) {
                                        detectDragGestures(
                                            onDragStart = {
                                                draggingSplit = true
                                                dragStartWeight = viewportWeight
                                                liveWeight = viewportWeight
                                                dragTotalPx = 0f
                                            },
                                            onDrag = { change, dragAmount ->
                                                change.consume()
                                                val bodyWidth = size.width.toFloat()
                                                if (bodyWidth > 0) {
                                                    dragTotalPx += dragAmount.x
                                                    liveWeight = (dragStartWeight +
                                                        dragTotalPx / bodyWidth).coerceIn(0.2f, 0.8f)
                                                }
                                            },
                                            onDragEnd = {
                                                draggingSplit = false
                                                viewModel.setViewportWeight(liveWeight)
                                            },
                                            onDragCancel = { draggingSplit = false }
                                        )
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                val gripScale by animateFloatAsState(
                                    targetValue = if (draggingSplit) 1.35f else 1f,
                                    animationSpec = tween(AtelierMotion.TOUCH_MS),
                                    label = "grip landscape"
                                )
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height(36.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(if (draggingSplit) BlenderOrange else HairlineUmber)
                                        .graphicsLayer {
                                            scaleX = gripScale
                                            scaleY = gripScale
                                        }
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .weight(1f - effectiveWeight)
                            ) {
                                ScriptEditorSection(
                                    codeFlow = viewModel.currentCode,
                                    onCodeChange = { viewModel.updateCode(it) },
                                    onOpenFile = { openScriptFile.launch(arrayOf("text/*", "application/x-python", "*/*")) },
                                    onInsertSnippet = { viewModel.insertSnippet(it) },
                                    canUndo = canUndo,
                                    canRedo = canRedo,
                                    onUndo = { viewModel.undo() },
                                    onRedo = { viewModel.redo() },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .onSizeChanged { bodyHeightPx = it.height }
                    ) {
                        // 3D Viewport (Top)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(effectiveWeight)
                                .border(1.dp, HairlineUmber)
                        ) {
                            Model3DViewer(
                                meshJson = renderedResult?.meshJson,
                                // The model comes from a file when it can. The base64 is only
                                // the fallback for a model written before this change.
                                glbBase64 = renderedResult?.glbBase64?.takeIf {
                                    renderedResult?.glbFilePath == null
                                },
                                glbUrl = renderedResult?.glbFilePath?.let { "file://$it" },
                                isWireframe = isWireframe,
                                autoRotate = autoRotate,
                                showGrid = showGrid,
                                showReferenceDummy = showRefDummy,
                                cameraPreset = cameraPreset,
                                // The holder is held by the ViewModel, so a rotation keeps the
                                // renderer and the model instead of starting over.
                                holder = viewModel.viewerHolder,
                                modifier = Modifier.fillMaxSize()
                            )
                            ViewportControlsOverlay(
                                isWireframe = isWireframe,
                                autoRotate = autoRotate,
                                showGrid = showGrid,
                                showRefDummy = showRefDummy,
                                activePreset = cameraPreset,
                                onToggleWireframe = { viewModel.toggleWireframe() },
                                onToggleAutoRotate = { viewModel.toggleAutoRotate() },
                                onToggleGrid = { viewModel.toggleGrid() },
                                onToggleRefDummy = { viewModel.toggleRefDummy() },
                                onSelectPreset = { viewModel.setCameraPreset(it) },
                                onShowLogs = { viewModel.setShowLogsDrawer(true) },
                                result = executionResult,
                                runSequence = runSequence,
                                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
                            )
                        }

                        // ---- the draggable divider --------------------------------
                        // The strip is 32 dp tall, not the 48 dp a button would want. A
                        // divider is a drag handle rather than a button, and a 48 dp strip
                        // across a 360 dp phone would take an eighth of the screen away
                        // from the two halves the user is trying to size. The visible grip
                        // inside it is 3 dp; the strip is what the finger aims at.
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(32.dp)
                                .background(PanelCharcoal)
                                .pointerInput(bodyHeightPx) {
                                    detectDragGestures(
                                        onDragStart = {
                                            draggingSplit = true
                                            dragStartWeight = viewportWeight
                                            liveWeight = viewportWeight
                                            dragTotalPx = 0f
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            if (bodyHeightPx > 0) {
                                                dragTotalPx += dragAmount.y
                                                liveWeight = (dragStartWeight +
                                                    dragTotalPx / bodyHeightPx).coerceIn(0.2f, 0.8f)
                                            }
                                        },
                                        onDragEnd = {
                                            draggingSplit = false
                                            viewModel.setViewportWeight(liveWeight)
                                        },
                                        onDragCancel = {
                                            draggingSplit = false
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            // A visible grip, so the divider reads as draggable. While it is
                            // held it grows a little and turns ember: the boundary between
                            // viewport and editor should read as something the user has in
                            // their hand.
                            val gripScale by animateFloatAsState(
                                targetValue = if (draggingSplit) 1.35f else 1f,
                                animationSpec = tween(AtelierMotion.TOUCH_MS),
                                label = "grip"
                            )
                            Box(
                                modifier = Modifier
                                    .width(36.dp)
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(if (draggingSplit) BlenderOrange else HairlineUmber)
                                    .graphicsLayer {
                                        scaleX = gripScale
                                        scaleY = gripScale
                                    }
                            )
                        }

                        // Script Editor (Bottom)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f - effectiveWeight)
                        ) {
                            ScriptEditorSection(
                                codeFlow = viewModel.currentCode,
                                onCodeChange = { viewModel.updateCode(it) },
                                onOpenFile = { openScriptFile.launch(arrayOf("text/*", "application/x-python", "*/*")) },
                                onInsertSnippet = { viewModel.insertSnippet(it) },
                                canUndo = canUndo,
                                canRedo = canRedo,
                                onUndo = { viewModel.undo() },
                                onRedo = { viewModel.redo() },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    }
                }

                ViewMode.CODE_ONLY -> {
                    ScriptEditorSection(
                        codeFlow = viewModel.currentCode,
                        onCodeChange = { viewModel.updateCode(it) },
                        onOpenFile = { openScriptFile.launch(arrayOf("text/*", "application/x-python", "*/*")) },
                        onInsertSnippet = { viewModel.insertSnippet(it) },
                        canUndo = canUndo,
                        canRedo = canRedo,
                        onUndo = { viewModel.undo() },
                        onRedo = { viewModel.redo() },
                        modifier = Modifier.fillMaxSize()
                    )
                }

                ViewMode.VIEWER_ONLY -> {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Model3DViewer(
                            meshJson = renderedResult?.meshJson,
                            // The same file-first path as the split view. Leaving the
                            // viewer-only mode on the base64 route meant a heavy model
                            // stalled the app in exactly the mode where it fills the screen.
                            glbBase64 = renderedResult?.glbBase64?.takeIf {
                                renderedResult?.glbFilePath == null
                            },
                            glbUrl = renderedResult?.glbFilePath?.let { "file://$it" },
                            isWireframe = isWireframe,
                            autoRotate = autoRotate,
                            showGrid = showGrid,
                            showReferenceDummy = showRefDummy,
                            cameraPreset = cameraPreset,
                            holder = viewModel.viewerHolder,
                            modifier = Modifier.fillMaxSize()
                        )
                        ViewportControlsOverlay(
                            isWireframe = isWireframe,
                            autoRotate = autoRotate,
                            showGrid = showGrid,
                            showRefDummy = showRefDummy,
                            activePreset = cameraPreset,
                            onToggleWireframe = { viewModel.toggleWireframe() },
                            onToggleAutoRotate = { viewModel.toggleAutoRotate() },
                            onToggleGrid = { viewModel.toggleGrid() },
                            onToggleRefDummy = { viewModel.toggleRefDummy() },
                            onSelectPreset = { viewModel.setCameraPreset(it) },
                            onShowLogs = { viewModel.setShowLogsDrawer(true) },
                            result = executionResult,
                            // The arrival badge plays here too. Without the sequence it
                            // appeared only in the split view, and the one mode where the
                            // model fills the screen never announced what it brought.
                            runSequence = runSequence,
                            modifier = Modifier.align(Alignment.TopEnd).padding(16.dp)
                        )
                    }
                }
            }
        }
    }

    // Panels.
    //
    // These are overlays, not alternatives: the model manager has to be able to open on
    // top of the Photo → 3D surface. An early `return` for the photo surface used to stop
    // the model manager branch from ever being reached, so tapping "Model manager" set
    // the flag but showed nothing until the photo surface was closed.
    if (showPhotoSurface) {
        PhotoTo3DScreen(
            viewModel = viewModel,
            onBack = { viewModel.closePhotoSurface() }
        )
    }

    // System Back must close the topmost thing, not exit the app. Material's
    // ModalBottomSheet handles its own dismissal; a hand-built full-screen destination
    // has to opt in.
    BackHandler(enabled = showPhotoSurface && !showNeuralPanel) {
        viewModel.closePhotoSurface()
    }

    if (showNeuralPanel) {
        NeuralModelPanel(
            viewModel = viewModel,
            onDismiss = { viewModel.closeNeuralPanel() }
        )
    }

    if (showApiSettings) {
        // A full-screen destination, not a bottom sheet. It used to be a sheet opened from
        // inside the assistant sheet, and two stacked bottom sheets with the keyboard open
        // is a broken combination: closing the keyboard took the whole screen down.
        //
        // It lives here, at the screen level, rather than inside the assistant sheet: the
        // sheet may already be closed by the time this appears, and a destination that
        // depends on its opener still being open is not a destination.
        BackHandler(enabled = true) { viewModel.closeApiSettings() }
        ApiKeyConfigurationScreen(
            viewModel = viewModel,
            startProvider = currentProvider,
            onDismiss = { viewModel.closeApiSettings() }
        )
    }

    if (showMcpConnector) {
        // The connector is a destination too: it owns its Back, so a back press leaves the
        // connector rather than closing the whole app.
        BackHandler(enabled = true) { viewModel.closeMcpConnector() }
        com.example.mcp.McpConnectorScreen(onBack = { viewModel.closeMcpConnector() })
    }

    if (showAiSheet) {
        AiAssistantSheet(
            viewModel = viewModel,
            onDismiss = { viewModel.setShowAiSheet(false) }
        )
    }

    if (showLibraryPanel) {
        ScriptLibrarySheet(
            viewModel = viewModel,
            onDismiss = { viewModel.setShowLibraryPanel(false) }
        )
    }

    if (showRobloxPanel) {
        RobloxPrepSheet(
            viewModel = viewModel,
            onDismiss = { viewModel.setShowRobloxPanel(false) }
        )
    }

    if (showLogsDrawer) {
        LogsBottomSheet(
            result = executionResult,
            notice = runNotice,
            canFallbackToPreview = canFallbackToPreview,
            onRunPreview = {
                viewModel.executePreviewMode()
                viewModel.setShowLogsDrawer(false)
            },
            onDismiss = { viewModel.setShowLogsDrawer(false) }
        )
    }

    if (showExportDialog) {
        ExportDialog(
            result = executionResult,
            onShare = { format -> viewModel.shareModelFile(context, format) },
            onSaveToDevice = { viewModel.saveModelToDevice(context, executionResult) },
            onDismiss = { viewModel.setShowExportDialog(false) }
        )
    }
}

/** One line of the machine's own log. */
@Composable
private fun LogLine(log: String) {
    Text(
        "• " + log.removePrefix("~"),
        color = TextSecondary,
        fontSize = 11.sp,
        fontFamily = RobotoMonoFontFamily
    )
}

/**
 * What the last run brought back.
 *
 * The badge is the app's one authored moment, so it says exactly what happened and
 * nothing more: the geometry that came back, and the time it took. A success is marked
 * in Signal Cyan and a failure in Warning Amber — the two colours the Signal Rule
 * already reserves for machine state.
 */
@Composable
private fun RunArrivalBadge(result: com.example.data.model.ExecutionResult) {
    val ok = result.success
    val accent = if (ok) SignalCyan else WarningAmber
    Surface(
        color = PanelCharcoal.copy(alpha = 0.94f),
        shape = RoundedCornerShape(8.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, accent)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(accent)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (ok) {
                    val v = result.vertexCount
                    val f = result.faceCount
                    val t = result.executionTimeMs
                    val body = if (v > 0) "${formatCount(v)} verts · ${formatCount(f)} faces" else "No geometry returned"
                    if (t > 0) "$body · ${formatDuration(t)}" else body
                } else {
                    "Run failed — see Logs"
                },
                color = TextPrimary,
                fontSize = 11.sp,
                fontFamily = RobotoMonoFontFamily,
                maxLines = 1
            )
        }
    }
}

/** 18432 becomes "18,432" — the machine's voice is monospace, so it reads as a readout. */
private fun formatCount(n: Int): String {
    val s = n.toString()
    if (s.length <= 3) return s
    return s.reversed().chunked(3).joinToString(",").reversed()
}

/** Milliseconds, but only as long as it needs to be. */
private fun formatDuration(ms: Long): String = when {
    ms < 1000 -> "${ms}ms"
    ms < 60_000 -> String.format(java.util.Locale.US, "%.1fs", ms / 1000.0)
    else -> String.format(java.util.Locale.US, "%dm %02ds", ms / 60_000, (ms % 60_000) / 1000)
}

@Composable
fun ViewportControlsOverlay(
    isWireframe: Boolean,
    autoRotate: Boolean,
    showGrid: Boolean,
    showRefDummy: Boolean,
    activePreset: String,
    onToggleWireframe: () -> Unit,
    onToggleAutoRotate: () -> Unit,
    onToggleGrid: () -> Unit,
    onToggleRefDummy: () -> Unit,
    onSelectPreset: (String) -> Unit,
    onShowLogs: () -> Unit,
    result: com.example.data.model.ExecutionResult?,
    runSequence: Int = 0,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // ---- the arrival ----------------------------------------------
        // The one authored moment in the app. A script became an object, and the overlay
        // says what came back: how many vertices, how many faces, how long it took. It
        // arrives with an exponential ease-out and a short rise, then sits there as a
        // record of the current model.
        //
        // Keyed on the run counter rather than on the result, so every run gets the
        // arrival instead of only the first one of the session.
        AnimatedContent(
            targetState = runSequence,
            transitionSpec = {
                val arrive = fadeIn(tween(AtelierMotion.ARRIVAL_MS, easing = AtelierMotion.Arrival)) +
                    slideInVertically(
                        animationSpec = tween(AtelierMotion.ARRIVAL_MS, easing = AtelierMotion.Arrival),
                        initialOffsetY = { it / 4 }
                    )
                arrive togetherWith fadeOut(tween(AtelierMotion.EXIT_MS))
            },
            label = "run arrival"
        ) { sequence ->
            if (sequence > 0 && result != null) {
                RunArrivalBadge(result)
            }
        }

        // Camera Presets Row
        Surface(
            color = PanelCharcoal,
            shape = RoundedCornerShape(8.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, HairlineUmber)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                val presets = listOf("iso" to "ISO", "front" to "FRONT", "side" to "SIDE", "top" to "TOP")
                presets.forEach { (key, label) ->
                    val isSelected = activePreset.equals(key, ignoreCase = true)
                    Text(
                        text = label,
                        color = if (isSelected) BlenderOrange else TextSecondary,
                        // 11sp is the label size everywhere else; 10sp was the smallest text in the app.
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        fontFamily = RobotoMonoFontFamily,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (isSelected) PanelRaised else Color.Transparent)
                            .clickable { onSelectPreset(key) }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // Action Buttons Row
        // One rule for every toggle in this row: ON is a Blender Ember fill with an ink glyph,
        // OFF is a flat Panel Charcoal fill with a bone glyph. It matches the camera preset row
        // above, the active library card, and the template tab.
        //
        // Each control carries a text label. A grid-of-four glyphs is not guessable — nobody
        // knows Grid4x4 means wireframe until they have pressed it.
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Top
        ) {
            // The scale figure is a Roblox-sized mannequin. The app is not only for
            // Roblox any more, so the button is not shown; the figure and the code that
            // draws it are still here, and the toggle comes back when it is wanted.
            ViewportToggle(
                icon = Icons.Outlined.Person,
                label = "Scale",
                on = showRefDummy,
                onClick = onToggleRefDummy,
                visible = false
            )
            ViewportToggle(
                icon = Icons.Outlined.GridOn,
                label = "Grid",
                on = showGrid,
                onClick = onToggleGrid
            )
            ViewportToggle(
                icon = Icons.Outlined.Grid4x4,
                label = "Wire",
                on = isWireframe,
                onClick = onToggleWireframe
            )
            ViewportToggle(
                icon = Icons.AutoMirrored.Outlined.RotateRight,
                label = "Spin",
                on = autoRotate,
                onClick = onToggleAutoRotate
            )

            // Console Logs — an action, not a toggle, so it never takes the active ember fill.
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                FilledTonalIconButton(
                    onClick = onShowLogs,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = PanelCharcoal,
                        contentColor = TextPrimary
                    ),
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Outlined.Terminal, contentDescription = "Execution logs", modifier = Modifier.size(18.dp))
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "Logs",
                    color = TextMuted,
                    fontSize = 10.sp,
                    fontFamily = RobotoMonoFontFamily
                )
            }
        }
    }
}

/**
 * A viewport toggle: an icon button with its name underneath, so the control is legible
 * without having to guess what the glyph means. The label is the same word the camera
 * row and the docs use.
 */
@Composable
private fun ViewportToggle(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    on: Boolean,
    onClick: () -> Unit,
    /** A control that is not wanted on the screen yet, but is not thrown away either. */
    visible: Boolean = true
) {
    if (!visible) return
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        FilledTonalIconButton(
            onClick = onClick,
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = if (on) BlenderOrange else PanelCharcoal,
                contentColor = if (on) InkOnPigment else TextPrimary
            ),
            modifier = Modifier.size(48.dp)
        ) {
            Icon(icon, contentDescription = label, modifier = Modifier.size(18.dp))
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            label,
            color = if (on) BlenderOrange else TextMuted,
            fontSize = 10.sp,
            fontFamily = RobotoMonoFontFamily,
            maxLines = 1
        )
    }
}

/**
 * One contextual hint: a short label and the sentence that explains why it matters.
 * Used only on first run, and only where the fact is otherwise invisible.
 */
@Composable
private fun HintLine(text: String, label: String) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(
            Icons.Outlined.Lightbulb,
            contentDescription = null,
            tint = WarningAmber,
            modifier = Modifier.size(14.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column {
            Text(
                label,
                color = TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(text, color = TextSecondary, fontSize = 11.sp, lineHeight = 15.sp)
        }
    }
}

/**
 * A snippet chip in the editor's accessory toolbar. Tapping it inserts the snippet
 * at the cursor as one undoable step.
 */
@Composable
private fun EditorSnippetChip(label: String, snippet: String, onInsert: (String) -> Unit) {
    Surface(
        onClick = { onInsert(snippet) },
        shape = RoundedCornerShape(6.dp),
        color = PanelRaised,
        border = androidx.compose.foundation.BorderStroke(1.dp, HairlineUmber)
    ) {
        Text(
            label,
            color = SignalCyan,
            fontSize = 11.sp,
            fontFamily = RobotoMonoFontFamily,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

/**
 * A toolbar action that looks like the snippet chips but carries an icon and can be disabled.
 * Used for undo and redo at the head of the editor's accessory toolbar.
 */
@Composable
private fun EditorToolbarAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(6.dp),
        color = PanelRaised,
        border = androidx.compose.foundation.BorderStroke(1.dp, HairlineUmber)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.size(14.dp),
                tint = if (enabled) SignalCyan else TextMuted
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                label,
                color = if (enabled) SignalCyan else TextMuted,
                fontSize = 11.sp,
                fontFamily = RobotoMonoFontFamily,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
fun ScriptEditorSection(
    codeFlow: StateFlow<String>,
    onCodeChange: (String) -> Unit,
    onOpenFile: () -> Unit,
    onInsertSnippet: (String) -> Unit,
    canUndo: Boolean = false,
    canRedo: Boolean = false,
    onUndo: () -> Unit = {},
    onRedo: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    // Collected here, not at the screen level: a keystroke invalidates the editor and
    // nothing else.
    val code by codeFlow.collectAsState()
    Column(
        modifier = modifier
            .background(EditorBackground)
            .fillMaxSize()
    ) {
        // Quick Accessory Toolbar for Mobile Coding
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .background(PanelCharcoal)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Undo and redo lead the toolbar: on a phone they are the difference between a
            // typo and losing a 200-line script.
            item(key = "undo") {
                EditorToolbarAction(
                    icon = Icons.AutoMirrored.Outlined.Undo,
                    label = "Undo",
                    enabled = canUndo,
                    onClick = onUndo
                )
            }
            item(key = "redo") {
                EditorToolbarAction(
                    icon = Icons.AutoMirrored.Outlined.Redo,
                    label = "Redo",
                    enabled = canRedo,
                    onClick = onRedo
                )
            }
            item(key = "open") {
                EditorToolbarAction(
                    icon = Icons.Outlined.FolderOpen,
                    label = "Open",
                    enabled = true,
                    onClick = onOpenFile
                )
            }

            // The helper library is the app's own API. Teaching raw bpy.ops here would push the
            // user toward the calls the engine's helpers already replace, and the calls the AI
            // is told to avoid. These are the ones the preloaded library exposes.
            item(key = "group_helpers") {
                Text(
                    "HELPERS",
                    color = TextMuted,
                    fontSize = 10.sp,
                    fontFamily = RobotoMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                )
            }
            items(HELPER_SNIPPETS, key = { it.first }) { (label, snippet) ->
                EditorSnippetChip(label, snippet, onInsertSnippet)
            }

            item(key = "group_bpy") {
                Text(
                    "RAW BPY",
                    color = TextMuted,
                    fontSize = 10.sp,
                    fontFamily = RobotoMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                )
            }
            items(RAW_BPY_SNIPPETS, key = { it.first }) { (label, snippet) ->
                EditorSnippetChip(label, snippet, onInsertSnippet)
            }

            item(key = "group_syntax") {
                Text(
                    "PYTHON",
                    color = TextMuted,
                    fontSize = 10.sp,
                    fontFamily = RobotoMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                )
            }
            items(PYTHON_SNIPPETS, key = { it.first }) { (label, snippet) ->
                EditorSnippetChip(label, snippet, onInsertSnippet)
            }
        }

        // Code Editor
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp)
        ) {
            // Counting newlines beats code.lines(): the latter allocates a list of every
            // line in the script, on every recomposition, for a number we only need once.
            val lineCount = if (code.isEmpty()) 1 else code.count { it == '\n' } + 1

            // ---- the gutter and the code share ONE vertical scroll ----------
            // The gutter used to be a column of its own with no scroll, so the numbers
            // stopped at the height of the editor and never moved with the code. Sharing
            // a single scroll container is the only way to keep them together: the text
            // field's own scroll is internal and cannot be handed to another layout.
            //
            // The gutter is driven by the field's OWN measured layout rather than by a
            // guess about how wide the code ought to be. An earlier version estimated the
            // width from the longest line and corrected itself when a line wrapped, but
            // every correction resized the field, which threw the caret and the keyboard
            // out and made typing break. Worse, a single wrapped line became an extra
            // visual line, which pushed the code ahead of the numbers: on a 406-line
            // script four wrapped lines put the last line four numbers out of step.
            //
            // Reading the layout instead means the numbers are correct by construction.
            // The field is given the full height of its content, so it never scrolls
            // internally, and the code is given the width of its longest line, so it
            // never wraps. One logical line is then one visual line.
            val scrollState = rememberScrollState()
            val hScrollState = rememberScrollState()
            val density = LocalDensity.current
            val lineHeightPx = with(density) { 18.sp.toPx() }
            // Roboto Mono advances 0.6 em per character; the margin covers the rounding.
            val charWidth = with(density) { (12.sp.toPx() * 0.66f).toDp() }
            // The longest LINE, not the longest character. String is a CharSequence, so
            // maxOfOrNull over it walks characters and Char has no length at all.
            // This walks the characters once, counting as it goes: no list of lines is
            // allocated, and the answer is cached so it is not recomputed on every
            // recomposition of the editor.
            val longestLine = remember(code) {
                var longest = 0
                var current = 0
                for (ch in code) {
                    if (ch == '\n') {
                        if (current > longest) longest = current
                        current = 0
                    } else {
                        current++
                    }
                }
                if (current > longest) current else longest
            }
            // Dp.times(Int) exists; Int.times(Dp) does not. The order matters.
            val contentWidth = (charWidth * longestLine + 24.dp).coerceAtLeast(280.dp)

            // The height the field actually needs, learned from its own layout. Until the
            // field has measured itself this is an estimate from the line count.
            var contentHeight by remember { mutableStateOf(with(density) { (lineHeightPx * lineCount + 4f).toDp() }) }

            // ---- the gutter is driven by the field's own measured layout -------
            // The numbers are no longer guessed from the line count. They are read from
            // the layout the text field actually produced, so a wrapped line, a trailing
            // newline, or a font that is wider than expected can never put the numbers
            // out of step with the code.
            //
            // The gutter is drawn on a canvas rather than built from one text composable
            // per line. A thousand-line script used to compose a thousand text nodes on
            // every keystroke, which was most of the cost of typing. One canvas with one
            // draw call per line is the same picture for a fraction of the work.
            var editorLayout by remember { mutableStateOf<EditorLayout?>(null) }
            val newlinePositions = remember(code) { newlinePositionsOf(code) }
            val numberPaint = remember {
                android.graphics.Paint().apply {
                    color = EditorLineNumber.toArgb()
                    textAlign = android.graphics.Paint.Align.RIGHT
                    typeface = android.graphics.Typeface.MONOSPACE
                }
            }
            val numberSizePx = with(density) { 12.sp.toPx() }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
            ) {
                Row {
                    // The gutter is one canvas, not a thousand text composables. Each number
                    // is drawn at the baseline the text field reported for that line, so the
                    // numbers are aligned by construction and cost one composable instead
                    // of one per line.
                    val info = editorLayout
                    Canvas(
                        modifier = Modifier
                            .width(38.dp)
                            .height(contentHeight)
                    ) {
                        if (info != null) {
                            numberPaint.textSize = numberSizePx
                            val right = size.width - 6.dp.toPx()
                            var previousLogical = 0
                            for (v in info.offsets.indices) {
                                val logical = logicalLineAt(info.offsets[v], newlinePositions)
                                if (logical != previousLogical) {
                                    // The baseline comes from the field's own layout, so the
                                    // number can never sit above or below its line.
                                    drawIntoCanvas { canvas ->
                                        canvas.nativeCanvas.drawText(
                                            "$logical",
                                            right,
                                            info.result.getLineBaseline(v),
                                            numberPaint
                                        )
                                    }
                                }
                                previousLogical = logical
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(contentHeight)
                            .background(HairlineUmber)
                    )

                    Box(
                        modifier = Modifier
                            .horizontalScroll(hScrollState)
                    ) {

            // The gutter renders from the same string the editor edits, so they always agree.
            // A TextFieldValue carries the caret and selection through the repaint: with a plain
            // String the field would rebuild on every keystroke and the cursor would jump to the end.
            var fieldValue by remember { mutableStateOf(TextFieldValue(code)) }

            // The last text this editor pushed to the ViewModel. It tells an edit the user made
            // apart from one that arrived from outside (template load, AI output, undo) — only the
            // latter may reset the selection, otherwise select-all and delete would be undone
            // the instant the text changed.
            var lastPushed by remember { mutableStateOf(code) }

            LaunchedEffect(code) {
                if (code != lastPushed) {
                    // An external change: adopt it and put the caret at the end.
                    fieldValue = TextFieldValue(code, TextRange(code.length))
                }
                lastPushed = code
            }

            // The highlighted text is always derived from the text being edited. Debouncing the
            // value made the displayed text and the caret disagree, which is what stopped
            // select-all and delete from working.
            //
            // The highlight is cached on the TEXT alone. Keying it on the selection too meant
            // that merely moving the caret re-scanned and re-styled the whole script.
            val annotated = remember(fieldValue.text) { highlightPython(fieldValue.text) }
            val highlighted = remember(annotated, fieldValue.selection, fieldValue.composition) {
                TextFieldValue(
                    annotatedString = annotated,
                    selection = fieldValue.selection,
                    composition = fieldValue.composition
                )
            }

                        BasicTextField(
                            value = highlighted,
                            onValueChange = { newValue ->
                                fieldValue = newValue
                                // Record what we pushed so the external-change watcher can tell a
                                // user edit apart from a template load, an AI result, or an undo.
                                lastPushed = newValue.text
                                onCodeChange(newValue.text)
                            },
                            textStyle = TextStyle(
                                color = TextPrimary,
                                fontSize = 12.sp,
                                fontFamily = RobotoMonoFontFamily,
                                lineHeight = 18.sp
                            ),
                            cursorBrush = SolidColor(BlenderOrange),
                            modifier = Modifier
                                // The full width of the longest line, so nothing wraps: one
                                // logical line is one visual line, which is what keeps the
                                // numbers aligned with the code.
                                .width(contentWidth)
                                // The height the field measured for itself. Giving the field
                                // exactly the height of its text is what stops it scrolling
                                // inside itself, which is what put the gutter and the code
                                // out of step.
                                .height(contentHeight)
                                .padding(start = 8.dp)
                                .testTag("code_editor_input"),
                            onTextLayout = { layout ->
                                // The field reports what it actually laid out. The gutter
                                // reads its line offsets from here, and the field takes the
                                // measured height, so the two can never disagree and the
                                // field never scrolls inside itself.
                                //
                                // The values are only stored when they actually changed.
                                // Storing them on every layout would recompose the editor,
                                // which would lay the field out again, and the loop would
                                // never settle.
                                val offsets = IntArray(layout.lineCount) {
                                    // getLineStart, not getOffsetForLine: the latter does not
                                    // exist on TextLayoutResult. The start offset of a visual
                                    // line is exactly where that line begins in the text.
                                    layout.getLineStart(it)
                                }
                                val current = editorLayout
                                if (current == null || !current.offsets.contentEquals(offsets)) {
                                    editorLayout = EditorLayout(layout, offsets)
                                }
                                val measured = with(density) { layout.size.height.toDp() }
                                if (measured > 0.dp && measured != contentHeight) {
                                    contentHeight = measured
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RobloxPrepSheet(
    viewModel: BpyViewModel,
    onDismiss: () -> Unit
) {
    val enabled by viewModel.robloxPrepEnabled.collectAsState()
    val bakeColors by viewModel.robloxBakeColors.collectAsState()
    val placeOnGround by viewModel.robloxPlaceOnGround.collectAsState()
    val maxTriangles by viewModel.robloxMaxTriangles.collectAsState()
    val targetSize by viewModel.robloxTargetSize.collectAsState()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = PanelCharcoal
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
                .navigationBarsPadding()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.ViewInAr, contentDescription = null, tint = BlenderOrange)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    "Roblox Ready Pipeline",
                    color = TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = SpaceGroteskFontFamily
                )
            }
            Text(
                "STATIC MESH PIPELINE · OPEN CLOUD COMPATIBLE",
                color = TextSecondary,
                fontSize = 10.sp,
                fontFamily = RobotoMonoFontFamily
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Main Toggle
            Surface(
                onClick = { viewModel.setRobloxPrepEnabled(!enabled) },
                shape = RoundedCornerShape(8.dp),
                color = if (enabled) BlenderOrange.copy(alpha = 0.2f) else PanelRaised,
                border = androidx.compose.foundation.BorderStroke(1.dp, if (enabled) BlenderOrange else HairlineUmber),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = enabled,
                        onCheckedChange = { viewModel.setRobloxPrepEnabled(it) },
                        colors = CheckboxDefaults.colors(checkedColor = BlenderOrange)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text("Prepare for Roblox", color = TextPrimary, fontWeight = FontWeight.Bold)
                        Text("Decimates heavy meshes, centers pivots, aligns colors", color = TextSecondary, fontSize = 11.sp)
                    }
                }
            }

            AnimatedVisibility(visible = enabled) {
                Column(modifier = Modifier.padding(top = 14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            onClick = { viewModel.setRobloxBakeColors(!bakeColors) },
                            shape = RoundedCornerShape(8.dp),
                            color = if (bakeColors) HairlineUmber else PanelRaised,
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = bakeColors, onCheckedChange = { viewModel.setRobloxBakeColors(it) })
                                Text("Bake colors", fontSize = 12.sp, color = TextPrimary)
                            }
                        }
                        Surface(
                            onClick = { viewModel.setRobloxPlaceOnGround(!placeOnGround) },
                            shape = RoundedCornerShape(8.dp),
                            color = if (placeOnGround) HairlineUmber else PanelRaised,
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = placeOnGround, onCheckedChange = { viewModel.setRobloxPlaceOnGround(it) })
                                Text("Place on ground", fontSize = 12.sp, color = TextPrimary)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = maxTriangles,
                            onValueChange = { viewModel.setRobloxMaxTriangles(it) },
                            label = { Text("Max Triangles", fontSize = 11.sp) },
                            textStyle = TextStyle(fontSize = 12.sp, fontFamily = RobotoMonoFontFamily),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = targetSize,
                            onValueChange = { viewModel.setRobloxTargetSize(it) },
                            label = { Text("Target Size (studs)", fontSize = 11.sp) },
                            textStyle = TextStyle(fontSize = 12.sp, fontFamily = RobotoMonoFontFamily),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Button(
                        onClick = {
                            val snippet = viewModel.generateRobloxLuauSnippet()
                            clipboard.setText(AnnotatedString(snippet))
                            android.widget.Toast.makeText(context, "Luau snippet copied to clipboard!", android.widget.Toast.LENGTH_SHORT).show()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = PanelRaised),
                        border = androidx.compose.foundation.BorderStroke(1.dp, HairlineUmber),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Copy Roblox Studio Luau Code", color = TextPrimary)
                    }
                }
            }
        }
    }
}

/**
 * A group heading in the template gallery. The second line says what the group is for, so a
 * first-timer knows why the examples are worth tapping.
 */
@Composable
private fun GalleryGroupHeader(title: String, subtitle: String) {
    Column(modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)) {
        Text(
            title,
            color = TextMuted,
            fontSize = 10.sp,
            fontFamily = RobotoMonoFontFamily,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp
        )
        Text(subtitle, color = TextMuted, fontSize = 11.sp)
    }
}

/** One template card in the gallery. */
@Composable
private fun GalleryTemplateCard(template: BpyTemplate, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = PanelRaised,
        border = androidx.compose.foundation.BorderStroke(1.dp, HairlineUmber),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    template.title,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Surface(color = HairlineUmber, shape = RoundedCornerShape(4.dp)) {
                    Text(
                        template.category,
                        color = SignalCyan,
                        fontSize = 10.sp,
                        fontFamily = RobotoMonoFontFamily,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(template.description, color = TextSecondary, fontSize = 12.sp, maxLines = 3)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScriptLibrarySheet(
    viewModel: BpyViewModel,
    onDismiss: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val savedScripts by viewModel.savedScripts.collectAsState()
    // Subscribing here keeps the tab count honest: the example scripts load from assets.
    val templates by viewModel.templates.collectAsState()
    var saveName by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = PanelCharcoal
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                // The sheet already handles the navigation bar; the keyboard covers it while
                // it is open, so counting both would double the inset.
                .imePadding()
        ) {
            // Photo → 3D has its own surface now, so it gets an entry rather than a tab.
            OutlinedButton(
                onClick = { viewModel.openPhotoSurface() },
                modifier = Modifier.fillMaxWidth(),
                border = androidx.compose.foundation.BorderStroke(1.dp, HairlineUmber)
            ) {
                Icon(
                    Icons.Outlined.Image,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = SignalCyan
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Turn a photo into a 3D model", color = TextSecondary)
            }

            Spacer(modifier = Modifier.height(8.dp))

            // The MCP connector: the phone as a tool any desktop AI client can call.
            OutlinedButton(
                onClick = { viewModel.openMcpConnector() },
                modifier = Modifier.fillMaxWidth(),
                border = androidx.compose.foundation.BorderStroke(1.dp, HairlineUmber)
            ) {
                Icon(
                    Icons.Outlined.Hub,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = BlenderOrange
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("BPy connector — let a desktop AI drive this phone", color = TextSecondary)
            }

            Spacer(modifier = Modifier.height(16.dp))

            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = PanelCharcoal,
                contentColor = BlenderOrange
            ) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Templates (${templates.size})") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Saved (${savedScripts.size})") })
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Roblox preparation is hidden for now. The feature is complete and still in the
            // code — it is simply not offered yet, because the studio side of the project
            // is not ready and the setting was confusing people who never use it. Turn it
            // back on by restoring this button.
            //
            // OutlinedButton(
            //     onClick = {
            //         viewModel.setShowRobloxPanel(true)
            //         onDismiss()
            //     },
            //     modifier = Modifier.fillMaxWidth(),
            //     border = androidx.compose.foundation.BorderStroke(1.dp, HairlineUmber)
            // ) {
            //     Icon(
            //         Icons.Default.ViewInAr,
            //         contentDescription = null,
            //         modifier = Modifier.size(16.dp),
            //         tint = TextSecondary
            //     )
            //     Spacer(modifier = Modifier.width(8.dp))
            //     Text("Roblox export settings", color = TextSecondary)
            // }

            if (selectedTab == 0) {
                val examples = viewModel.exampleTemplates
                val primitives = viewModel.primitiveTemplates

                LazyColumn(
                    modifier = Modifier.heightIn(max = 460.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (examples.isNotEmpty()) {
                        item(key = "group_examples") {
                            GalleryGroupHeader(
                                "VERIFIED EXAMPLES",
                                "The same scripts the AI learns from. Tap one to run it."
                            )
                        }
                        items(examples, key = { it.id }) { template ->
                            GalleryTemplateCard(template) {
                                viewModel.loadTemplate(template)
                                onDismiss()
                            }
                        }
                        item(key = "group_primitives") {
                            GalleryGroupHeader("PRIMITIVES", "Small starting points for your own script.")
                        }
                    }
                    items(primitives, key = { it.id }) { template ->
                        GalleryTemplateCard(template) {
                            viewModel.loadTemplate(template)
                            onDismiss()
                        }
                    }
                    item(key = "group_helpers_note") {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = PanelRaised,
                            border = androidx.compose.foundation.BorderStroke(1.dp, HairlineUmber),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.Top,
                                modifier = Modifier.padding(12.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.Lightbulb,
                                    contentDescription = null,
                                    tint = WarningAmber,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    "cube, sweep, loft, make_pbr and the rest are already loaded. " +
                                        "Type them straight into the editor, or tap a chip in the toolbar.",
                                    color = TextSecondary,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp
                                )
                            }
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = saveName,
                        onValueChange = { if (it.length <= MAX_TITLE_LEN) saveName = it },
                        placeholder = { Text("Name this script", fontSize = 12.sp) },
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            viewModel.saveCurrentScript(saveName)
                            saveName = ""
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = BlenderOrange)
                    ) {
                        Text("Save")
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (savedScripts.isEmpty()) {
                    // A first-use empty state: say what will appear here, why it is worth having,
                    // and give the way out.
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.Outlined.BookmarkBorder,
                            contentDescription = null,
                            tint = TextMuted,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            "No saved scripts yet",
                            color = TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "Save any script you want to keep. It stays on this phone and can be reopened here.",
                            color = TextSecondary,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 350.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(savedScripts) { item ->
                            Surface(
                                onClick = {
                                    viewModel.loadScript(item)
                                    onDismiss()
                                },
                                shape = RoundedCornerShape(8.dp),
                                color = PanelRaised,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            item.title,
                                            color = TextPrimary,
                                            fontWeight = FontWeight.Bold,
                                            // A user-supplied title can be arbitrarily long; one
                                            // line with an ellipsis keeps the row a fixed height.
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text("${item.code.lines().size} lines", color = TextSecondary, fontSize = 11.sp)
                                    }
                                    IconButton(onClick = { viewModel.deleteScript(item) }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete this script", tint = TextMuted)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiAssistantSheet(
    viewModel: BpyViewModel,
    onDismiss: () -> Unit
) {
    val isAiThinking by viewModel.isAiThinking.collectAsState()
    val thinkingLogs by viewModel.aiThinkingLogs.collectAsState()
    val currentProvider by viewModel.currentAiProvider.collectAsState()
    var promptText by remember { mutableStateOf("") }

    // The settings screen is opened through the ViewModel: state held inside this sheet
    // died with the sheet.

    // The first-run hints show until the user has generated once, then get out of the way.
    var showFirstRunHints by remember { mutableStateOf(viewModel.hasGeneratedBefore()) }

    // One status line tells the user who is answering and whether they are ready. Everything
    // else about the provider lives behind "Change".
    val providerReady = viewModel.isProviderReady(currentProvider)
    val providerLabel = when {
        currentProvider == AiProvider.OFFLINE -> "Offline generator · no key needed"
        currentProvider == AiProvider.AUTO -> "Auto-detect"
        else -> currentProvider.displayName
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = PanelCharcoal,
        dragHandle = { BottomSheetDefaults.DragHandle(color = TextSecondary) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
                // The keyboard must never sit on top of the prompt field. The sheet already
                // handles the navigation bar, and the keyboard covers it while it is open,
                // so adding both insets counted the navigation bar twice.
                .imePadding()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = BlenderOrange)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    "AI BPy Assistant",
                    color = TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = SpaceGroteskFontFamily
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // ---- the one status line -------------------------------------
            Surface(
                onClick = {
                    // Close the assistant sheet first. Two stacked sheets is what broke the
                    // keyboard, and the API screen is a full-screen destination anyway.
                    viewModel.setShowAiSheet(false)
                    viewModel.openApiSettings()
                },
                shape = RoundedCornerShape(8.dp),
                color = PanelRaised,
                border = androidx.compose.foundation.BorderStroke(1.dp, HairlineUmber),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    // Status dot, never colour alone: the label says ready or not too.
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (providerReady) SuccessGreen else WarningAmber)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        providerLabel,
                        color = TextPrimary,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        if (providerReady) "Ready" else "Needs setup",
                        color = if (providerReady) SuccessGreen else WarningAmber,
                        fontSize = 11.sp,
                        fontFamily = RobotoMonoFontFamily
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        Icons.Outlined.ChevronRight,
                        contentDescription = "Change AI provider",
                        tint = TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // ---- the prompt comes first -----------------------------------
            TextFieldWithLabel(
                value = promptText,
                onValueChange = { promptText = it },
                label = "DESCRIBE THE MODEL"
            )

            // The first time someone opens the assistant, they need to know three things that
            // are otherwise invisible: the helper library is preloaded, a free offline generator
            // exists that needs no key and no internet, and Blender itself runs on the phone.
            // The first-run card arrives once. It is not hidden by default and then
            // revealed: it is simply there the first time, and it eases in rather than
            // snapping into place.
            AnimatedVisibility(
                visible = showFirstRunHints,
                enter = fadeIn(tween(AtelierMotion.FEEDBACK_MS)) +
                    expandVertically(
                        animationSpec = tween(AtelierMotion.FEEDBACK_MS, easing = AtelierMotion.Standard),
                        expandFrom = Alignment.Top
                    ),
                exit = fadeOut(tween(AtelierMotion.EXIT_MS))
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = PanelRaised,
                    border = androidx.compose.foundation.BorderStroke(1.dp, HairlineUmber),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            "GETTING STARTED",
                            color = TextMuted,
                            fontSize = 10.sp,
                            fontFamily = RobotoMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                        Spacer(Modifier.height(8.dp))
                        HintLine(
                            "No API key needed — the Offline generator is in AI settings.",
                            "Offline templates"
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        HintLine(
                            "cube, sweep, loft, make_pbr and the rest are already loaded. Type them, or tap a chip.",
                            "Helpers preloaded"
                        )
                        Spacer(Modifier.height(8.dp))
                        HintLine(
                            "Your script runs in real Blender on this phone, not on a server.",
                            "Real Blender, on device"
                        )
                    }
                }
            }
            if (showFirstRunHints) Spacer(modifier = Modifier.height(12.dp))

            Spacer(modifier = Modifier.height(8.dp))

            // Suggestions
            Text("Try one:", color = TextSecondary, fontSize = 12.sp)
            Spacer(modifier = Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val suggestions = listOf(
                    "Faceted twisted lantern",
                    "Medieval castle with spiral tower",
                    "Procedural sci-fi hover drone",
                    "Roblox warrior armor & helmet",
                    "Low-poly sports car with wheels",
                    "Stylized pine tree cluster"
                )
                items(suggestions) { s ->
                    SuggestionChip(
                        onClick = { promptText = s },
                        label = { Text(s, fontSize = 11.sp, color = TextPrimary) },
                        colors = SuggestionChipDefaults.suggestionChipColors(containerColor = PanelRaised),
                        border = SuggestionChipDefaults.suggestionChipBorder(true, borderColor = HairlineUmber)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // The machine's own panel. It arrives rather than appears: the panel is the
            // app reporting that it has started working, and a hard cut loses that.
            AnimatedVisibility(
                visible = isAiThinking,
                enter = fadeIn(tween(AtelierMotion.FEEDBACK_MS)) +
                    expandVertically(
                        animationSpec = tween(AtelierMotion.FEEDBACK_MS, easing = AtelierMotion.Standard),
                        expandFrom = Alignment.Top
                    ),
                exit = fadeOut(tween(AtelierMotion.EXIT_MS)) +
                    shrinkVertically(
                        animationSpec = tween(AtelierMotion.EXIT_MS),
                        shrinkTowards = Alignment.Top
                    )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EditorBackground, RoundedCornerShape(8.dp))
                        .padding(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            color = SignalCyan,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            thinkingLogs.firstOrNull()?.takeIf { it.startsWith("🤖") }?.substringAfter("🤖 Provider: ")?.substringBefore("|")?.trim()
                                ?: "Generating script...",
                            color = SignalCyan,
                            fontSize = 11.sp,
                            fontFamily = RobotoMonoFontFamily
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    val visibleLogs = thinkingLogs.takeLast(14)
                    for ((index, log) in visibleLogs.withIndex()) {
                        val isNewest = index == visibleLogs.lastIndex
                        if (isNewest) {
                            // Only the newest line arrives. Animating every line would make
                            // the log flicker while it streams; the last line is the one
                            // that carries news.
                            AnimatedContent(
                                targetState = log,
                                transitionSpec = {
                                    fadeIn(tween(AtelierMotion.FEEDBACK_MS)) togetherWith
                                        fadeOut(tween(AtelierMotion.EXIT_MS))
                                },
                                label = "log line"
                            ) { text ->
                                LogLine(text)
                            }
                        } else {
                            LogLine(log)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            Button(
                onClick = {
                    if (promptText.isNotBlank()) {
                        viewModel.requestAiGeneration(promptText)
                    }
                },
                enabled = promptText.isNotBlank() && !isAiThinking,
                colors = ButtonDefaults.buttonColors(containerColor = BlenderOrange),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("generate_ai_button")
            ) {
                // The label swaps when the work starts. A fade-through says the same button
                // has changed state; a hard cut reads as the button being replaced.
                AnimatedContent(
                    targetState = isAiThinking,
                    transitionSpec = {
                        fadeIn(tween(AtelierMotion.FEEDBACK_MS)) togetherWith
                            fadeOut(tween(AtelierMotion.EXIT_MS))
                    },
                    label = "generate label"
                ) { thinking ->
                    Text(
                        if (thinking) "Formulating 3D Geometry..." else "Generate & Run BPY Script",
                        color = InkOnPigment,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogsBottomSheet(
    result: com.example.data.model.ExecutionResult?,
    notice: String? = null,
    canFallbackToPreview: Boolean = false,
    onRunPreview: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val fullLogs = result?.logs?.joinToString("\n") ?: "No execution logs recorded yet."
    val errorLogs = result?.logs?.filter { it.startsWith("ERROR") || it.contains("Error") || it.contains("Exception") }?.joinToString("\n") ?: "No errors recorded."

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = PanelCharcoal
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .navigationBarsPadding()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Terminal, contentDescription = null, tint = SignalCyan)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    "Execution Diagnostics & Logs",
                    color = TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = SpaceGroteskFontFamily
                )
                Spacer(modifier = Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedIconButton(
                        onClick = {
                            clipboard.setText(androidx.compose.ui.text.AnnotatedString(fullLogs))
                            android.widget.Toast.makeText(context, "Full logs copied!", android.widget.Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Copy all logs", tint = SignalCyan, modifier = Modifier.size(18.dp))
                    }
                    OutlinedIconButton(
                        onClick = {
                            clipboard.setText(androidx.compose.ui.text.AnnotatedString(errorLogs))
                            android.widget.Toast.makeText(context, "Error logs copied!", android.widget.Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.BugReport, contentDescription = "Copy errors only", tint = ErrorRed, modifier = Modifier.size(18.dp))
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            // Plain-language outcome, above the technical detail. When the last run did not
            // replace the viewport, this is the line that explains why the model looks unchanged.
            // The notice arrives rather than appearing: it is the one thing in the log
            // drawer the user must not miss, and it is worth the quarter-second.
            AnimatedVisibility(
                visible = !notice.isNullOrBlank(),
                enter = fadeIn(tween(AtelierMotion.FEEDBACK_MS)) +
                    slideInVertically(
                        animationSpec = tween(AtelierMotion.FEEDBACK_MS, easing = AtelierMotion.Standard),
                        initialOffsetY = { -it / 3 }
                    ),
                exit = fadeOut(tween(AtelierMotion.EXIT_MS))
            ) {
                Surface(
                    color = WarningAmber.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(8.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, WarningAmber),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.Top,
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Icon(
                            Icons.Outlined.WarningAmber,
                            contentDescription = null,
                            tint = WarningAmber,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            notice.orEmpty(),
                            color = TextPrimary,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                }
            }
            if (!notice.isNullOrBlank()) Spacer(modifier = Modifier.height(8.dp))
            Surface(
                color = EditorBackground,
                shape = RoundedCornerShape(8.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, HairlineUmber),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(240.dp)
            ) {
                LazyColumn(modifier = Modifier.padding(12.dp)) {
                    val logs = result?.logs ?: listOf("No logs yet — run a script and its output appears here.")
                    items(logs) { log ->
                        val isErr = log.startsWith("ERROR") || log.contains("Error") || log.contains("Exception")
                        val isStdout = log.startsWith("[stdout]")
                        val isStderr = log.startsWith("[stderr]")
                        Text(
                            log,
                            color = when {
                                isErr || isStderr -> ErrorRed
                                isStdout -> SignalCyan
                                else -> TextSecondary
                            },
                            fontSize = 11.sp,
                            fontFamily = RobotoMonoFontFamily,
                            lineHeight = 16.sp
                        )
                    }
                }
            }

            if (canFallbackToPreview) {
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = onRunPreview,
                    colors = ButtonDefaults.buttonColors(containerColor = BlenderOrange),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("run_preview_mode_button")
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Run in Preview Mode (Approximate)", color = InkOnPigment, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun ExportDialog(
    result: com.example.data.model.ExecutionResult?,
    onShare: (String) -> Unit,
    onSaveToDevice: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PanelCharcoal,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.FileDownload, contentDescription = null, tint = BlenderOrange)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    "Share 3D Model",
                    color = TextPrimary,
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (result != null) {
                    // Say what the button does. The model is handed to another app —
                    // a chat, a drive, a file manager — so the person can pass it on,
                    // rather than only keeping it on this phone.
                    Text(
                        "The model is sent to another app, so you can pass it on.",
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }
                if (result == null) {
                    // Nothing has been generated yet, so there is nothing to export. Say so
                    // instead of offering buttons that do nothing.
                    Text(
                        "There is no model to export yet. Run a script first, or generate one with the AI assistant.",
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                } else {
                    Text(
                        "Choose a format — it opens in the share sheet, ready for Roblox Studio, Blender Desktop, or another 3D engine.",
                        color = TextSecondary,
                        fontSize = 13.sp
                    )

                    Button(
                        onClick = { onShare("GLB"); onDismiss() },
                        colors = ButtonDefaults.buttonColors(containerColor = PanelRaised),
                        border = androidx.compose.foundation.BorderStroke(1.dp, HairlineUmber),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("GLB / glTF 2.0 Binary", color = TextPrimary, fontWeight = FontWeight.Bold)
                                Text(".glb", color = SignalCyan, fontFamily = RobotoMonoFontFamily, fontSize = 11.sp)
                            }
                            // The share is one button beside the name: it opens the share
                            // sheet, which is how a model gets to another person.
                            FilledTonalIconButton(
                                onClick = { onShare("GLB"); onDismiss() },
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = PanelRaised,
                                    contentColor = SignalCyan
                                ),
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Outlined.IosShare, contentDescription = "Share .glb", modifier = Modifier.size(18.dp))
                            }
                            Text("Share .glb", color = SignalCyan, fontFamily = RobotoMonoFontFamily)
                        }
                    }

                    Button(
                        onClick = { onShare("OBJ"); onDismiss() },
                        colors = ButtonDefaults.buttonColors(containerColor = PanelRaised),
                        border = androidx.compose.foundation.BorderStroke(1.dp, HairlineUmber),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Wavefront 3D OBJ", color = TextPrimary, fontWeight = FontWeight.Bold)
                                Text(".obj", color = SignalCyan, fontFamily = RobotoMonoFontFamily, fontSize = 11.sp)
                            }
                            // The share is one button beside the name: it opens the share
                            // sheet, which is how a model gets to another person.
                            FilledTonalIconButton(
                                onClick = { onShare("OBJ"); onDismiss() },
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = PanelRaised,
                                    contentColor = SignalCyan
                                ),
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Outlined.IosShare, contentDescription = "Share .obj", modifier = Modifier.size(18.dp))
                            }
                            Text("Share .obj", color = SignalCyan, fontFamily = RobotoMonoFontFamily)
                        }
                    }

                    Button(
                        onClick = { onShare("PY"); onDismiss() },
                        colors = ButtonDefaults.buttonColors(containerColor = PanelRaised),
                        border = androidx.compose.foundation.BorderStroke(1.dp, HairlineUmber),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Blender Python Script", color = TextPrimary, fontWeight = FontWeight.Bold)
                                Text(".py", color = BlenderOrange, fontFamily = RobotoMonoFontFamily, fontSize = 11.sp)
                            }
                            // The share is one button beside the name: it opens the share
                            // sheet, which is how a model gets to another person.
                            FilledTonalIconButton(
                                onClick = { onShare("PY"); onDismiss() },
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = PanelRaised,
                                    contentColor = BlenderOrange
                                ),
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Outlined.IosShare, contentDescription = "Share .py", modifier = Modifier.size(18.dp))
                            }
                            Text("Share .py", color = BlenderOrange, fontFamily = RobotoMonoFontFamily)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (result != null) {
                    // Saving puts the file on the phone itself, where it can be found
                    // later and opened by anything. Sharing hands it to another app.
                    OutlinedButton(
                        onClick = { onSaveToDevice(); onDismiss() },
                        border = androidx.compose.foundation.BorderStroke(1.dp, HairlineUmber)
                    ) {
                        Icon(Icons.Outlined.SaveAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save to device", color = TextPrimary, fontSize = 12.sp)
                    }
                    Spacer(Modifier.width(8.dp))
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextFieldWithLabel(
    value: String,
    onValueChange: (String) -> Unit,
    label: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        Text(label, color = TextSecondary, fontSize = 11.sp, fontFamily = RobotoMonoFontFamily)
        Spacer(modifier = Modifier.height(4.dp))
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = TextStyle(fontSize = 14.sp, fontFamily = RobotoMonoFontFamily),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = BlenderOrange,
                unfocusedBorderColor = HairlineUmber,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

private fun providerHint(provider: AiProvider): String {
    return when (provider) {
        AiProvider.OPENAI -> "OpenAI key (starts with sk-). Model example: gpt-4o"
        AiProvider.ANTHROPIC -> "Anthropic key. Model example: claude-sonnet-5-5"
        AiProvider.GEMINI_DIRECT -> "Gemini key from Google AI Studio. Model example: gemini-2.5-flash"
        AiProvider.FREE_LLM_API -> "Your own FreeLLMAPI server. Address example: http://127.0.0.1:3001/v1, model: freellmapi/auto, key: your unified key"
        AiProvider.CUSTOM_OPENAI -> "Any OpenAI-compatible server (OpenRouter, Groq, ...). Address example: https://openrouter.ai/api/v1, then your model name and key"
        else -> ""
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApiKeyConfigurationScreen(
    viewModel: BpyViewModel,
    startProvider: AiProvider,
    onDismiss: () -> Unit
) {
    val configurable = listOf(
        AiProvider.OPENAI,
        AiProvider.ANTHROPIC,
        AiProvider.GEMINI_DIRECT,
        AiProvider.FREE_LLM_API,
        AiProvider.CUSTOM_OPENAI
    )
    // Every provider is selectable here, including the ones that need no key at all. The key and
    // model fields only appear for the ones that actually take them.
    val allProviders = AiProvider.values().toList()
    var target by remember { mutableStateOf(startProvider) }
    var keyInput by remember(target) { mutableStateOf(viewModel.getApiKeyForProvider(target)) }
    var modelInput by remember(target) { mutableStateOf(viewModel.getModelForProvider(target)) }
    var urlInput by remember(target) { mutableStateOf(viewModel.getBaseUrlForProvider(target)) }
    val showUrl = target == AiProvider.OPENAI ||
        target == AiProvider.FREE_LLM_API ||
        target == AiProvider.CUSTOM_OPENAI
    val takesKey = target in configurable

    // A full-screen destination rather than a bottom sheet. It used to be a sheet opened
    // from inside the assistant sheet: two stacked bottom sheets with the keyboard open is
    // a broken combination, and dismissing the keyboard took the whole screen down.
    //
    // The inset handling matters. `safeDrawing` covers the status bar, cutout and
    // navigation bar; consuming it stops those insets being counted a second time once
    // the keyboard is added on top.
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianGround)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .consumeWindowInsets(WindowInsets.safeDrawing)
            .imePadding()
    ) {
        // ---- top bar: back, title ----------------------------------------
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(PanelCharcoal)
                .padding(horizontal = 4.dp, vertical = 6.dp)
        ) {
            IconButton(onClick = onDismiss) {
                Icon(
                    Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Back",
                    tint = TextPrimary
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "AI PROVIDER SETTINGS",
                    color = TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = SpaceGroteskFontFamily
                )
                Text(
                    "Keys are saved only on this phone.",
                    color = TextMuted,
                    fontSize = 11.sp
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            Spacer(modifier = Modifier.height(4.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                allProviders.forEach { option ->
                    FilterChip(
                        selected = option == target,
                        onClick = { target = option },
                        label = { Text(option.displayName, fontSize = 12.sp) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (takesKey) {
                // The fields are capped. A pasted key is short, a pasted essay is a
                // mistake, and an unbounded field on a phone is a field that can be made
                // to grow until the layout gives up.
                TextFieldWithLabel(
                    value = keyInput,
                    onValueChange = { if (it.length <= MAX_KEY_CHARS) keyInput = it },
                    label = "API KEY"
                )
                TextFieldWithLabel(
                    value = modelInput,
                    onValueChange = { if (it.length <= MAX_MODEL_NAME_CHARS) modelInput = it },
                    label = "MODEL"
                )
                if (showUrl) {
                    TextFieldWithLabel(
                        value = urlInput,
                        onValueChange = { if (it.length <= MAX_URL_CHARS) urlInput = it },
                        label = "ADDRESS (BASE URL)"
                    )
                }
            } else {
                // No key needed — say so plainly instead of showing fields that do nothing.
                Text(
                    when (target) {
                        AiProvider.OFFLINE ->
                            "The offline generator needs no key and no internet. It writes a procedural script from your words using built-in templates."
                        AiProvider.GEMINI_FIREBASE ->
                            "Gemini through Firebase uses the app's own project. Nothing to enter — just pick it and generate."
                        AiProvider.AUTO ->
                            "Auto-detect uses the first provider you have configured, and falls back to Gemini through Firebase."
                        else -> "This provider does not need an API key."
                    },
                    color = TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
            }
            Text(providerHint(target), color = TextMuted, fontSize = 11.sp)

            Spacer(modifier = Modifier.height(16.dp))

            // High thinking is a quality preference, not a primary decision: it lives here
            // rather than in the assistant sheet, where it was one more thing to read past.
            val highThinking by viewModel.enableHighThinking.collectAsState()
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = PanelRaised,
                border = androidx.compose.foundation.BorderStroke(1.dp, HairlineUmber),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("High thinking", color = TextPrimary, fontSize = 13.sp)
                        Text(
                            "Slower, but plans the model more carefully.",
                            color = TextMuted,
                            fontSize = 11.sp
                        )
                    }
                    Switch(
                        checked = highThinking,
                        onCheckedChange = { viewModel.setEnableHighThinking(it) },
                        // 48dp is the Material minimum touch target.
                        modifier = Modifier.size(48.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = {
                        keyInput = ""
                        viewModel.saveAiSettings(target, "", modelInput, urlInput)
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Clear key")
                }
                Button(
                    onClick = {
                        viewModel.saveAiSettings(target, keyInput, modelInput, urlInput)
                        viewModel.setAiProvider(target)
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BlenderOrange),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Save & use", color = InkOnPigment)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text("Cancel", color = TextSecondary)
            }
        }
    }
}
