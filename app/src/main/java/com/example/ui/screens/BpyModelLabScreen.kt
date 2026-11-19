package com.example.ui.screens

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.outlined.RotateRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.AiProvider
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
    val isNativeAvailable = viewModel.isNativeAvailable
    val executionStatus by viewModel.executionStatus.collectAsState()
    val canFallbackToPreview by viewModel.canFallbackToPreview.collectAsState()

    Scaffold(
        modifier = modifier.fillMaxSize().background(ObsidianDark),
        containerColor = ObsidianDark,
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { viewModel.setShowLibraryPanel(true) }
                    ) {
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
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = SpaceGroteskFontFamily
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Surface(
                                    color = if (isNativeAvailable) NeonCyan.copy(alpha = 0.2f) else BlenderOrange.copy(alpha = 0.2f),
                                    shape = RoundedCornerShape(4.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, if (isNativeAvailable) NeonCyan else BlenderOrange)
                                ) {
                                    Text(
                                        text = if (isNativeAvailable) "REAL 5.3" else "PREVIEW",
                                        color = if (isNativeAvailable) NeonCyan else BlenderOrange,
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
                            tint = NeonCyan
                        )
                    }

                    // Roblox Prep Pipeline
                    IconButton(
                        onClick = { viewModel.setShowRobloxPanel(true) },
                        modifier = Modifier.testTag("roblox_panel_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.ViewInAr,
                            contentDescription = "Roblox Pipeline",
                            tint = TextPrimary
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
            if (isExecuting) {
                ExtendedFloatingActionButton(
                    onClick = { viewModel.cancelExecution() },
                    containerColor = Color.Red,
                    contentColor = Color.White,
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
                    contentColor = Color.White,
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
                            meshJson = executionResult?.meshJson,
                            glbBase64 = executionResult?.glbBase64,
                            isWireframe = isWireframe,
                            autoRotate = autoRotate,
                            showGrid = showGrid,
                            showReferenceDummy = showRefDummy,
                            cameraPreset = cameraPreset,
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
                            meshJson = executionResult?.meshJson,
                            glbBase64 = executionResult?.glbBase64,
                            isWireframe = isWireframe,
                            autoRotate = autoRotate,
                            showGrid = showGrid,
                            showReferenceDummy = showRefDummy,
                            cameraPreset = cameraPreset,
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
                            modifier = Modifier.align(Alignment.TopEnd).padding(16.dp)
                        )
                    }
                }
            }
        }
    }

    // Panels
    if (showNeuralPanel) {
        NeuralModelPanel(
            viewModel = viewModel,
            onDismiss = { viewModel.closeNeuralPanel() }
        )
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
            onDismiss = { viewModel.setShowExportDialog(false) }
        )
    }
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
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Camera Presets Row
        Surface(
            color = SlateCard.copy(alpha = 0.9f),
            shape = RoundedCornerShape(8.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, SlateCardBorder)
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
                        fontSize = 10.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        fontFamily = RobotoMonoFontFamily,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (isSelected) SlateCardElevated else Color.Transparent)
                            .clickable { onSelectPreset(key) }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                }
            }
        }

        // Action Buttons Row
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            // Reference Dummy Figure (Roblox Scale dummy)
            FilledTonalIconButton(
                onClick = onToggleRefDummy,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = if (showRefDummy) NeonCyanDark else SlateCard.copy(alpha = 0.9f),
                    contentColor = if (showRefDummy) Color.White else TextPrimary
                ),
                modifier = Modifier.size(34.dp)
            ) {
                Icon(Icons.Outlined.Person, contentDescription = "Reference Dummy", modifier = Modifier.size(16.dp))
            }

            // Ground Grid Toggle
            FilledTonalIconButton(
                onClick = onToggleGrid,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = if (showGrid) SlateCardElevated else SlateCard.copy(alpha = 0.6f),
                    contentColor = if (showGrid) NeonCyan else TextMuted
                ),
                modifier = Modifier.size(34.dp)
            ) {
                Icon(Icons.Outlined.GridOn, contentDescription = "Grid", modifier = Modifier.size(16.dp))
            }

            // Wireframe Toggle
            FilledTonalIconButton(
                onClick = onToggleWireframe,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = if (isWireframe) BlenderOrange else SlateCard.copy(alpha = 0.9f),
                    contentColor = if (isWireframe) Color.White else TextPrimary
                ),
                modifier = Modifier.size(34.dp)
            ) {
                Icon(Icons.Outlined.Grid4x4, contentDescription = "Wireframe", modifier = Modifier.size(16.dp))
            }

            // Auto-Rotate Toggle
            FilledTonalIconButton(
                onClick = onToggleAutoRotate,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = if (autoRotate) NeonCyanDark else SlateCard.copy(alpha = 0.9f),
                    contentColor = if (autoRotate) Color.White else TextPrimary
                ),
                modifier = Modifier.size(34.dp)
            ) {
                Icon(Icons.AutoMirrored.Outlined.RotateRight, contentDescription = "Auto Rotate", modifier = Modifier.size(16.dp))
            }

            // Console Logs
            FilledTonalIconButton(
                onClick = onShowLogs,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = SlateCard.copy(alpha = 0.9f),
                    contentColor = TextPrimary
                ),
                modifier = Modifier.size(34.dp)
            ) {
                Icon(Icons.Outlined.Terminal, contentDescription = "Logs", modifier = Modifier.size(16.dp))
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
                "primitive_cube" to "bpy.ops.mesh.primitive_cube_add(size=2.0, location=(0, 0, 1.0))",
                "primitive_cylinder" to "bpy.ops.mesh.primitive_cylinder_add(radius=0.4, depth=1.4, location=(0, 0, 0.7))",
                "primitive_cone" to "bpy.ops.mesh.primitive_cone_add(radius1=0.8, radius2=0.2, depth=1.0, location=(0, 0, 1.2))",
                "primitive_sphere" to "bpy.ops.mesh.primitive_uv_sphere_add(radius=1.0, location=(0, 0, 1.0))",
                "primitive_torus" to "bpy.ops.mesh.primitive_torus_add(major_radius=1.2, minor_radius=0.25, location=(0, 0, 1.2))",
                "bottle_body" to "bpy.ops.mesh.primitive_cylinder_add(vertices=24, radius=0.4, depth=1.3, location=(0, 0, 0.95))",
                "bottle_shoulder" to "bpy.ops.mesh.primitive_cone_add(vertices=24, radius1=0.4, radius2=0.15, depth=0.6, location=(0, 0, 1.9))",
                "from_pydata" to "mesh = bpy.data.meshes.new(\"Mesh\")\nmesh.from_pydata(vertices, [], faces)",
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

        // Code Editor
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp)
        ) {
            val lines = code.lines()
            val lineCount = maxOf(lines.size, 1)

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

            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(1.dp)
                    .background(SlateCardBorder)
            )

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
        containerColor = SlateCard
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
                color = if (enabled) BlenderOrange.copy(alpha = 0.2f) else SlateCardElevated,
                border = androidx.compose.foundation.BorderStroke(1.dp, if (enabled) BlenderOrange else SlateCardBorder),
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
                            color = if (bakeColors) SlateCardBorder else SlateCardElevated,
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
                            color = if (placeOnGround) SlateCardBorder else SlateCardElevated,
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
                        colors = ButtonDefaults.buttonColors(containerColor = SlateCardElevated),
                        border = androidx.compose.foundation.BorderStroke(1.dp, SlateCardBorder),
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScriptLibrarySheet(
    viewModel: BpyViewModel,
    onDismiss: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val savedScripts by viewModel.savedScripts.collectAsState()
    var saveName by remember { mutableStateOf("") }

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
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = SlateCard,
                contentColor = BlenderOrange
            ) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Templates (${BpyTemplates.list.size})") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Saved (${savedScripts.size})") })
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (selectedTab == 0) {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(BpyTemplates.list) { template ->
                        Surface(
                            onClick = {
                                viewModel.loadTemplate(template)
                                onDismiss()
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = SlateCardElevated,
                            border = androidx.compose.foundation.BorderStroke(1.dp, SlateCardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(template.title, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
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
                                Text(template.description, color = TextSecondary, fontSize = 12.sp, maxLines = 2)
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
                        onValueChange = { saveName = it },
                        placeholder = { Text("Save current as...", fontSize = 12.sp) },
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
                    Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        Text("No saved scripts yet.", color = TextMuted)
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
                                color = SlateCardElevated,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.title, color = TextPrimary, fontWeight = FontWeight.Bold)
                                        Text("${item.code.lines().size} lines", color = TextSecondary, fontSize = 11.sp)
                                    }
                                    IconButton(onClick = { viewModel.deleteScript(item) }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = TextMuted)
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
    val enableHighThinking by viewModel.enableHighThinking.collectAsState()
    val currentProvider by viewModel.currentAiProvider.collectAsState()
    var promptText by remember { mutableStateOf("") }
    val providers = AiProvider.values().map { it to it.displayName }

    var expanded by remember { mutableStateOf(false) }
    var showApiKeySheet by remember { mutableStateOf(false) }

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
                    "AI BPy Assistant",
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ExpandedBox(
                    text = currentProvider.displayName,
                    on_click = { expanded = true },
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = { showApiKeySheet = true },
                    modifier = Modifier.weight(1f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, BlenderOrange),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = BlenderOrange)
                ) {
                    Text("API Key", color = BlenderOrange)
                }
            }

            val pickImage = androidx.activity.compose.rememberLauncherForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts.GetContent()
            ) { picked: android.net.Uri? ->
                if (picked != null) viewModel.generateFromImage(picked)
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = {
                    if (viewModel.neuralReady()) pickImage.launch("image/*") else viewModel.openNeuralPanel()
                },
                modifier = Modifier.fillMaxWidth(),
                border = androidx.compose.foundation.BorderStroke(1.dp, BlenderOrange),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = BlenderOrange)
            ) {
                Text("Image to 3D (on-device TripoSR, beta)", color = BlenderOrange)
            }
            androidx.compose.material3.TextButton(
                onClick = { viewModel.openNeuralPanel() },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Manage image models (download, device check)", color = TextSecondary)
            }

            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                providers.forEach { (provider, label) ->
                    val isAvailable = viewModel.isProviderReady(provider)
                    DropdownMenuItem(
                        onClick = {
                            viewModel.setAiProvider(provider)
                            expanded = false
                        },
                        text = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(label, modifier = Modifier.weight(1f))
                                if (provider != AiProvider.AUTO && !isAvailable) {
                                    Text("(needs key)", color = TextMuted, fontSize = 12.sp)
                                } else if (provider == AiProvider.AUTO) {
                                    Text("→", color = NeonCyan)
                                }
                            }
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Suggestions
            Text("Sample Prompts:", color = TextSecondary, fontSize = 12.sp)
            Spacer(modifier = Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val suggestions = listOf(
                    "Faceted twisted lantern",
                    "Medieval castle with spiral tower",
                    "Procedural sci-fi hover drone",
                    "Roblox warrior armor & helmet",
                    "Low-poly sport car with wheels",
                    "Stylized pine tree cluster"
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

            TextFieldWithLabel(
                value = promptText,
                onValueChange = { promptText = it },
                label = "3D Model Description"
            )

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
                            thinkingLogs.firstOrNull()?.takeIf { it.startsWith("🤖") }?.substringAfter("🤖 Provider: ")?.substringBefore("|")?.trim()
                                ?: "Generating...",
                            color = NeonCyan,
                            fontSize = 11.sp,
                            fontFamily = RobotoMonoFontFamily
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    for (log in thinkingLogs.takeLast(14)) {
                        Text(
                            "• " + log.removePrefix("~"),
                            color = TextSecondary,
                            fontSize = 11.sp,
                            fontFamily = RobotoMonoFontFamily
                        )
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

    if (showApiKeySheet) {
        ApiKeyConfigurationSheet(
            viewModel = viewModel,
            startProvider = currentProvider,
            onDismiss = { showApiKeySheet = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogsBottomSheet(
    result: com.example.data.model.ExecutionResult?,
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
                Spacer(modifier = Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedIconButton(
                        onClick = {
                            clipboard.setText(androidx.compose.ui.text.AnnotatedString(fullLogs))
                            android.widget.Toast.makeText(context, "Full logs copied!", android.widget.Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Copy all logs", tint = NeonCyan, modifier = Modifier.size(18.dp))
                    }
                    OutlinedIconButton(
                        onClick = {
                            clipboard.setText(androidx.compose.ui.text.AnnotatedString(errorLogs))
                            android.widget.Toast.makeText(context, "Error logs copied!", android.widget.Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Default.BugReport, contentDescription = "Copy errors only", tint = ErrorRed, modifier = Modifier.size(18.dp))
                    }
                }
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
                        val isErr = log.startsWith("ERROR") || log.contains("Error") || log.contains("Exception")
                        val isStdout = log.startsWith("[stdout]")
                        val isStderr = log.startsWith("[stderr]")
                        Text(
                            log,
                            color = when {
                                isErr || isStderr -> ErrorRed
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

            if (canFallbackToPreview) {
                Spacer(modifier = Modifier.height(14.dp))
                Button(
                    onClick = onRunPreview,
                    colors = ButtonDefaults.buttonColors(containerColor = BlenderOrange),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("run_preview_mode_button")
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Run in Preview Mode (Approximate)", color = Color.White, fontWeight = FontWeight.Bold)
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpandedBox(
    text: String,
    on_click: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .border(1.dp, BlenderOrange, RoundedCornerShape(8.dp))
            .clickable { on_click() }
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(text, color = BlenderOrange, fontFamily = RobotoMonoFontFamily, fontSize = 12.sp)
    }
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
                unfocusedBorderColor = SlateCardBorder,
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
        AiProvider.FREE_LLM_API -> "Your own FreeLLMAPI server. Address example: http://127.0.0.1:3001/v1 , model: freellmapi/auto , key: your unified key"
        AiProvider.CUSTOM_OPENAI -> "Any OpenAI-compatible server (OpenRouter, Groq, ...). Address example: https://openrouter.ai/api/v1 , then your model name and key"
        else -> ""
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApiKeyConfigurationSheet(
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
    var target by remember { mutableStateOf(if (startProvider in configurable) startProvider else AiProvider.OPENAI) }
    var keyInput by remember(target) { mutableStateOf(viewModel.getApiKeyForProvider(target)) }
    var modelInput by remember(target) { mutableStateOf(viewModel.getModelForProvider(target)) }
    var urlInput by remember(target) { mutableStateOf(viewModel.getBaseUrlForProvider(target)) }
    val showUrl = target == AiProvider.OPENAI ||
        target == AiProvider.FREE_LLM_API ||
        target == AiProvider.CUSTOM_OPENAI

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = SlateCard,
        dragHandle = { BottomSheetDefaults.DragHandle(color = TextSecondary) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(20.dp)
                .navigationBarsPadding()
        ) {
            Text(
                "AI Provider Settings",
                color = TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = SpaceGroteskFontFamily
            )
            Text(
                "Keys are saved only on this phone.",
                color = TextSecondary,
                fontSize = 12.sp,
                fontFamily = RobotoMonoFontFamily
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                configurable.forEach { option ->
                    FilterChip(
                        selected = option == target,
                        onClick = { target = option },
                        label = { Text(option.displayName, fontSize = 12.sp) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            TextFieldWithLabel(
                value = keyInput,
                onValueChange = { keyInput = it },
                label = "API KEY"
            )
            TextFieldWithLabel(
                value = modelInput,
                onValueChange = { modelInput = it },
                label = "MODEL"
            )
            if (showUrl) {
                TextFieldWithLabel(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    label = "ADDRESS (BASE URL)"
                )
            }
            Text(providerHint(target), color = TextMuted, fontSize = 11.sp)

            Spacer(modifier = Modifier.height(20.dp))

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
                    Text("Save & use", color = Color.White)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text("Cancel", color = TextSecondary)
            }
        }
    }
}
