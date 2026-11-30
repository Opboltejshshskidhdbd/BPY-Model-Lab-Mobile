package com.example.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import com.example.ui.theme.AtelierMotion
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.example.neural.TripoSrEngine
import com.example.ui.BpyViewModel
import com.example.ui.theme.EditorBackground
import com.example.ui.theme.HairlineUmber
import com.example.ui.theme.InkOnPigment
import com.example.ui.theme.PanelCharcoal
import com.example.ui.theme.BlenderOrange
import com.example.ui.theme.RobotoMonoFontFamily
import com.example.ui.theme.SignalCyan
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarningAmber

/**
 * **The Darkroom** — the Photo → 3D surface.
 *
 * The photograph is the subject: it occupies the largest plane on the screen, treated
 * like a plate in a darkroom. Everything the machine knows — which model, which quality,
 * what the last run produced — is a caption rail beneath it, not a modal and not a
 * separate destination. Choosing a photo replaces the plate in place.
 */
@Composable
fun PhotoTo3DScreen(viewModel: BpyViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val neuralUi by viewModel.neuralUi.collectAsState()
    val isExecuting by viewModel.isExecuting.collectAsState()
    var photoUri by remember { mutableStateOf<Uri?>(null) }

    val pickImage = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri -> if (uri != null) photoUri = uri }

    val activeVariant = neuralUi.variants.firstOrNull { it.active }
    val anyInstalled = neuralUi.variants.any { it.installed }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(com.example.ui.theme.ObsidianGround)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // ---- top bar: back, title, model manager -----------------------
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(PanelCharcoal)
                .padding(horizontal = 4.dp, vertical = 6.dp)
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Back",
                    tint = TextPrimary
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "PHOTO → 3D",
                        color = TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = SpaceGroteskFontFamily
                    )
                    Spacer(Modifier.width(8.dp))
                    BetaBadge()
                }
                Text(
                    "Runs entirely on this phone",
                    color = TextMuted,
                    fontSize = 11.sp
                )
            }
            IconButton(onClick = { viewModel.openNeuralPanel() }) {
                Icon(
                    Icons.Outlined.Tune,
                    contentDescription = "Model manager",
                    tint = TextSecondary
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .imePadding()
        ) {
            // ---- THE PLATE ----------------------------------------------
            Plate(
                photoUri = photoUri,
                context = context,
                onChoose = { pickImage.launch("image/*") }
            )

            Spacer(Modifier.height(16.dp))

            // ---- CAPTION RAIL --------------------------------------------
            CaptionRail(
                modelName = activeVariant?.variant?.title ?: "No model installed",
                fitLabel = activeVariant?.assessment?.fit?.label,
                qualityLabel = neuralUi.quality.label,
                lastRun = neuralUi.lastRun,
                status = neuralUi.status
            )

            Spacer(Modifier.height(18.dp))

            // ---- QUALITY --------------------------------------------------
            Text(
                "QUALITY",
                color = TextMuted,
                fontSize = 10.sp,
                fontFamily = RobotoMonoFontFamily,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (q in listOf(
                    TripoSrEngine.Quality.FAST, TripoSrEngine.Quality.BALANCED,
                    TripoSrEngine.Quality.HIGH, TripoSrEngine.Quality.MAX
                )) {
                    val selected = neuralUi.quality == q
                    if (selected) {
                        Button(
                            onClick = { viewModel.setNeuralQuality(q) },
                            modifier = Modifier.weight(1f),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                horizontal = 2.dp, vertical = 8.dp
                            ),
                            colors = ButtonDefaults.buttonColors(containerColor = BlenderOrange)
                        ) {
                            Text(
                                q.label,
                                fontSize = 11.sp,
                                maxLines = 1,
                                color = InkOnPigment,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    } else {
                        OutlinedButton(
                            onClick = { viewModel.setNeuralQuality(q) },
                            modifier = Modifier.weight(1f),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                horizontal = 2.dp, vertical = 8.dp
                            ),
                            border = BorderStroke(1.dp, HairlineUmber)
                        ) {
                            Text(
                                q.label,
                                fontSize = 11.sp,
                                maxLines = 1,
                                color = TextSecondary
                            )
                        }
                    }
                }
            }
            if (neuralUi.quality == neuralUi.recommendedQuality) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "Suggested for this phone.",
                    color = SuccessGreen,
                    fontSize = 11.sp
                )
            }

            Spacer(Modifier.height(22.dp))

            // ---- THE ONE ACTION -------------------------------------------
            if (photoUri == null) {
                Button(
                    onClick = { pickImage.launch("image/*") },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = BlenderOrange)
                ) {
                    Text(
                        "Choose a photo",
                        color = InkOnPigment,
                        fontWeight = FontWeight.Bold
                    )
                }
            } else {
                Button(
                    onClick = {
                        photoUri?.let { uri ->
                            viewModel.closePhotoSurface()
                            viewModel.generateFromImage(uri)
                        }
                    },
                    enabled = anyInstalled && !isExecuting,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = BlenderOrange)
                ) {
                    Text(
                        when {
                            !anyInstalled -> "Download a model first"
                            isExecuting -> "Machine is busy"
                            else -> "Generate model"
                        },
                        color = InkOnPigment,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            if (photoUri != null && !anyInstalled) {
                Text(
                    "The model runs on this phone, so it has to be downloaded once. " +
                        "The manager checks whether your phone can handle it first.",
                    color = WarningAmber,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { viewModel.openNeuralPanel() },
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, HairlineUmber)
                ) {
                    Text("Open the model manager", color = TextSecondary)
                }
            }
            if (photoUri != null && isExecuting) {
                Spacer(Modifier.height(10.dp))
                Text(
                    "The machine is already working on this phone. One job at a time — " +
                        "its result will be waiting in the viewport.",
                    color = SignalCyan,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    fontFamily = RobotoMonoFontFamily
                )
            }

            Spacer(Modifier.height(14.dp))

            Text(
                "One clear subject on a plain background gives the best result. " +
                    "The photo never leaves your phone.",
                color = TextMuted,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )

            Spacer(Modifier.height(20.dp))
        }
    }
}

