package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.neural.DeviceProfile
import com.example.neural.TripoSrEngine
import com.example.ui.BpyViewModel
import com.example.ui.theme.AtelierMotion
import com.example.ui.theme.BlenderOrange
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.PanelCharcoal
import com.example.ui.theme.PanelDeep
import com.example.ui.theme.HairlineUmber
import com.example.ui.theme.InkOnPigment
import com.example.ui.theme.RobotoMonoFontFamily
import com.example.ui.theme.SignalCyan
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarningAmber

/**
 * Model manager for on-device image to 3D: shows what this phone can handle, lets the user choose which model to
 * download (nothing is fetched automatically), pick a quality, test the device and then choose an image.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NeuralModelPanel(viewModel: BpyViewModel, onDismiss: () -> Unit) {
    val ui by viewModel.neuralUi.collectAsState()
    LaunchedEffect(Unit) { viewModel.refreshNeural() }

    val pick = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri: android.net.Uri? ->
        if (uri != null) {
            viewModel.closeNeuralPanel()
            viewModel.generateFromImage(uri)
        }
    }

    // Deleting a model throws away a multi-gigabyte download, so it asks first.
    val pendingDelete = ui.pendingDeleteId?.let { id ->
        ui.variants.firstOrNull { it.variant.id == id }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = PanelCharcoal) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp)
                .imePadding()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "On-device Image to 3D",
                    color = TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.width(8.dp))
                BetaBadge()
            }
            Text(
                "Choose the model that fits your phone. Nothing is downloaded until you tap Download.",
                color = TextSecondary, fontSize = 13.sp
            )
            Spacer(Modifier.height(14.dp))

            val d = ui.device
            if (d != null) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = PanelDeep),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, HairlineUmber),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text("Your device", color = TextPrimary, fontWeight = FontWeight.SemiBold)
                        Text(d.deviceName, color = TextSecondary, fontSize = 13.sp)
                        Text(
                            "RAM ${d.totalRamMb} MB (free now ${d.availRamMb} MB), storage free ${d.freeStorageMb} MB, " +
                                "${d.cores} cores, ${d.abi}, Android API ${d.sdk}",
                            color = TextSecondary, fontSize = 11.sp,
                            fontFamily = RobotoMonoFontFamily,
                            lineHeight = 16.sp
                        )
                        Text(
                            "Ratings below are estimates from RAM and storage, not guarantees.",
                            color = TextMuted, fontSize = 11.sp
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
            }

            Text("Quality", color = TextPrimary, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                for (q in listOf(
                    TripoSrEngine.Quality.FAST, TripoSrEngine.Quality.BALANCED,
                    TripoSrEngine.Quality.HIGH, TripoSrEngine.Quality.MAX
                )) {
                    val selected = ui.quality == q
                    val star = if (ui.recommendedQuality == q) " *" else ""
                    val base = when (q) {
                        TripoSrEngine.Quality.FAST -> "Fast"
                        TripoSrEngine.Quality.BALANCED -> "Balanced"
                        TripoSrEngine.Quality.HIGH -> "High"
                        TripoSrEngine.Quality.MAX -> "Max"
                    }
                    val label = base + star
                    if (selected) {
                        Button(
                            onClick = { viewModel.setNeuralQuality(q) },
                            modifier = Modifier.weight(1f),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = BlenderOrange)
                        ) { Text(label, fontSize = 12.sp, maxLines = 1) }
                    } else {
                        OutlinedButton(
                            onClick = { viewModel.setNeuralQuality(q) },
                            modifier = Modifier.weight(1f),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                            border = BorderStroke(1.dp, HairlineUmber)
                        ) { Text(label, fontSize = 12.sp, maxLines = 1, color = TextSecondary) }
                    }
                }
            }
            Text(
                "* = suggested for your RAM. Higher quality uses much more memory and time (grid ${ui.quality.resolution}^3).",
                color = TextMuted, fontSize = 11.sp
            )
            Spacer(Modifier.height(14.dp))

            Text("Models", color = TextPrimary, fontWeight = FontWeight.SemiBold)
            for (row in ui.variants) {
                val fitColor = when (row.assessment.fit) {
                    DeviceProfile.Fit.GOOD -> SuccessGreen
                    DeviceProfile.Fit.OK -> WarningAmber
                    DeviceProfile.Fit.RISKY -> WarningAmber
                    DeviceProfile.Fit.NO -> ErrorRed
                }
                Spacer(Modifier.height(8.dp))
                Card(
                    colors = CardDefaults.cardColors(containerColor = PanelDeep),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, if (row.active) BlenderOrange else HairlineUmber),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Row {
                            Text(row.variant.title, color = TextPrimary, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Text("about ${row.variant.approxBytes / 1_000_000} MB", color = TextSecondary, fontSize = 12.sp)
                        }
                        if (row.recommended) Text("Recommended for your phone", color = SuccessGreen, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        if (row.active) Text("In use", color = BlenderOrange, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text(row.assessment.fit.label, color = fitColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(row.assessment.reason, color = TextSecondary, fontSize = 12.sp)
                        Text(row.variant.note, color = TextMuted, fontSize = 11.sp)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (row.installed) {
                                if (!row.active) {
                                    Button(
                                        onClick = { viewModel.setActiveVariant(row.variant.id) },
                                        colors = ButtonDefaults.buttonColors(containerColor = BlenderOrange)
                                    ) { Text("Use this model", fontSize = 13.sp) }
                                }
                                OutlinedButton(
                                    onClick = { viewModel.requestDeleteVariant(row.variant.id) },
                                    enabled = !ui.busy,
                                    border = BorderStroke(1.dp, HairlineUmber)
                                ) { Text("Delete", fontSize = 13.sp, color = TextSecondary) }
                            } else if (ui.busy && ui.downloadingId == row.variant.id) {
                                OutlinedButton(
                                    onClick = { viewModel.cancelNeuralDownload() },
                                    border = BorderStroke(1.dp, BlenderOrange)
                                ) { Text("Pause", fontSize = 13.sp, color = BlenderOrange) }
                            } else {
                                Button(
                                    onClick = { viewModel.downloadVariant(row.variant.id) },
                                    enabled = !ui.busy,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (row.assessment.fit == DeviceProfile.Fit.NO) ErrorRed else BlenderOrange
                                    )
                                ) {
                                    Text(
                                        if (row.assessment.fit == DeviceProfile.Fit.NO) "Download anyway" else "Download",
                                        fontSize = 13.sp
                                    )
                                }
                            }
                        }
                        // The machine's live report sits where the finger just acted: inside
                        // the card, next to Pause, not at the bottom of the sheet.
                        if (ui.busy && ui.downloadingId == row.variant.id && ui.status.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                ui.status,
                                color = SignalCyan,
                                fontSize = 11.sp,
                                fontFamily = RobotoMonoFontFamily,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }
            }
            if (ui.status.isNotBlank() && ui.downloadingId == null) {
                Spacer(Modifier.height(8.dp))
                AnimatedContent(
                    targetState = ui.status,
                    transitionSpec = {
                        fadeIn(tween(AtelierMotion.FEEDBACK_MS, easing = AtelierMotion.Standard)) togetherWith
                            fadeOut(tween(AtelierMotion.EXIT_MS))
                    },
                    label = "neuralStatus"
                ) { line ->
                    Text(
                        line,
                        color = SignalCyan,
                        fontSize = 11.sp,
                        fontFamily = RobotoMonoFontFamily,
                        lineHeight = 16.sp
                    )
                }
            }
            Spacer(Modifier.height(14.dp))

            OutlinedButton(
                onClick = { viewModel.runNeuralBenchmark() },
                enabled = !ui.busy,
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, HairlineUmber)
            ) { Text("Test my phone (takes a few seconds)", color = TextSecondary) }
            ui.benchmark?.let {
                Text(
                    it, color = TextSecondary, fontSize = 11.sp,
                    fontFamily = RobotoMonoFontFamily, lineHeight = 16.sp,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            ui.lastRun?.let {
                Text(
                    it, color = TextMuted, fontSize = 11.sp,
                    fontFamily = RobotoMonoFontFamily, lineHeight = 16.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            Spacer(Modifier.height(14.dp))

            val anyInstalled = ui.variants.any { it.installed }
            Button(
                onClick = { pick.launch("image/*") },
                enabled = anyInstalled && !ui.busy,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = BlenderOrange)
            ) { Text(if (anyInstalled) "Choose an image" else "Download a model first") }
        }
    }

    // Confirmation before throwing away a multi-gigabyte download.
    if (pendingDelete != null) {
        AlertDialog(
            onDismissRequest = { viewModel.cancelDeleteVariant() },
            containerColor = PanelCharcoal,
            title = {
                Text(
                    "Delete ${pendingDelete.variant.title}?",
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    "This frees about ${pendingDelete.variant.approxBytes / 1_000_000} MB of phone storage. " +
                        "You will have to download it again to use it.",
                    color = TextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.deleteVariant(pendingDelete.variant.id) },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed)
                ) { Text("Delete", color = InkOnPigment) }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { viewModel.cancelDeleteVariant() },
                    border = BorderStroke(1.dp, HairlineUmber)
                ) { Text("Keep it", color = TextSecondary) }
            }
        )
    }
}

/**
 * The beta mark, in the engine badge's own language: the state colour at a 20% tint,
 * a 1dp border in the same colour, a 10sp bold mono label. Image to 3D is labelled
 * beta wherever the app offers it — a brand commitment, not decoration.
 */
@Composable
private fun BetaBadge() {
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = SignalCyan.copy(alpha = 0.2f),
        border = BorderStroke(1.dp, SignalCyan)
    ) {
        Text(
            "BETA",
            color = SignalCyan,
            fontSize = 10.sp,
            fontFamily = RobotoMonoFontFamily,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
        )
    }
}
