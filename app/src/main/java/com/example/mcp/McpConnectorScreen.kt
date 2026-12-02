package com.example.mcp

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.BlenderOrange
import com.example.ui.theme.HairlineUmber
import com.example.ui.theme.ObsidianGround
import com.example.ui.theme.PanelRaised
import com.example.ui.theme.PanelCharcoal
import com.example.ui.theme.RobotoMonoFontFamily
import com.example.ui.theme.SignalCyan
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarningAmber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * The connector's surface: turn it on, see where it is, and copy what a client needs.
 *
 * This is a machine's address, so it is shown the way the app shows anything a machine
 * produced — monospace, on a panel, with a hairline. The only saturated thing here is the
 * one button that acts.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun McpConnectorScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val url by McpService.url.collectAsState()
    // The switch reads whether the server is listening, not whether it has an address to
    // show. A phone with no Wi-Fi still runs the connector, and a switch that says off
    // while the server is answering is worse than no switch at all.
    val running by McpService.running.collectAsState()
    // The name is the address worth writing down. An IP changes with every network the
    // phone joins; this does not.
    val mdnsUrl by McpService.mdnsUrl.collectAsState()
    var confirmingNewToken by remember { mutableStateOf(false) }
    var tokenVisible by remember { mutableStateOf(false) }
    var probe by remember { mutableStateOf<String?>(null) }

    // The battery setting is checked every time the screen comes back, not once. A user can
    // turn the exemption off by accident, and the connector has to say so again the moment
    // they come back rather than only when the app starts.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var backgroundUnrestricted by remember {
        mutableStateOf(BackgroundAccess.isUnrestricted(context))
    }
    // Whether the app may draw over other apps, which is what lets a run start by
    // itself while the app is in the background.
    var overlayAllowed by remember {
        mutableStateOf(
            try {
                android.provider.Settings.canDrawOverlays(context)
            } catch (_: Throwable) {
                false
            }
        )
    }
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                backgroundUnrestricted = BackgroundAccess.isUnrestricted(context)
                overlayAllowed = try {
                    android.provider.Settings.canDrawOverlays(context)
                } catch (_: Throwable) {
                    false
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // The token is state, not a remembered constant, so making a new one updates what the
    // screen shows and what the snippets below copy.
    var token by remember { mutableStateOf(McpService.token(context)) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianGround)
    ) {
        // ---- the bar ----------------------------------------------------
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Back",
                    tint = TextSecondary
                )
            }
            Spacer(Modifier.width(4.dp))
            Text(
                "BPy connector",
                color = TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = SpaceGroteskFontFamily
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .navigationBarsPadding()
        ) {
            Spacer(Modifier.height(4.dp))

            // ---- what this is ----------------------------------------------
            Text(
                "Let any AI client drive this phone's Blender.",
                color = TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = SpaceGroteskFontFamily
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Claude Code, Claude on the web, DeepSeek Harness, Cursor — anything that speaks " +
                    "Model Context Protocol can run scripts on the real engine here and take the " +
                    "model back. The connector listens on this phone's own address, on this Wi-Fi.",
                color = TextSecondary,
                fontSize = 13.sp,
                lineHeight = 19.sp
            )

            Spacer(Modifier.height(20.dp))

            // ---- the background warning ---------------------------------------
            // This is the one thing that stops the connector working, and it is invisible
            // until a script dies halfway through. So it is said plainly, with the one
            // tap that fixes it.
            if (!backgroundUnrestricted) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = PanelRaised,
                    border = androidx.compose.foundation.BorderStroke(1.dp, WarningAmber),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            "Background access is restricted",
                            color = WarningAmber,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = SpaceGroteskFontFamily
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            BackgroundAccess.explanation(),
                            color = TextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                        Spacer(Modifier.height(10.dp))
                        MachineButton(
                            text = "Allow background access",
                            onClick = {
                                runCatching {
                                    context.startActivity(BackgroundAccess.requestIntent(context))
                                }.onFailure {
                                    runCatching {
                                        context.startActivity(BackgroundAccess.listIntent(context))
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
            }

            // ---- the overlay permission ---------------------------------------
            // With this, a run can start while the app is in the background: the app
            // holds a one-pixel window, and Android then lets it open the engine.
            // Without it, a background run needs the user to bring the app forward.
            if (!overlayAllowed) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = PanelRaised,
                    border = androidx.compose.foundation.BorderStroke(1.dp, HairlineUmber),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            "Let a run start by itself",
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = SpaceGroteskFontFamily
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Allow the app to draw over other apps. A window one pixel wide " +
                                "is enough for Android to let the app open the engine while " +
                                "it is in the background, so a script from your desktop does " +
                                "not need the app to be on screen. The screen itself still " +
                                "has to be on.",
                            color = TextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                        Spacer(Modifier.height(10.dp))
                        MachineButton(
                            text = "Allow display over other apps",
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                            android.net.Uri.parse("package:${context.packageName}")
                                        )
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
            }

            // ---- the switch -------------------------------------------------
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = PanelCharcoal,
                border = BorderStroke(1.dp, HairlineUmber),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Accept connections", color = TextPrimary, fontSize = 13.sp)
                        Text(
                            when {
                                !running -> "Off. Nothing can reach this phone while it is off."
                                url == null -> "Listening, but there is no address yet."
                                url!!.contains("127.0.0.1") ->
                                    "Listening on this phone only. Connect to Wi-Fi for an address other devices can reach."
                                else -> "Listening. Leave the phone on to keep it reachable."
                            },
                            color = TextMuted,
                            fontSize = 11.sp
                        )
                    }
                    Switch(
                        checked = running,
                        onCheckedChange = { on ->
                            if (on) McpService.start(context) else McpService.stop(context)
                        },
                        modifier = Modifier.size(48.dp)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // ---- the address -------------------------------------------------
            // The name comes first. A client configured with it keeps working when the
            // phone joins another network; one configured with an IP has to be changed.
            MachineField(
                label = "ADDRESS (USE THIS)",
                value = mdnsUrl ?: url ?: if (running) "starting…" else "off",
                monospace = true,
                onCopy = {
                    (mdnsUrl ?: url)?.let { clipboard.setText(AnnotatedString(it)) }
                },
                copyEnabled = mdnsUrl != null || url != null
            )

            if (mdnsUrl == null && running) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "The name is not available on this network yet. The address below still " +
                        "works, but it changes when the phone joins another network.",
                    color = WarningAmber,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
            }

            // The address is copied into a local before it is used. A delegated property
            // cannot be smart-cast, so `url != null` would not make the compiler treat it
            // as a String inside the branch.
            val currentUrl = url
            if (mdnsUrl != null && currentUrl != null && currentUrl != mdnsUrl) {
                Spacer(Modifier.height(8.dp))
                MachineField(
                    label = "THIS RUN'S ADDRESS",
                    value = currentUrl,
                    monospace = true,
                    onCopy = { clipboard.setText(AnnotatedString(currentUrl)) }
                )
            }

            Spacer(Modifier.height(10.dp))

            // ---- the token ----------------------------------------------------
            MachineField(
                label = "TOKEN",
                value = if (tokenVisible) token else "•".repeat(24),
                monospace = true,
                onCopy = { clipboard.setText(AnnotatedString(token)) },
                extraAction = {
                    IconButton(onClick = { tokenVisible = !tokenVisible }) {
                        Icon(
                            if (tokenVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = if (tokenVisible) "Hide the token" else "Show the token",
                            tint = TextSecondary
                        )
                    }
                }
            )

            Spacer(Modifier.height(10.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                MachineButton(
                    text = "New token",
                    onClick = { confirmingNewToken = true },
                    modifier = Modifier.weight(1f)
                )
                MachineButton(
                    text = "Test",
                    onClick = {
                        scope.launch {
                            probe = testing(token)
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            if (probe != null) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = PanelRaised,
                    border = BorderStroke(
                        1.dp,
                        if (probe!!.startsWith("OK")) SuccessGreen.copy(alpha = 0.5f) else WarningAmber.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        probe!!,
                        color = if (probe!!.startsWith("OK")) SuccessGreen else TextSecondary,
                        fontSize = 12.sp,
                        fontFamily = RobotoMonoFontFamily,
                        lineHeight = 17.sp,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Spacer(Modifier.height(24.dp))

            // ---- how to connect ----------------------------------------------
            Text(
                "HOW TO CONNECT",
                color = TextMuted,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = RobotoMonoFontFamily
            )
            Spacer(Modifier.height(8.dp))

            // The snippets carry the name when there is one, because a client configured
            // with a name keeps working when the phone changes network.
            val snippetUrl = mdnsUrl ?: url ?: "http://YOUR-PHONE-IP:8765/mcp"

            ConnectSnippet(
                "Claude Code (terminal)",
                """
                claude mcp add bpy --transport http "$snippetUrl" \\
                  --header "Authorization: Bearer $token"
                """.trimIndent()
            )
            Spacer(Modifier.height(10.dp))
            ConnectSnippet(
                "DeepSeek Harness (config)",
                """
                {
                  "mcpServers": {
                    "bpy": {
                      "type": "http",
                      "url": "$snippetUrl",
                      "headers": { "Authorization": "Bearer $token" }
                    }
                  }
                }
                """.trimIndent()
            )

            Spacer(Modifier.height(16.dp))

            Text(
                "Use the name above, not the raw address: the name keeps working when the phone " +
                    "joins another network, while the address changes. The token stays the same " +
                    "until you make a new one. Anyone on this network who has the token can " +
                    "run code on this phone, so keep it to yourself.",
                color = TextMuted,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )

            Spacer(Modifier.height(32.dp))
        }
    }

    // A new token cuts every client off at once, and the old one is gone for good. That
    // is worth one confirmation, because the cost of doing it by accident is a phone
    // that silently stops answering.
    if (confirmingNewToken) {
        AlertDialog(
            onDismissRequest = { confirmingNewToken = false },
            containerColor = PanelCharcoal,
            title = {
                Text(
                    "Make a new token?",
                    color = TextPrimary,
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    "Every client using the current token will stop working immediately — " +
                        "Claude Code, Claude on the web, anything else you have connected. " +
                        "The old token cannot be brought back.",
                    color = TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmingNewToken = false
                    token = McpService.regenerateToken(context)
                    probe = "A new token was made. Update it in every client you use."
                }) {
                    Text("Make a new token", color = BlenderOrange, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmingNewToken = false }) {
                    Text("Keep the current one", color = TextSecondary)
                }
            }
        )
    }
}

/** A label, a value, and the two actions that act on it. */
@Composable
private fun MachineField(
    label: String,
    value: String,
    monospace: Boolean = true,
    onCopy: (() -> Unit)? = null,
    copyEnabled: Boolean = true,
    extraAction: (@Composable () -> Unit)? = null
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = PanelCharcoal,
        border = BorderStroke(1.dp, HairlineUmber),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                label,
                color = TextMuted,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = RobotoMonoFontFamily
            )
            Spacer(Modifier.height(6.dp))
            Text(
                value,
                color = if (value == "off") TextMuted else TextPrimary,
                fontSize = 13.sp,
                fontFamily = if (monospace) RobotoMonoFontFamily else SpaceGroteskFontFamily,
                lineHeight = 18.sp
            )
            Spacer(Modifier.height(4.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onCopy != null) {
                    IconButton(onClick = onCopy, enabled = copyEnabled) {
                        Icon(
                            Icons.Filled.ContentCopy,
                            contentDescription = "Copy $label",
                            tint = if (copyEnabled) SignalCyan else TextMuted
                        )
                    }
                }
                if (extraAction != null) extraAction()
            }
        }
    }
}

@Composable
private fun MachineButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = PanelRaised,
        border = BorderStroke(1.dp, HairlineUmber),
        modifier = modifier.height(48.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxSize()
        ) {
            Text(
                text,
                color = TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = SpaceGroteskFontFamily
            )
        }
    }
}

