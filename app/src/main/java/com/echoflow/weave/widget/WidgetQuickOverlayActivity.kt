package com.echoflow.weave.widget

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.echoflow.data.AppDatabase
import com.echoflow.ui.lock.AppLock
import com.echoflow.ui.theme.EchoFlowTheme
import com.echoflow.weave.core.eval.Coercion
import com.echoflow.weave.core.eval.Place
import com.echoflow.weave.core.eval.WFn
import com.echoflow.weave.core.eval.WImage
import com.echoflow.weave.core.eval.WNull
import com.echoflow.weave.core.eval.WNum
import com.echoflow.weave.core.eval.WStr
import com.echoflow.weave.core.eval.WSym
import com.echoflow.weave.core.eval.truthy
import com.echoflow.weave.core.program.StateCodec
import com.echoflow.weave.core.widget.WidgetProfile
import com.echoflow.weave.runtime.WeaveAppAi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Translucent floating Quick-Overlay Activity triggered directly from a home-screen widget's
 * `TextField`, `VoiceInput`, or `PhotoPick` pill.
 *
 * Lets the user type, dictate, or attach a photo right over their wallpaper, executes local state
 * updates and any triggered `!ai(...)` call (via Cloud OR On-Device Local LiteRT), updates the
 * widget immediately, and dismisses cleanly without opening the full app.
 */
class WidgetQuickOverlayActivity : ComponentActivity() {

    private lateinit var appLock: AppLock

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        appLock = AppLock(this).also { it.load() }
        val libraryId = intent?.getStringExtra(WeaveWidget.EXTRA_LIBRARY_ID).orEmpty()
        val nodeKey = intent?.getStringExtra(WeaveWidget.EXTRA_NODE_KEY).orEmpty()
        val placeState = intent?.getStringExtra(WeaveWidget.EXTRA_PLACE_STATE).orEmpty()
        val modeName = intent?.getStringExtra(WeaveWidget.EXTRA_INPUT_MODE) ?: WidgetProfile.InputMode.TEXT.name
        val label = intent?.getStringExtra(WeaveWidget.EXTRA_LABEL)?.ifBlank { "Quick entry" } ?: "Quick entry"
        val widgetSize = intent?.getStringExtra(WeaveWidget.EXTRA_WIDGET_SIZE)?.takeIf { it.isNotBlank() }

        if (libraryId.isBlank()) {
            finish()
            return
        }

