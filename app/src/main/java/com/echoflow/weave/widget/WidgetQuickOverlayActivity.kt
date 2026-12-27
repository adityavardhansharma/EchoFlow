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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.echoflow.data.AppDatabase
import com.echoflow.ui.theme.EchoFlowTheme
import com.echoflow.weave.core.program.AiSchema
import com.echoflow.weave.core.eval.Place
import com.echoflow.weave.core.eval.WImage
import com.echoflow.weave.core.eval.WNull
import com.echoflow.weave.core.eval.WStr
import com.echoflow.weave.core.eval.WSym
import com.echoflow.weave.core.program.StateCodec
import com.echoflow.weave.core.prompt.HiddenPrompts
import com.echoflow.weave.core.widget.WidgetProfile
import com.echoflow.weave.runtime.AiRequest
import com.echoflow.weave.runtime.ModelLoop
import com.echoflow.weave.runtime.WeaveAppAi
import kotlinx.coroutines.Dispatchers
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val libraryId = intent?.getStringExtra(WeaveWidget.EXTRA_LIBRARY_ID).orEmpty()
        val nodeKey = intent?.getStringExtra(WeaveWidget.EXTRA_NODE_KEY).orEmpty()
        val placeState = intent?.getStringExtra(WeaveWidget.EXTRA_PLACE_STATE).orEmpty()
        val modeName = intent?.getStringExtra(WeaveWidget.EXTRA_INPUT_MODE) ?: WidgetProfile.InputMode.TEXT.name
        val label = intent?.getStringExtra(WeaveWidget.EXTRA_LABEL)?.ifBlank { "Quick entry" } ?: "Quick entry"

        if (libraryId.isBlank()) {
            finish()
            return
        }

        setContent {
            EchoFlowTheme {
                QuickOverlaySheet(
                    libraryId = libraryId,
                    nodeKey = nodeKey,
                    placeState = placeState,
                    initialMode = runCatching { WidgetProfile.InputMode.valueOf(modeName) }.getOrDefault(WidgetProfile.InputMode.TEXT),
                    label = label,
                    onDismiss = { finish() },
                )
            }
        }
    }

    @Composable
    private fun QuickOverlaySheet(
        libraryId: String,
        nodeKey: String,
        placeState: String,
        initialMode: WidgetProfile.InputMode,
        label: String,
        onDismiss: () -> Unit,
    ) {
        val scope = rememberCoroutineScope()
        val scheme = MaterialTheme.colorScheme
        var text by remember { mutableStateOf("") }
        var imageUri by remember { mutableStateOf<String?>(null) }
        var enginePref by remember { mutableStateOf("auto") }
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
            if (busy) return
            if (text.isBlank() && imageUri == null) return
            busy = true
            errorMsg = null
            liveReply = null
            scope.launch {
                val err = runQuickOverlaySubmission(
                    libraryId = libraryId,
                    nodeKey = nodeKey,
                    placeState = placeState,
                    textValue = text.trim(),
                    imageUri = imageUri,
                    enginePreference = enginePref,
                    onPartial = { partial -> liveReply = partial },
                )
                busy = false
                if (err == null) {
                    onDismiss()
                } else {
                    errorMsg = err
                }
            }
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

    private suspend fun runQuickOverlaySubmission(
        libraryId: String,
        nodeKey: String,
        placeState: String,
        textValue: String,
        imageUri: String?,
        enginePreference: String,
        onPartial: (String) -> Unit,
    ): String? = withContext(Dispatchers.IO) {
        val ctx = applicationContext
        val dao = AppDatabase.getDatabase(ctx).weaveLibraryDao()
        val ai = WeaveAppAi(ctx)

        WeaveWidgets.lock(libraryId).withLock {
            val row = dao.get(libraryId) ?: return@withContext "Widget block not found."
            val (program, session) = WidgetRefresh.session(row, WeaveWidgets.queryCache(ctx, libraryId).fields)
            val node = if (nodeKey.isNotBlank()) WidgetProfile.findByKey(session, nodeKey) else null
            val place = node?.places?.get("value") ?: placeState.takeIf { it.isNotBlank() }?.let { Place(it, emptyList()) }
                ?: return@withContext "No editable state bound on this widget."

            val wVal = if (imageUri != null && node?.type == "PhotoPick") WImage(imageUri, 0, 0) else WStr(textValue)
            session.input(place, wVal, node?.args?.get("onChange"))

            // Execute any !ai(...) effects triggered by onChange or on change($state)
            val pendingAi = session.outbox.filter { it.kind == "ai" }.toList()
            session.outbox.removeAll { it.kind == "ai" }
            for (eff in pendingAi) {
                val prompt = (eff.args.firstOrNull() as? WStr)?.v ?: continue
                val intoPlace = eff.named["into"] as? Place ?: continue
                val schema = eff.named["schema"]?.takeIf { it != WNull }
                val customSys = (eff.named["system"] as? WStr)?.v
                val effEngine = when (val eng = eff.named["engine"]) {
                    is WSym -> eng.name
                    is WStr -> eng.v
                    else -> enginePreference
                }
                val finalEngine = if (enginePreference != "auto") enginePreference else effEngine
                val req = AiRequest(
                    prompt = prompt,
                    systemPrompt = HiddenPrompts.aiSystemPrompt(customSys, schema?.let { AiSchema.describe(it) }),
                    imageUri = imageUri ?: (eff.named["image"] as? WImage)?.uri,
                    enginePreference = finalEngine,
                )
                val reply = ai.runAi(req) { partial ->
                    onPartial(partial)
                }
                val rec = if (reply.error != null || reply.text == null) {
                    ModelLoop.aiRecord(WNull, "", false, reply.error ?: "AI failed", reply.engine)
                } else {
                    val parsed = AiSchema.parseResponse(reply.text, schema, session.ctx.formatter)
                    ModelLoop.aiRecord(parsed, reply.text.trim(), false, null, reply.engine)
                }
                session.completeAsync(intoPlace, rec, eff.named["then"]?.takeIf { it != WNull }, eff.named["onError"]?.takeIf { it != WNull })
            }

            val json = StateCodec.encodeState(program, session.state)
            dao.updateState(libraryId, json, System.currentTimeMillis())
            com.echoflow.weave.runtime.WeaveRuntime.libraryStateWritten(libraryId, json)
        }
        runCatching { WeaveWidget.redrawAll(ctx) }
        null
    }
}
