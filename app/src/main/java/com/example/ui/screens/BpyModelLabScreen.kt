package com.example.ui.screens

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.BpyTemplate
import com.example.engine.BpyTemplates
import com.example.ui.BpyViewModel
import com.example.ui.ViewMode
import com.example.ui.theme.*
import com.example.ui.viewer.Model3DViewer

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BpyModelLabScreen(
    viewModel: BpyViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val currentTitle by viewModel.currentTitle.collectAsState()
    val currentCode by viewModel.currentCode.collectAsState()
    val viewMode by viewModel.viewMode.collectAsState()
    val isExecuting by viewModel.isExecuting.collectAsState()
    val executionResult by viewModel.executionResult.collectAsState()
    val isWireframe by viewModel.isWireframe.collectAsState()
    val autoRotate by viewModel.autoRotate.collectAsState()
    val showAiSheet by viewModel.showAiSheet.collectAsState()
    val showTemplatesDialog by viewModel.showTemplatesDialog.collectAsState()
    val showLogsDrawer by viewModel.showLogsDrawer.collectAsState()
    val showExportDialog by viewModel.showExportDialog.collectAsState()

    Scaffold(
        modifier = modifier.fillMaxSize().background(ObsidianDark),
        containerColor = ObsidianDark,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(BlenderOrange),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "B",
                                color = Color.White,
                                fontWeight = FontWeight.Black,
                                fontSize = 16.sp,
                                fontFamily = SpaceGroteskFontFamily
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "BPy Model Lab",
                                    color = TextPrimary,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = SpaceGroteskFontFamily
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Surface(
                                    color = SlateCardBorder,
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Text(
                                        "5.3",
                                        color = NeonCyan,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = RobotoMonoFontFamily,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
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
                            tint = NeonCyan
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

                    // Templates Menu
                    IconButton(
                        onClick = { viewModel.setShowTemplatesDialog(true) },
                        modifier = Modifier.testTag("templates_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Layers,
                            contentDescription = "Templates Library",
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
                            contentDescription = "Export 3D Asset",
                            tint = TextPrimary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = SlateCard,
                    titleContentColor = TextPrimary
                )
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { viewModel.executeCurrentScript() },
                containerColor = BlenderOrange,
                contentColor = Color.White,
                icon = {
                    if (isExecuting) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp)
                        )
                    } else {
                        Icon(Icons.Default.PlayArrow, contentDescription = "Run Script")
                    }
                },
                text = {
                    Text(
                        if (isExecuting) "Executing..." else "Run Script",
                        fontWeight = FontWeight.Bold,
                        fontFamily = SpaceGroteskFontFamily
                    )
                },
                modifier = Modifier
                    .padding(bottom = 8.dp)
                    .testTag("run_script_button")
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(ObsidianDark)
        ) {
            when (viewMode) {
                ViewMode.SPLIT -> {
                    // 3D Viewport (Top half)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(0.48f)
                            .border(1.dp, SlateCardBorder)
                    ) {
                        Model3DViewer(
                            glbBase64 = executionResult?.glbBase64,
                            isWireframe = isWireframe,
                            autoRotate = autoRotate,
                            modifier = Modifier.fillMaxSize()
                        )
                        ViewportOverlayControls(
                            isWireframe = isWireframe,
                            autoRotate = autoRotate,
                            onToggleWireframe = { viewModel.toggleWireframe() },
                            onToggleAutoRotate = { viewModel.toggleAutoRotate() },
                            onShowLogs = { viewModel.setShowLogsDrawer(true) },
                            result = executionResult,
                            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
                        )
                    }

                    // Script Editor (Bottom half)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(0.52f)
                    ) {
                        ScriptEditorSection(
                            code = currentCode,
                            onCodeChange = { viewModel.updateCode(it) },
                            onInsertSnippet = { viewModel.insertSnippet(it) },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                ViewMode.CODE_ONLY -> {
                    ScriptEditorSection(
                        code = currentCode,
                        onCodeChange = { viewModel.updateCode(it) },
                        onInsertSnippet = { viewModel.insertSnippet(it) },
                        modifier = Modifier.fillMaxSize()
                    )
                }

                ViewMode.VIEWER_ONLY -> {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Model3DViewer(
                            glbBase64 = executionResult?.glbBase64,
                            isWireframe = isWireframe,
                            autoRotate = autoRotate,
                            modifier = Modifier.fillMaxSize()
                        )
                        ViewportOverlayControls(
                            isWireframe = isWireframe,
                            autoRotate = autoRotate,
                            onToggleWireframe = { viewModel.toggleWireframe() },
                            onToggleAutoRotate = { viewModel.toggleAutoRotate() },
                            onShowLogs = { viewModel.setShowLogsDrawer(true) },
                            result = executionResult,
                            modifier = Modifier.align(Alignment.TopEnd).padding(16.dp)
                        )
                    }
                }
            }
        }
    }

    // AI Assistant Bottom Sheet
    if (showAiSheet) {
        AiAssistantSheet(
            viewModel = viewModel,
            onDismiss = { viewModel.setShowAiSheet(false) }
        )
    }

    // Templates Picker Dialog
    if (showTemplatesDialog) {
        TemplatesDialog(
            onSelect = { viewModel.loadTemplate(it) },
            onDismiss = { viewModel.setShowTemplatesDialog(false) }
        )
    }

    // Logs & Console Drawer
    if (showLogsDrawer) {
        LogsBottomSheet(
            result = executionResult,
            onDismiss = { viewModel.setShowLogsDrawer(false) }
        )
    }

    // Export Dialog
    if (showExportDialog) {
        ExportDialog(
            result = executionResult,
            onShare = { format -> viewModel.shareModelFile(context, format) },
            onDismiss = { viewModel.setShowExportDialog(false) }
        )
    }
}

