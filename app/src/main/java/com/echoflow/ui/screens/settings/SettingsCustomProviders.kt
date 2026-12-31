@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package com.echoflow.ui.screens.settings

import android.os.Build
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Dataset
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import com.echoflow.R
import com.echoflow.data.AdvisorProfile
import com.echoflow.data.AgentProfile
import com.echoflow.data.CatalogEntry
import com.echoflow.data.CustomModelProvider
import com.echoflow.data.CustomProviderConfig
import com.echoflow.data.DataAgentCatalog
import com.echoflow.data.DeepResearchCatalog
import com.echoflow.data.DownloadState
import com.echoflow.data.FusionPanel
import com.echoflow.data.InferenceLimits
import com.echoflow.data.InferenceParams
import com.echoflow.data.LocalModel
import com.echoflow.data.LocalModelCatalog
import com.echoflow.data.OpenRouterModelInfo
import com.echoflow.ui.SettingsViewModel
import com.echoflow.ui.components.GroupedItemGap
import com.echoflow.ui.components.SectionLabel
import com.echoflow.ui.components.groupedItemShape
import com.echoflow.ui.theme.BrandShapes
import com.echoflow.ui.theme.MorphPolygonShape
import com.echoflow.ui.theme.RoundedPolygonShape
import com.echoflow.ui.theme.Spacing
import com.echoflow.ui.theme.rememberMorph
import com.echoflow.ui.theme.rememberMorphProgress
import kotlin.math.roundToInt