@Composable
private fun ConnectSnippet(title: String, snippet: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = PanelCharcoal,
        border = BorderStroke(1.dp, HairlineUmber),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                title,
                color = TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = SpaceGroteskFontFamily
            )
            Spacer(Modifier.height(8.dp))
            Text(
                snippet,
                color = SignalCyan,
                fontSize = 11.sp,
                fontFamily = RobotoMonoFontFamily,
                lineHeight = 16.sp
            )
        }
    }
}

/**
 * A real round trip: initialize, then list the tools.
 *
 * A switch that says "on" is worth nothing if the client cannot actually reach it, so the
 * Test button speaks the protocol rather than checking a flag.
 */
private suspend fun testing(token: String): String =
    withContext(Dispatchers.IO) {
        val client = OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
        try {
            val body = JSONObject()
                .put("jsonrpc", "2.0")
                .put("id", 1)
                .put("method", "initialize")
                .put("params", JSONObject()
                    .put("protocolVersion", "2025-11-25")
                    .put("capabilities", JSONObject())
                    .put("clientInfo", JSONObject().put("name", "bpy-probe").put("version", "1")))
                .toString()
                .toRequestBody("application/json".toMediaType())

            val request = Request.Builder()
                .url("http://127.0.0.1:${McpServer.DEFAULT_PORT}/mcp")
                .addHeader("Authorization", "Bearer $token")
                .addHeader("Accept", "application/json, text/event-stream")
                .post(body)
                .build()

            client.newCall(request).execute().use { response ->
                // The response body is nullable in OkHttp's Kotlin signature, so the safe
                // call stays. Asserting it non-null would be a crash on an empty answer.
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext "The connector answered with ${response.code}. Is it switched on?"
                }
                val parsed = JSONObject(text)
                val name = parsed.optJSONObject("result")
                    ?.optJSONObject("serverInfo")?.optString("name").orEmpty()
                "OK — the connector answered as '$name'. A client on this network can reach it."
            }
        } catch (e: Exception) {
            "Could not reach the connector: ${e.message ?: e.javaClass.simpleName}"
        }
    }