        setContent {
            EchoFlowTheme {
                val locked by appLock.locked.collectAsState()
                if (locked) {
                    LockedOverlaySheet(
                        onUnlock = { appLock.unlock() },
                        onDismiss = { finish() },
                    )
                } else {
                    QuickOverlaySheet(
                        libraryId = libraryId,
                        nodeKey = nodeKey,
                        placeState = placeState,
                        widgetSize = widgetSize,
                        initialMode = runCatching { WidgetProfile.InputMode.valueOf(modeName) }.getOrDefault(WidgetProfile.InputMode.TEXT),
                        label = label,
                        onDismiss = { finish() },
                    )
                }
            }
        }
    }

    @Composable
    private fun LockedOverlaySheet(
        onUnlock: () -> Unit,
        onDismiss: () -> Unit,
    ) {
        val scheme = MaterialTheme.colorScheme
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Transparent)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Surface(
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = scheme.surfaceContainerHigh,
                tonalElevation = 8.dp,
                modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("EchoFlow is locked", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = scheme.onSurface)
                    Text("Unlock EchoFlow to edit widgets or run AI actions.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    Button(onClick = onUnlock, modifier = Modifier.fillMaxWidth()) {
                        Text("Unlock")
                    }
                }
            }
        }
    }

    @Composable
    private fun QuickOverlaySheet(
        libraryId: String,
        nodeKey: String,
        placeState: String,
        widgetSize: String?,
        initialMode: WidgetProfile.InputMode,
        label: String,
        onDismiss: () -> Unit,
    ) {
        val scope = rememberCoroutineScope()
        val scheme = MaterialTheme.colorScheme
        var text by rememberSaveable { mutableStateOf("") }
        var imageUri by rememberSaveable { mutableStateOf<String?>(null) }
        var enginePref by rememberSaveable { mutableStateOf("auto") }
        var busy by remember { mutableStateOf(false) }
        var liveReply by remember { mutableStateOf<String?>(null) }
        var errorMsg by remember { mutableStateOf<String?>(null) }

        val speechLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
            if (res.resultCode == Activity.RESULT_OK) {
                val spoken = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
                if (!spoken.isNullOrBlank()) text = spoken
            }
        }

        val photoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) imageUri = uri.toString()
        }

        LaunchedEffect(initialMode) {
            if (initialMode == WidgetProfile.InputMode.VOICE) {
                runCatching {
                    val speechIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_PROMPT, label)
                    }
                    speechLauncher.launch(speechIntent)
                }
            } else if (initialMode == WidgetProfile.InputMode.PHOTO) {
                runCatching {
                    photoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
            }
        }

        fun submit() {
            if (busy || appLock.locked.value) return
            if (text.isBlank() && imageUri == null) return
            busy = true
            errorMsg = null
            liveReply = null
            val submittedText = text.trim()
            val submittedImage = imageUri
            val submittedEngine = enginePref
            // Run on a process-level retained scope so activity rotation never cancels the state write
            val job = submissionScope.launch {
                val err = runQuickOverlaySubmission(
                    appCtx = applicationContext,
                    libraryId = libraryId,
                    nodeKey = nodeKey,
                    placeState = placeState,
                    widgetSize = widgetSize,
                    textValue = submittedText,
                    imageUri = submittedImage,
                    enginePreference = submittedEngine,
                    onPartial = { partial -> scope.launch { liveReply = partial } },
                )
                scope.launch {
                    busy = false
                    if (err == null) onDismiss() else errorMsg = err
                }
            }
            @Suppress("UNUSED_VARIABLE")
            val tracked = job
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Transparent)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { if (!busy) onDismiss() },
                ),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Surface(
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = scheme.surfaceContainerHigh,
                tonalElevation = 8.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .imePadding()
                    .navigationBarsPadding(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(18.dp))
                            Text(label, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = scheme.onSurface)
                        }
                        IconButton(onClick = { if (!busy) onDismiss() }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close", tint = scheme.onSurfaceVariant)
                        }
                    }

                    // Engine selector pill: Auto / Cloud / On-Device LiteRT
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("auto" to "Auto", "cloud" to "Cloud", "local" to "On-device").forEach { (id, caption) ->
                            FilterChip(
                                selected = enginePref == id,
                                onClick = { enginePref = id },
                                label = { Text(caption, style = MaterialTheme.typography.labelMedium) },
                            )
                        }
                    }

                    if (imageUri != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = scheme.primaryContainer,
                        ) {
                            Text(
                                "Photo attached",
                                style = MaterialTheme.typography.labelMedium,
                                color = scheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }

                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        placeholder = { Text("Type or speak for this widget…") },
                        singleLine = false,
                        maxLines = 4,
                        enabled = !busy,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    liveReply?.takeIf { it.isNotBlank() }?.let { partial ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = scheme.surfaceContainerLowest,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                partial,
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurface,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }

                    errorMsg?.let { err ->
                        Text(err, style = MaterialTheme.typography.bodySmall, color = scheme.error)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            IconButton(
                                enabled = !busy,
                                onClick = {
                                    runCatching {
                                        val speechIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                            putExtra(RecognizerIntent.EXTRA_PROMPT, label)
                                        }
                                        speechLauncher.launch(speechIntent)
                                    }
                                },
                            ) {
                                Icon(Icons.Rounded.Mic, contentDescription = "Voice input", tint = scheme.primary)
                            }
                            IconButton(
                                enabled = !busy,
                                onClick = {
                                    runCatching {
                                        photoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    }
                                },
                            ) {
                                Icon(Icons.Rounded.PhotoCamera, contentDescription = "Attach photo", tint = scheme.primary)
                            }
                        }

                        Surface(
                            shape = CircleShape,
                            color = scheme.primary,
                            modifier = Modifier
                                .size(44.dp)
                                .clickable(enabled = !busy && (text.isNotBlank() || imageUri != null)) { submit() },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (busy) {
                                    CircularProgressIndicator(
                                        color = scheme.onPrimary,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(18.dp),
                                    )
                                } else {
                                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Submit", tint = scheme.onPrimary, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
    }

    companion object {
        private val submissionScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        private suspend fun runQuickOverlaySubmission(
            appCtx: android.content.Context,
            libraryId: String,
            nodeKey: String,
            placeState: String,
            widgetSize: String?,
            textValue: String,
            imageUri: String?,
            enginePreference: String,
            onPartial: (String) -> Unit,
        ): String? = withContext(Dispatchers.IO) {
            if (com.echoflow.ui.lock.AppLockState.locked.value) {
                return@withContext "Unlock EchoFlow to use this widget."
            }
            val dao = AppDatabase.getDatabase(appCtx).weaveLibraryDao()
            val ai = WeaveAppAi(appCtx)

            WeaveWidgets.lock(libraryId).withLock {
                val row = dao.get(libraryId) ?: return@withContext "Widget block not found."
                val (program, session) = WidgetRefresh.session(row, WeaveWidgets.queryCache(appCtx, libraryId).fields, widgetSize = widgetSize)
                val node = if (nodeKey.isNotBlank()) WidgetProfile.findByKey(session, nodeKey) else null
                if (nodeKey.isNotBlank() && node == null) {
                    return@withContext "This widget control changed. Tap the updated widget to retry."
                }
                if (node?.args?.get("disabled")?.truthy() == true) {
                    return@withContext "This control is disabled."
                }
                if (node?.type == "TextField") {
                    val lbl = node.args["label"]?.let { session.ctx.formatter.auto(it) }
                    val ph = (node.args["placeholder"] as? WStr)?.v
                    if (WidgetProfile.isSecretShaped(lbl, ph)) {
                        return@withContext "EchoFlow blocks can't ask for secrets."
                    }
                }
                val boundPlace = node?.places?.get("value")
                if (placeState.isNotBlank() && boundPlace != null && boundPlace.state != placeState) {
                    return@withContext "This widget field changed. Tap the updated widget to retry."
                }
                val place = boundPlace ?: placeState.takeIf { it.isNotBlank() }?.let { Place(it, emptyList()) }
                    ?: return@withContext "No editable state bound on this widget."

                val kindWord = when (val k = node?.args?.get("kind")) { is WSym -> k.name; is WStr -> k.v; else -> null }
                val maxLen = (node?.args?.get("maxLen") as? WNum)?.v?.toInt()?.takeIf { it > 0 }
                val boundedText = if (maxLen != null) textValue.take(maxLen) else textValue
                val wVal = when {
                    imageUri != null && node?.type == "PhotoPick" -> WImage(imageUri, 0, 0)
                    node?.type == "TextField" && kindWord == "number" -> {
                        if (boundedText.isBlank()) WNull
                        else {
                            val parsed = Coercion.parseNumber(boundedText)
                                ?: return@withContext "Please enter a valid number."
                            WNum.of(parsed)
                        }
                    }
                    else -> WStr(boundedText)
                }
                session.input(place, wVal, node?.args?.get("onChange"))

                // Fire component-specific completion handler (onDone for VoiceInput/TextField, onPick for PhotoPick)
                val completionHandler = when (node?.type) {
                    "VoiceInput" -> node.args["onDone"]
                    "PhotoPick" -> node.args["onPick"]
                    "TextField" -> node.args["onSubmit"] ?: node.args["onDone"]
                    else -> null
                }
                if (completionHandler != null) {
                    if (completionHandler is WFn) {
                        session.evaluator().safeCall(completionHandler, listOf(wVal))?.let { session.fire(it) }
                    } else {
                        session.fire(completionHandler)
                    }
                }

                WidgetRefresh.executePendingAi(
                    session = session,
                    runAi = { req, cb -> ai.runAi(req, cb) },
                    engineOverride = enginePreference,
                    extraImageUri = imageUri,
                    onPartial = onPartial,
                )

                val json = StateCodec.encodeState(program, session.state)
                dao.updateState(libraryId, json, System.currentTimeMillis())
                com.echoflow.weave.runtime.WeaveRuntime.libraryStateWritten(libraryId, json)
            }
            runCatching { WeaveWidget.redrawAll(appCtx) }
            null
        }
    }
}