@Composable
fun ViewportOverlayControls(
    isWireframe: Boolean,
    autoRotate: Boolean,
    onToggleWireframe: () -> Unit,
    onToggleAutoRotate: () -> Unit,
    onShowLogs: () -> Unit,
    result: com.example.data.model.ExecutionResult?,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End
    ) {
        // Quick metrics chip
        result?.let { res ->
            Surface(
                color = SlateCard.copy(alpha = 0.88f),
                shape = RoundedCornerShape(8.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, SlateCardBorder),
                modifier = Modifier.padding(bottom = 6.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (res.success) SuccessGreen else ErrorRed)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        "${res.vertexCount}v • ${res.faceCount}f • ${res.executionTimeMs}ms",
                        color = TextSecondary,
                        fontSize = 11.sp,
                        fontFamily = RobotoMonoFontFamily
                    )
                }
            }
        }

        // Control Buttons Row
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilledTonalIconButton(
                onClick = onToggleWireframe,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = if (isWireframe) BlenderOrange else SlateCard.copy(alpha = 0.9f),
                    contentColor = if (isWireframe) Color.White else TextPrimary
                ),
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    Icons.Outlined.Grid4x4,
                    contentDescription = "Wireframe Toggle",
                    modifier = Modifier.size(18.dp)
                )
            }

            FilledTonalIconButton(
                onClick = onToggleAutoRotate,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = if (autoRotate) NeonCyanDark else SlateCard.copy(alpha = 0.9f),
                    contentColor = if (autoRotate) Color.White else TextPrimary
                ),
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    Icons.Outlined.RotateRight,
                    contentDescription = "Auto Rotate",
                    modifier = Modifier.size(18.dp)
                )
            }

            FilledTonalIconButton(
                onClick = onShowLogs,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = SlateCard.copy(alpha = 0.9f),
                    contentColor = TextPrimary
                ),
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    Icons.Outlined.Terminal,
                    contentDescription = "Console Logs",
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun ScriptEditorSection(
    code: String,
    onCodeChange: (String) -> Unit,
    onInsertSnippet: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(EditorBackground)
            .fillMaxSize()
    ) {
        // Quick Accessory Toolbar for Mobile Coding
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .background(SlateCard)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val snippets = listOf(
                "bpy." to "bpy.",
                "ops.mesh." to "bpy.ops.mesh.",
                "primitive_cube" to "bpy.ops.mesh.primitive_cube_add(size=2.0, location=(0, 0, 0))",
                "primitive_cylinder" to "bpy.ops.mesh.primitive_cylinder_add(radius=1.0, depth=2.0)",
                "primitive_sphere" to "bpy.ops.mesh.primitive_uv_sphere_add(radius=1.0)",
                "for i in range" to "for i in range(8):\n    ",
                "math.cos" to "math.cos()",
                "math.sin" to "math.sin()",
                "TAB" to "    ",
                "(" to "(",
                ")" to ")",
                "=" to " = ",
                ":" to ":\n    "
            )

            items(snippets) { (label, snippet) ->
                Surface(
                    onClick = { onInsertSnippet(snippet) },
                    shape = RoundedCornerShape(6.dp),
                    color = SlateCardElevated,
                    border = androidx.compose.foundation.BorderStroke(1.dp, SlateCardBorder)
                ) {
                    Text(
                        label,
                        color = NeonCyan,
                        fontSize = 11.sp,
                        fontFamily = RobotoMonoFontFamily,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }

        // Code Area with Line Numbers
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp)
        ) {
            val lines = code.lines()
            val lineCount = maxOf(lines.size, 1)

            // Line numbers column
            Column(
                modifier = Modifier
                    .width(32.dp)
                    .padding(end = 6.dp),
                horizontalAlignment = Alignment.End
            ) {
                for (i in 1..minOf(lineCount, 120)) {
                    Text(
                        "$i",
                        color = EditorLineNumber,
                        fontSize = 12.sp,
                        fontFamily = RobotoMonoFontFamily,
                        lineHeight = 18.sp
                    )
                }
            }

            // Divider
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(1.dp)
                    .background(SlateCardBorder)
            )

            // Code Text Field
            BasicTextField(
                value = code,
                onValueChange = onCodeChange,
                textStyle = TextStyle(
                    color = TextPrimary,
                    fontSize = 12.sp,
                    fontFamily = RobotoMonoFontFamily,
                    lineHeight = 18.sp
                ),
                cursorBrush = SolidColor(BlenderOrange),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 8.dp)
                    .verticalScroll(rememberScrollState())
                    .testTag("code_editor_input")
            )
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
    val enableHighThinking by viewModel.enableHighThinking.collectAsState()
    var promptText by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = SlateCard,
        dragHandle = { BottomSheetDefaults.DragHandle(color = TextSecondary) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .navigationBarsPadding()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = BlenderOrange)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    "Gemini BPy Assistant",
                    color = TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = SpaceGroteskFontFamily
                )
                Spacer(modifier = Modifier.weight(1f))
                Surface(
                    color = if (enableHighThinking) BlenderOrange.copy(alpha = 0.2f) else SlateCardBorder,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            "High Thinking",
                            color = if (enableHighThinking) BlenderOrange else TextSecondary,
                            fontSize = 10.sp,
                            fontFamily = RobotoMonoFontFamily
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Switch(
                            checked = enableHighThinking,
                            onCheckedChange = { viewModel.setEnableHighThinking(it) },
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Quick suggestion chips
            Text("Sample Prompts:", color = TextSecondary, fontSize = 12.sp)
            Spacer(modifier = Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val suggestions = listOf(
                    "Medieval castle with spiral tower",
                    "Procedural sci-fi hover drone",
                    "Roblox warrior armor & helmet",
                    "Low-poly sport car with wheels",
                    "Stylized pine tree cluster",
                    "Parametric Mobius Klein ring"
                )
                items(suggestions) { s ->
                    SuggestionChip(
                        onClick = { promptText = s },
                        label = { Text(s, fontSize = 11.sp, color = TextPrimary) },
                        colors = SuggestionChipDefaults.suggestionChipColors(containerColor = SlateCardElevated),
                        border = SuggestionChipDefaults.suggestionChipBorder(true, borderColor = SlateCardBorder)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = promptText,
                onValueChange = { promptText = it },
                placeholder = { Text("Describe the 3D model you want to generate in BPY...", color = TextMuted) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = BlenderOrange,
                    unfocusedBorderColor = SlateCardBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(100.dp)
                    .testTag("ai_prompt_input")
            )

            Spacer(modifier = Modifier.height(12.dp))

            if (isAiThinking) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EditorBackground, RoundedCornerShape(8.dp))
                        .padding(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            color = NeonCyan,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "gemini-4-argon Thinking Level: HIGH",
                            color = NeonCyan,
                            fontSize = 11.sp,
                            fontFamily = RobotoMonoFontFamily
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    for (log in thinkingLogs) {
                        Text("• $log", color = TextSecondary, fontSize = 11.sp, fontFamily = RobotoMonoFontFamily)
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
                Text(
                    if (isAiThinking) "Formulating 3D Geometry..." else "Generate & Run BPY Script",
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun TemplatesDialog(
    onSelect: (BpyTemplate) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SlateCard,
        title = {
            Text(
                "Script Templates Library",
                color = TextPrimary,
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 400.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(BpyTemplates.list) { template ->
                    Surface(
                        onClick = { onSelect(template) },
                        shape = RoundedCornerShape(8.dp),
                        color = SlateCardElevated,
                        border = androidx.compose.foundation.BorderStroke(1.dp, SlateCardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    template.title,
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                                Spacer(modifier = Modifier.weight(1f))
                                Surface(
                                    color = SlateCardBorder,
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Text(
                                        template.category,
                                        color = NeonCyan,
                                        fontSize = 10.sp,
                                        fontFamily = RobotoMonoFontFamily,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                template.description,
                                color = TextSecondary,
                                fontSize = 12.sp,
                                maxLines = 2
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = BlenderOrange)
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogsBottomSheet(
    result: com.example.data.model.ExecutionResult?,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = SlateCard
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
                .navigationBarsPadding()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Terminal, contentDescription = null, tint = NeonCyan)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    "Execution Diagnostics & Logs",
                    color = TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = SpaceGroteskFontFamily
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                color = EditorBackground,
                shape = RoundedCornerShape(8.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, SlateCardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(240.dp)
            ) {
                LazyColumn(modifier = Modifier.padding(12.dp)) {
                    val logs = result?.logs ?: listOf("No execution logs recorded yet.")
                    items(logs) { log ->
                        val isErr = log.startsWith("ERROR")
                        val isStdout = log.startsWith("[stdout]")
                        Text(
                            log,
                            color = when {
                                isErr -> ErrorRed
                                isStdout -> NeonCyan
                                else -> TextSecondary
                            },
                            fontSize = 11.sp,
                            fontFamily = RobotoMonoFontFamily,
                            lineHeight = 16.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ExportDialog(
    result: com.example.data.model.ExecutionResult?,
    onShare: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SlateCard,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.FileDownload, contentDescription = null, tint = BlenderOrange)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    "Export 3D Model",
                    color = TextPrimary,
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Choose export format to share or import into Roblox Studio, Blender Desktop, or 3D engines:",
                    color = TextSecondary,
                    fontSize = 13.sp
                )

                // GLB Export Button
                Button(
                    onClick = { onShare("GLB"); onDismiss() },
                    colors = ButtonDefaults.buttonColors(containerColor = SlateCardElevated),
                    border = androidx.compose.foundation.BorderStroke(1.dp, SlateCardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("GLB / glTF 2.0 Binary", color = TextPrimary, fontWeight = FontWeight.Bold)
                        Text(".glb", color = NeonCyan, fontFamily = RobotoMonoFontFamily)
                    }
                }

                // OBJ Export Button
                Button(
                    onClick = { onShare("OBJ"); onDismiss() },
                    colors = ButtonDefaults.buttonColors(containerColor = SlateCardElevated),
                    border = androidx.compose.foundation.BorderStroke(1.dp, SlateCardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Wavefront 3D OBJ", color = TextPrimary, fontWeight = FontWeight.Bold)
                        Text(".obj", color = NeonCyan, fontFamily = RobotoMonoFontFamily)
                    }
                }

                // Python Script Export
                Button(
                    onClick = { onShare("PY"); onDismiss() },
                    colors = ButtonDefaults.buttonColors(containerColor = SlateCardElevated),
                    border = androidx.compose.foundation.BorderStroke(1.dp, SlateCardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Blender Python Script", color = TextPrimary, fontWeight = FontWeight.Bold)
                        Text(".py", color = BlenderOrange, fontFamily = RobotoMonoFontFamily)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextSecondary)
            }
        }
    )
}