/**
 * The plate: the largest plane on the surface. It holds the photograph once one is
 * chosen, and reads as an empty darkroom plate before that.
 */
@Composable
private fun Plate(
    photoUri: Uri?,
    context: Context,
    onChoose: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = EditorBackground,
        border = BorderStroke(1.dp, HairlineUmber),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 240.dp, max = 420.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (photoUri == null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "PLATE EMPTY",
                        color = TextMuted,
                        fontSize = 10.sp,
                        fontFamily = RobotoMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Spacer(Modifier.height(12.dp))
                    Icon(
                        Icons.Outlined.Image,
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier.size(36.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "No photograph yet",
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Pick one object, lit plainly, on an uncluttered background.",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        modifier = Modifier.padding(horizontal = 32.dp)
                    )
                    Spacer(Modifier.height(16.dp))
                    OutlinedButton(
                        onClick = onChoose,
                        border = BorderStroke(1.dp, HairlineUmber)
                    ) {
                        Text("Browse", color = TextSecondary)
                    }
                }
            } else {
                // Decode off the composition thread and downscale: a full-size photo in memory
                // on a phone is a fast way to an OutOfMemoryError.
                val bitmap by produceState<Bitmap?>(initialValue = null, photoUri) {
                    value = loadPlateBitmap(context, photoUri)
                }
                val loaded = bitmap
                if (loaded == null) {
                    CircularProgressPlaceholder()
                } else {
                    // The plate filling is the moment the photograph becomes the subject of
                    // this surface, so it arrives rather than appears.
                    AnimatedContent(
                        targetState = loaded,
                        transitionSpec = {
                            (
                                fadeIn(tween(AtelierMotion.ARRIVAL_MS, easing = AtelierMotion.Arrival)) +
                                    slideInVertically(
                                        tween(AtelierMotion.ARRIVAL_MS, easing = AtelierMotion.Arrival)
                                    ) { it / 24 }
                                ) togetherWith fadeOut(tween(AtelierMotion.EXIT_MS))
                        },
                        label = "plate"
                    ) { image ->
                        Image(
                            bitmap = image.asImageBitmap(),
                            contentDescription = "Selected photograph",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CircularProgressPlaceholder() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.material3.CircularProgressIndicator(
            color = SignalCyan,
            strokeWidth = 2.dp,
            modifier = Modifier.size(22.dp)
        )
    }
}

/** Decodes the photo at a sane size for a plate, never at full resolution. */
private fun loadPlateBitmap(context: Context, uri: Uri): Bitmap? = try {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, bounds)
    }
    var sample = 1
    while (bounds.outWidth / sample > 1400 || bounds.outHeight / sample > 1400) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, opts)
    }
} catch (_: Throwable) {
    null
}

/**
 * The caption rail: what the machine knows, set in the machine's voice. It is the same
 * monospace the logs use, because it is the same kind of information.
 */
@Composable
private fun CaptionRail(
    modelName: String,
    fitLabel: String?,
    qualityLabel: String,
    lastRun: String?,
    status: String
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = PanelCharcoal,
        border = BorderStroke(1.dp, HairlineUmber),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                "CAPTION",
                color = TextMuted,
                fontSize = 10.sp,
                fontFamily = RobotoMonoFontFamily,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
            Spacer(Modifier.height(10.dp))
            CaptionLine("model", modelName)
            CaptionLine("quality", qualityLabel)
            if (fitLabel != null) CaptionLine("fit", fitLabel)
            if (!lastRun.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "LAST DEVELOPMENT",
                    color = SuccessGreen,
                    fontSize = 10.sp,
                    fontFamily = RobotoMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    lastRun,
                    color = TextMuted,
                    fontSize = 11.sp,
                    fontFamily = RobotoMonoFontFamily,
                    lineHeight = 16.sp
                )
            }
            if (status.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    status,
                    color = SignalCyan,
                    fontSize = 11.sp,
                    fontFamily = RobotoMonoFontFamily,
                    lineHeight = 16.sp
                )
            }
        }
    }
}

@Composable
private fun CaptionLine(key: String, value: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(vertical = 2.dp)
    ) {
        Text(
            key,
            color = TextMuted,
            fontSize = 12.sp,
            fontFamily = RobotoMonoFontFamily,
            modifier = Modifier.width(64.dp)
        )
        Text(
            value,
            color = TextPrimary,
            fontSize = 12.sp,
            fontFamily = RobotoMonoFontFamily,
            maxLines = 1
        )
    }
}

/**
 * The beta mark. Image to 3D is labelled beta wherever the app offers it — a brand
 * commitment, stated in the engine badge's own language: state colour at a 20% tint,
 * a 1dp border in the same colour, a 10sp bold mono label. Cyan, because it reports
 * the truth of the machine, the way REAL 5.3 does.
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