@Composable
internal fun EchoLabsPage(viewModel: SettingsViewModel, onOpen: (String) -> Unit, onBack: () -> Unit) {
    val dataAgentEnabled by viewModel.dataAgentEnabled.collectAsState()
    val dataAgentEngine by viewModel.dataAgentEngine.collectAsState()
    val echoAdviserEnabled by viewModel.echoAdviserEnabled.collectAsState()
    val echoFusionEnabled by viewModel.echoFusionEnabled.collectAsState()
    val echoAgentEnabled by viewModel.echoAgentEnabled.collectAsState()
    val browserFlowEnabled by viewModel.browserFlowEnabled.collectAsState()
    val firecrawlKey by viewModel.firecrawlApiKey.collectAsState()
    val jevEnabled by viewModel.jevEnabled.collectAsState()
    val jevApiKey by viewModel.jevApiKey.collectAsState()
    val advisorProfiles by viewModel.advisorProfiles.collectAsState()
    val fusionPanels by viewModel.fusionPanels.collectAsState()
    val agentProfiles by viewModel.agentProfiles.collectAsState()

    val dataAgentSubtitle = if (!dataAgentEnabled) "Off" else DataAgentCatalog.byId(dataAgentEngine)?.name ?: "On"
    val adviserSubtitle = if (!echoAdviserEnabled) "Off" else "${advisorProfiles.size} advisor" + (if (advisorProfiles.size == 1) "" else "s")
    val fusionSubtitle = if (!echoFusionEnabled) "Off" else "${fusionPanels.size} panel" + (if (fusionPanels.size == 1) "" else "s")
    val agentSubtitle = if (!echoAgentEnabled) "Off" else "${agentProfiles.size} Echo Agent" + (if (agentProfiles.size == 1) "" else "s")
    val browserSubtitle = when {
        !browserFlowEnabled -> "Off"
        firecrawlKey.isBlank() -> "On · add a Firecrawl key"
        else -> "Live browser · chat-controlled"
    }
    val jevSubtitle = when {
        !jevEnabled -> "Off"
        jevApiKey.isBlank() -> "On · add a TypeSafe key"
        else -> "Routing memory & web"
    }
    SettingsPageScaffold(title = "Echo Labs", subtitle = "Experimental modes · turn on what you need", onBack = onBack) {
        Column(verticalArrangement = Arrangement.spacedBy(GroupedItemGap)) {
            val uiLevel by viewModel.intelligentUiLevel.collectAsState()
            SettingsNavRow(
                icon = Icons.Default.AutoAwesome,
                polygon = MaterialShapes.Sunny,
                title = "Intelligent UI",
                subtitle = uiLevel.summary(),
                container = MaterialTheme.colorScheme.primaryContainer,
                onContainer = MaterialTheme.colorScheme.onPrimaryContainer,
                index = 0, count = 6,
                onClick = { onOpen(PageIntelligentUi) },
            )
            SettingsNavRow(
                icon = Icons.Default.Dataset,
                polygon = BrandShapes.avatarEnd,
                title = "Data Agent",
                subtitle = dataAgentSubtitle,
                container = MaterialTheme.colorScheme.tertiaryContainer,
                onContainer = MaterialTheme.colorScheme.onTertiaryContainer,
                index = 1, count = 6,
                onClick = { onOpen(PageDataAgent) },
            )
            SettingsNavRow(
                icon = Icons.Default.Psychology,
                polygon = MaterialShapes.Cookie7Sided,
                title = "Echo Adviser",
                subtitle = adviserSubtitle,
                container = MaterialTheme.colorScheme.primaryContainer,
                onContainer = MaterialTheme.colorScheme.onPrimaryContainer,
                index = 2, count = 6,
                onClick = { onOpen(PageEchoAdviser) },
            )
            SettingsNavRow(
                icon = Icons.Default.AccountTree,
                polygon = BrandShapes.avatarEnd,
                title = "Echo Fusion",
                subtitle = fusionSubtitle,
                container = MaterialTheme.colorScheme.secondaryContainer,
                onContainer = MaterialTheme.colorScheme.onSecondaryContainer,
                index = 3, count = 6,
                onClick = { onOpen(PageEchoFusion) },
            )
            SettingsNavRow(
                icon = Icons.Default.Hub,
                polygon = MaterialShapes.Pentagon,
                title = "Echo Agents",
                subtitle = agentSubtitle,
                container = MaterialTheme.colorScheme.tertiaryContainer,
                onContainer = MaterialTheme.colorScheme.onTertiaryContainer,
                index = 4, count = 6,
                onClick = { onOpen(PageEchoAgent) },
            )
            SettingsNavRow(
                icon = Icons.Default.Language,
                polygon = MaterialShapes.Gem,
                title = "Custom API Endpoint",
                subtitle = "Ollama · OpenAI-compatible",
                container = MaterialTheme.colorScheme.secondaryContainer,
                onContainer = MaterialTheme.colorScheme.onSecondaryContainer,
                index = 5, count = 6,
                onClick = { onOpen(PageCustomProvider) },
            )
        }

        Spacer(Modifier.height(Spacing.xl))
        PageSection("Beta", "Experimental features · may break")
        Column(verticalArrangement = Arrangement.spacedBy(GroupedItemGap)) {
            SystemDictationRow(viewModel, index = 0, count = 6)
            SettingsNavRow(
                icon = Icons.Default.Language,
                polygon = MaterialShapes.Cookie4Sided,
                title = "Browser Flow",
                subtitle = browserSubtitle,
                container = MaterialTheme.colorScheme.primaryContainer,
                onContainer = MaterialTheme.colorScheme.onPrimaryContainer,
                index = 1, count = 6,
                onClick = { onOpen(PageBrowserFlow) },
            )
            SettingsNavRow(
                icon = Icons.Default.Tune,
                polygon = MaterialShapes.Cookie6Sided,
                title = "Jev Router",
                subtitle = jevSubtitle,
                container = MaterialTheme.colorScheme.secondaryContainer,
                onContainer = MaterialTheme.colorScheme.onSecondaryContainer,
                index = 2, count = 6,
                onClick = { onOpen(PageJev) },
            )
            SettingsNavRow(
                icon = Icons.Default.Memory,
                polygon = MaterialShapes.Cookie6Sided,
                title = "Memory",
                subtitle = "Supermemory · EchoBrain",
                container = MaterialTheme.colorScheme.secondaryContainer,
                onContainer = MaterialTheme.colorScheme.onSecondaryContainer,
                index = 3, count = 6,
                onClick = { onOpen(PageMemory) },
            )
            AskEchoFlowRow(index = 4, count = 6)
            AppLockRow(index = 5, count = 6)
        }

        val artifactsOffline by viewModel.artifactsOffline.collectAsState()
        Spacer(Modifier.height(Spacing.xl))
        PageSection("Artifacts", "How generated web artifacts handle the network")
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(Modifier.padding(Spacing.base), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Offline artifacts", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "Build HTML artifacts with no CDN so they render without a connection. " +
                            "Reports and documents already work offline.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(Spacing.s))
                Switch(
                    checked = artifactsOffline,
                    onCheckedChange = { viewModel.saveArtifactsOffline(it) },
                )
            }
        }

        Spacer(Modifier.height(Spacing.xl))
        PageSection("About", "Third-party notices that ship with the app")
        Column(verticalArrangement = Arrangement.spacedBy(GroupedItemGap)) {
            SettingsNavRow(
                icon = Icons.Default.Policy,
                polygon = MaterialShapes.Cookie4Sided,
                title = "Open-source licenses",
                subtitle = "anydoc and bundled native libraries",
                container = MaterialTheme.colorScheme.secondaryContainer,
                onContainer = MaterialTheme.colorScheme.onSecondaryContainer,
                index = 0, count = 1,
                onClick = { onOpen(PageLicenses) },
            )
        }
    }
}

@Composable
internal fun OpenSourceLicensesPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val text = remember {
        runCatching {
            context.assets.open("licenses/third_party_rust.txt").bufferedReader().use { it.readText() }
        }.getOrDefault("License notices are missing from this build.")
    }
    SettingsPageScaffold(
        title = "Open-source licenses",
        subtitle = "Third-party components",
        onBack = onBack,
    ) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                modifier = Modifier.padding(Spacing.base),
            )
        }
    }
}

// ── Custom API Endpoint ──────────────────────────────────────────────────────────────

@Composable
internal fun CustomApiEndpointPage(viewModel: SettingsViewModel, onOpen: (String) -> Unit, onBack: () -> Unit) {
    val config by viewModel.customProviderConfig.collectAsState()

    SettingsPageScaffold(title = "Custom API Endpoint", subtitle = "Ollama · OpenAI-compatible · LAN", onBack = onBack) {
        FormCard {
            Text("Bring your own endpoint", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(Spacing.s))
            Text(
                "Add an Ollama server or any OpenAI-compatible endpoint — LM Studio, Jan, vLLM, or another host on your network. Only models you select here appear in the chat model picker.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(Modifier.height(CustomProviderSectionGap))
        PageSection("Providers", "Each provider has its own setup page")
        Column(verticalArrangement = Arrangement.spacedBy(GroupedItemGap)) {
            DirectBrandNavRow(
                provider = CustomModelProvider.Ollama,
                enabled = config.ollamaEnabled,
                subtitle = config.ollamaBaseUrl.ifBlank { "Local or LAN server" },
                index = 0,
                count = 2,
                onClick = { onOpen(PageCustomProviderOllama) },
            )
            DirectBrandNavRow(
                provider = CustomModelProvider.OpenAiCompatible,
                enabled = config.openAiCompatibleEnabled,
                subtitle = config.openAiBaseUrl.ifBlank { "LM Studio · Jan · vLLM" },
                index = 1,
                count = 2,
                onClick = { onOpen(PageCustomProviderCompatible) },
            )
        }
    }
}

@Composable
internal fun DirectCloudApisPage(viewModel: SettingsViewModel, onOpen: (String) -> Unit, onBack: () -> Unit) {
    val saved by viewModel.customProviderConfig.collectAsState()
    var draft by remember(saved) { mutableStateOf(saved) }
    val brands = listOf(
        CustomModelProvider.OpenAi to PageCustomProviderOpenAi,
        CustomModelProvider.Claude to PageCustomProviderClaude,
        CustomModelProvider.Gemini to PageCustomProviderGemini,
        CustomModelProvider.Cerebras to PageCustomProviderCerebras,
        CustomModelProvider.Sarvam to PageCustomProviderSarvam,
        CustomModelProvider.XAi to PageCustomProviderXAi,
        CustomModelProvider.Vercel to PageCustomProviderVercel,
        CustomModelProvider.Neon to PageCustomProviderNeon,
        CustomModelProvider.Conifer to PageCustomProviderConifer,
        CustomModelProvider.TrustedRouter to PageCustomProviderTrustedRouter,
        CustomModelProvider.AiApiNetwork to PageCustomProviderAiApiNetwork,
        CustomModelProvider.Groq to PageCustomProviderGroq,
        CustomModelProvider.Together to PageCustomProviderTogether,
        CustomModelProvider.Enclave to PageCustomProviderEnclave,
        CustomModelProvider.Experiential to PageCustomProviderExperiential,
        CustomModelProvider.TensorX to PageCustomProviderTensorX,
        CustomModelProvider.Mistral to PageCustomProviderMistral,
        CustomModelProvider.Cloudflare to PageCustomProviderCloudflare,
        CustomModelProvider.Deepgram to PageCustomProviderDeepgram,
        CustomModelProvider.ElevenLabs to PageCustomProviderElevenLabs,
    )

    SettingsPageScaffold(title = "Custom", subtitle = "OpenAI · Claude · Gemini · xAI · Groq · Vercel · and more", onBack = onBack) {
        EndpointMasterToggle(
            title = "Direct Cloud APIs",
            subtitle = "Use brand APIs without OpenRouter",
            enabled = draft.cloudApisEnabled,
            onToggle = { draft = draft.copy(cloudApisEnabled = it); viewModel.saveCustomProviderConfig(draft) },
        )

        AnimatedVisibility(visible = draft.cloudApisEnabled, enter = sectionEnter(), exit = sectionExit()) {
            Column {
                Spacer(Modifier.height(CustomProviderSectionGap))
                PageSection("Brands", "Open a brand to add its key and choose models")
                Column(verticalArrangement = Arrangement.spacedBy(GroupedItemGap)) {
                    brands.forEachIndexed { index, (provider, page) ->
                        DirectBrandNavRow(
                            provider = provider,
                            enabled = directProviderEnabled(draft, provider),
                            subtitle = directProviderSummary(draft, provider),
                            index = index,
                            count = brands.size,
                            onClick = { onOpen(page) },
                        )
                    }
                }

                Spacer(Modifier.height(CustomProviderSectionGap))
                FormCard {
                    Text("Attachments", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(Spacing.s))
                    Text(
                        "Attachment support depends on the provider and model. Check each brand page for details.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        AnimatedVisibility(visible = !draft.cloudApisEnabled, enter = sectionEnter(), exit = sectionExit()) {
            EndpointOffState("Turn on Direct Cloud APIs to configure brand endpoints.")
        }
    }
}
