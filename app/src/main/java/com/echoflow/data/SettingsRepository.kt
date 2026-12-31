package com.echoflow.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

class SettingsRepository(context: Context, appFlagDao: AppFlagDao? = null) {
    private val appFlagDao = appFlagDao
    private val appContext = context.applicationContext
    private val legacyPrefs: SharedPreferences = SettingsPreferenceStorage.legacy(context)
    private val prefs: SharedPreferences = SettingsPreferenceStorage.secureOrNull(context) ?: legacyPrefs
    private val customProviderStore = CustomProviderSettingsStore(prefs)
    private val inferenceStore = InferenceParamsStore(prefs)
    private val deepResearchStore = DeepResearchSettingsStore(prefs)

    init {
        SettingsPreferenceStorage.migrateLegacyIfNeeded(legacyPrefs, prefs)
        // One-time migration from the legacy boolean toggle to the provider-based setting.
        if (!prefs.contains(KEY_SEARCH_PROVIDER) && prefs.getBoolean("web_search_enabled", false)) {
            prefs.edit().putString(KEY_SEARCH_PROVIDER, "openrouter").apply()
        }
        migrateRemovedMonidSearchSelections()
    }

    // Non-secret, shared across repository instances: service auto-off reaches Settings immediately.
    private val dictationPrefs = context.getSharedPreferences("system_dictation", Context.MODE_PRIVATE).also {
        if (it.getBoolean("system_wide_dictation", false) && !SystemDictationPermissions.granted(context)) {
            it.edit().putBoolean("system_wide_dictation", false).apply()
        }
    }
    val systemWideDictation = kotlinx.coroutines.flow.callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "system_wide_dictation") trySend(getSystemWideDictationDirect())
        }
        dictationPrefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(getSystemWideDictationDirect())
        awaitClose { dictationPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    fun getSystemWideDictationDirect() = dictationPrefs.getBoolean("system_wide_dictation", false)
    fun saveSystemWideDictation(enabled: Boolean) {
        dictationPrefs.edit().putBoolean("system_wide_dictation", enabled).apply()
    }

    // Observe the backing stores, not an EncryptedSharedPreferences wrapper: the UI and service
    // own different wrappers. Their encrypted-key notifications are invalidations, never key names
    // to decrypt on the UI thread. Consumers read only the small STT snapshot on Dispatchers.IO.
    internal val dictationConfigurationChanges = kotlinx.coroutines.flow.callbackFlow {
        val stores = listOf(legacyPrefs, appContext.getSharedPreferences(
            SettingsPreferenceStorage.SECURE_FILE, Context.MODE_PRIVATE))
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(Unit) }
        stores.forEach { it.registerOnSharedPreferenceChangeListener(listener) }
        trySend(Unit)
        awaitClose { stores.forEach { it.unregisterOnSharedPreferenceChangeListener(listener) } }
    }.buffer(kotlinx.coroutines.channels.Channel.CONFLATED)

    /** A read-only snapshot: no full provider catalog, unrelated keys, or migration writes. */
    internal fun getDictationConfiguration(): DictationConfiguration {
        val cloudApis = prefs.getBoolean("labs_cloud_apis_enabled", false)
        val sarvam = cloudApis && prefs.getBoolean("direct_sarvam_enabled", false)
        val deepgram = cloudApis && prefs.getBoolean("direct_deepgram_enabled", false)
        val stored = prefs.getString("stt_cloud_model", SttCatalog.DEFAULT_MODEL_ID).orEmpty()
        // Direct-provider models read only their own key, and only while that provider is on.
        val directKey = when {
            stored == SttCatalog.SARVAM_MODEL_ID && sarvam ->
                prefs.getString("direct_sarvam_api_key", "").orEmpty()
            stored == SttCatalog.DEEPGRAM_MODEL_ID && deepgram ->
                prefs.getString("direct_deepgram_api_key", "").orEmpty()
            else -> ""
        }
        val model = if (SttCatalog.usesDirectKey(stored) && directKey.isBlank())
            SttCatalog.DEFAULT_MODEL_ID else SttCatalog.resolve(stored).id
        // Gemini Transcribe uses the Gemini key whenever one is saved and Gemini is on.
        val geminiKey = if (cloudApis && prefs.getBoolean("direct_gemini_enabled", cloudApis))
            prefs.getString("direct_gemini_api_key", "").orEmpty() else ""
        val geminiDirect = model == SttCatalog.GEMINI_TRANSCRIBE_MODEL_ID && geminiKey.isNotBlank()
        // Scribe v2 likewise uses the ElevenLabs key whenever one is saved and ElevenLabs is on.
        val elevenLabsKey = if (cloudApis && prefs.getBoolean("direct_elevenlabs_enabled", false))
            prefs.getString("direct_elevenlabs_api_key", "").orEmpty() else ""
        val elevenLabsDirect = model == SttCatalog.SCRIBE_MODEL_ID && elevenLabsKey.isNotBlank()
        // Voxtral Small Transcribe 3 likewise uses the Mistral key whenever one is saved and Mistral is on.
        val mistralKey = if (cloudApis && prefs.getBoolean("direct_mistral_enabled", false))
            prefs.getString("direct_mistral_api_key", "").orEmpty() else ""
        val mistralDirect = model == SttCatalog.VOXTRAL_MODEL_ID && mistralKey.isNotBlank()
        val smartMode = when {
            geminiDirect -> getSttRamblerEnabledDirect()
            elevenLabsDirect -> getSttScribeSmartEnabledDirect()
            else -> false
        }
        val key = when {
            SttCatalog.usesDirectKey(model) -> directKey
            geminiDirect -> geminiKey
            elevenLabsDirect -> elevenLabsKey
            mistralDirect -> mistralKey
            else -> getApiKeyDirect()
        }
        // System-wide dictation remains cloud-backed while on-device transcription is only a
        // settings preview. Switching that preview must not disable the user's system-wide opt-in.
        // Hinglish romanizes any model's output, so it needs only a live Sarvam key.
        val sarvamKey = if (sarvam) prefs.getString("direct_sarvam_api_key", "").orEmpty() else ""
        return DictationConfiguration(model, key,
            sarvamKey.isNotBlank() && getSarvamHinglishEnabledDirect(),
            // Voxtral's context bias is sent only on the direct Mistral route.
            if (SttCatalog.supportsCustomVocabulary(model) && (model != SttCatalog.VOXTRAL_MODEL_ID || mistralDirect))
                getSttVocabularyDirect() else emptyList(),
            sarvamKey,
            providerDirect = geminiDirect || elevenLabsDirect || mistralDirect,
            smartMode = smartMode)
    }
    fun getDictationBubbleRight() = dictationPrefs.getBoolean("bubble_right", true)
    fun getDictationBubbleY() = dictationPrefs.getFloat("bubble_y", 0.5f).let {
        if (it.isFinite()) it.coerceIn(0f, 1f) else 0.5f
    }
    fun saveDictationBubblePosition(right: Boolean, y: Float) {
        dictationPrefs.edit().putBoolean("bubble_right", right)
            .putFloat("bubble_y", if (y.isFinite()) y.coerceIn(0f, 1f) else 0.5f).apply()
    }

    private val _apiKey = MutableStateFlow(getApiKeyDirect())
    val apiKey: StateFlow<String> = _apiKey.asStateFlow()

    private val _selectedModel = MutableStateFlow(getSelectedModelDirect())
    val selectedModel: StateFlow<String> = _selectedModel.asStateFlow()

    private val _defaultModel = MutableStateFlow(getDefaultModelDirect())
    /** The model every new chat starts on, or null (the out-of-box state) to keep the last one used. */
    val defaultModel: StateFlow<String?> = _defaultModel.asStateFlow()

    private val _themeColor = MutableStateFlow(getThemeColorDirect())
    val themeColor: StateFlow<String> = _themeColor.asStateFlow()

    private val _darkMode = MutableStateFlow(getDarkModeDirect())
    val darkMode: StateFlow<String> = _darkMode.asStateFlow() // "system", "dark", "light"

    private val _webSearchProvider = MutableStateFlow(getWebSearchProviderDirect())
    val webSearchProvider: StateFlow<String> = _webSearchProvider.asStateFlow() // "off", "openrouter", plus [ClientSearchProviders.chatIds]

    private val _webSearchScope = MutableStateFlow(getWebSearchScopeDirect())
    val webSearchScope: StateFlow<String> = _webSearchScope.asStateFlow() // "both", "cloud", "local"

    private val _exaApiKey = MutableStateFlow(getSearchApiKeyDirect("exa"))
    val exaApiKey: StateFlow<String> = _exaApiKey.asStateFlow()

    private val _parallelApiKey = MutableStateFlow(getSearchApiKeyDirect("parallel"))
    val parallelApiKey: StateFlow<String> = _parallelApiKey.asStateFlow()

    private val _firecrawlApiKey = MutableStateFlow(getSearchApiKeyDirect("firecrawl"))
    val firecrawlApiKey: StateFlow<String> = _firecrawlApiKey.asStateFlow()

    private val _contextDevApiKey = MutableStateFlow(getSearchApiKeyDirect(ClientSearchProviders.CONTEXT_DEV))
    val contextDevApiKey: StateFlow<String> = _contextDevApiKey.asStateFlow()

    private val _localModelsEnabled = MutableStateFlow(getLocalModelsEnabledDirect())
    val localModelsEnabled: StateFlow<Boolean> = _localModelsEnabled.asStateFlow()

    // GGUF (llama.cpp) is opt-in: it's a community format with variable quality and a
    // separate CPU-only runtime, so it stays off until the user enables it.
    private val _ggufEnabled = MutableStateFlow(getGgufEnabledDirect())
    val ggufEnabled: StateFlow<Boolean> = _ggufEnabled.asStateFlow()

    // Deep Research
    private val _deepResearchModel = MutableStateFlow(getDeepResearchModelDirect())
    val deepResearchModel: StateFlow<String> = _deepResearchModel.asStateFlow()

    private val _deepResearchSearchProvider = MutableStateFlow(getDeepResearchSearchProviderDirect())
    val deepResearchSearchProvider: StateFlow<String> = _deepResearchSearchProvider.asStateFlow() // "auto"|"exa"|"parallel"|"firecrawl"

    private val _deepResearchMaxSearches = MutableStateFlow(getDeepResearchMaxSearchesDirect())
    val deepResearchMaxSearches: StateFlow<Int> = _deepResearchMaxSearches.asStateFlow()

    private val _deepResearchMaxSources = MutableStateFlow(getDeepResearchMaxSourcesDirect())
    val deepResearchMaxSources: StateFlow<Int> = _deepResearchMaxSources.asStateFlow()

    private val _deepResearchExaEffort = MutableStateFlow(getDeepResearchExaEffortDirect())
    val deepResearchExaEffort: StateFlow<String> = _deepResearchExaEffort.asStateFlow() // auto|low|medium|high|xhigh

    // Data Agent (Firecrawl-only extraction mode; off by default)
    private val _dataAgentEnabled = MutableStateFlow(getDataAgentEnabledDirect())
    val dataAgentEnabled: StateFlow<Boolean> = _dataAgentEnabled.asStateFlow()

    private val _dataAgentEngine = MutableStateFlow(getDataAgentEngineDirect())
    val dataAgentEngine: StateFlow<String> = _dataAgentEngine.asStateFlow()

    private val _dataAgentMaxCredits = MutableStateFlow(getDataAgentMaxCreditsDirect())
    val dataAgentMaxCredits: StateFlow<Int> = _dataAgentMaxCredits.asStateFlow()

    private val _hfAccessToken = MutableStateFlow(getHfAccessTokenDirect())
    val hfAccessToken: StateFlow<String> = _hfAccessToken.asStateFlow()

    // Browser Flow (Firecrawl Interact stateful browser; gated additionally on a Firecrawl key)
    private val _browserFlowEnabled = MutableStateFlow(getBrowserFlowEnabledDirect())
    val browserFlowEnabled: StateFlow<Boolean> = _browserFlowEnabled.asStateFlow()

    private val _browserIdleMinutes = MutableStateFlow(getBrowserIdleMinutesDirect())
    val browserIdleMinutes: StateFlow<Int> = _browserIdleMinutes.asStateFlow()

    // Artifacts: when on, the artifact prompt forbids CDNs so generated HTML renders fully offline.
    private val _artifactsOffline = MutableStateFlow(getArtifactsOfflineDirect())
    val artifactsOffline: StateFlow<Boolean> = _artifactsOffline.asStateFlow()

    // Echo UI (05 §11.1): how much interactive UI the model may put in replies.
    private val _intelligentUiLevel = MutableStateFlow(getIntelligentUiLevelDirect())
    val intelligentUiLevel: StateFlow<com.echoflow.weave.core.prompt.IntelligentUiLevel> = _intelligentUiLevel.asStateFlow()

    /**
     * True once the user has tapped either button on the Intelligent UI intro.
     * Stored in the database so an app update cannot bring the banner back.
     */
    val intelligentUiIntroSeen: StateFlow<Boolean> = appFlagDao
        ?.observe(KEY_INTELLIGENT_UI_INTRO)
        ?.map { it == true }
        ?.stateIn(
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO),
            kotlinx.coroutines.flow.SharingStarted.Eagerly,
            kotlinx.coroutines.runBlocking { appFlagDao.get(KEY_INTELLIGENT_UI_INTRO) == true },
        )
        ?: MutableStateFlow(false)

    fun dismissIntelligentUiIntro() {
        val dao = appFlagDao ?: return
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            dao.put(AppFlag(KEY_INTELLIGENT_UI_INTRO, true))
        }
    }

    private val _echoUiAutoFix = MutableStateFlow(prefs.getBoolean("echoui_autofix", false))
    /** "Auto-fix broken blocks" (05 §8.4, §8.9): one hidden repair request per broken block. */
    val echoUiAutoFix: StateFlow<Boolean> = _echoUiAutoFix.asStateFlow()

    private val _echoUiScripts = MutableStateFlow(prefs.getBoolean("echoui_scripts", true))
    /** "Script functions" (03 §10.12): tier 4 blocks may run `js fn` in QuickJS. */
    val echoUiScripts: StateFlow<Boolean> = _echoUiScripts.asStateFlow()

    private val _echoUiModel = MutableStateFlow(prefs.getString("echoui_model", null))
    /** "Model for live updates" (05 §8.8); null = the chat's own model. */
    val echoUiModel: StateFlow<String?> = _echoUiModel.asStateFlow()
    fun getEchoUiModelDirect(): String? = prefs.getString("echoui_model", null)

    private val _echoUiAppEngine = MutableStateFlow(getEchoUiAppEngineDirect())
    /** Execution engine for `!ai(...)` inside generated apps and widgets: `auto`, `cloud`, or `local`. */
    val echoUiAppEngine: StateFlow<String> = _echoUiAppEngine.asStateFlow()

    private val _echoUiLocalModel = MutableStateFlow(getEchoUiLocalModelDirect())
    /** Optional preferred downloaded on-device model for `!ai(...)` in apps and widgets. */
    val echoUiLocalModel: StateFlow<String?> = _echoUiLocalModel.asStateFlow()

    // Speech to text (composer dictation). Cloud only for now; on-device is "coming soon".
    // Runs on OpenRouter with the same key as Cloud models — see [SttCatalog].
    private val _sttMode = MutableStateFlow(getSttModeDirect())
    val sttMode: StateFlow<SttMode> = _sttMode.asStateFlow()

    private val _sttCloudModel = MutableStateFlow(getSttCloudModelDirect())
    val sttCloudModel: StateFlow<String> = _sttCloudModel.asStateFlow()

    // Hinglish: when on and a Sarvam key is saved, any dictation model's Devanagari output is
    // romanized to Latin script via Sarvam's `/transliterate`. Other scripts are untouched.
    private val _sarvamHinglishEnabled = MutableStateFlow(getSarvamHinglishEnabledDirect())
    val sarvamHinglishEnabled: StateFlow<Boolean> = _sarvamHinglishEnabled.asStateFlow()

    // Custom vocabulary: names and terms sent to dictation models that accept keyword biasing.
    // Kept independently of the selected model so switching away and back never loses the list.
    private val _sttVocabulary = MutableStateFlow(getSttVocabularyDirect())
    val sttVocabulary: StateFlow<List<String>> = _sttVocabulary.asStateFlow()

    // Rambler: Gemini Transcribe's smart mode, available only when dictation runs on a Gemini key.
    private val _sttRamblerEnabled = MutableStateFlow(getSttRamblerEnabledDirect())
    val sttRamblerEnabled: StateFlow<Boolean> = _sttRamblerEnabled.asStateFlow()

    // Scribe Smart mode: ElevenLabs transcript editing, available only when Scribe runs on an ElevenLabs key.
    private val _sttScribeSmartEnabled = MutableStateFlow(getSttScribeSmartEnabledDirect())
    val sttScribeSmartEnabled: StateFlow<Boolean> = _sttScribeSmartEnabled.asStateFlow()

    // Which surface the app is on. Persisted so a relaunch resumes where the user left off.
    private val _appMode = MutableStateFlow(getAppModeDirect())
    val appMode: StateFlow<AppMode> = _appMode.asStateFlow()

    // What Imagine is making. Sticky, because a run of clips should not need re-choosing.
    private val _imagineMedia = MutableStateFlow(getImagineMediaDirect())
    val imagineMedia: StateFlow<ImagineMedia> = _imagineMedia.asStateFlow()

    // Framing for image turns. Video keeps its own, since the two have different model sets
    // and an aspect ratio a video model accepts is not one an image model necessarily does.
    private val _imageAspectRatio = MutableStateFlow(getImageAspectRatioDirect())
    val imageAspectRatio: StateFlow<String> = _imageAspectRatio.asStateFlow()

    // Which image-output OpenRouter model an image turn uses.
    private val _imageGenModel = MutableStateFlow(getImageGenModelDirect())
    val imageGenModel: StateFlow<String> = _imageGenModel.asStateFlow()

    // Video generation: OpenRouter-only. Framing and audio are the user's; length is the
    // model's — there is no duration preference here on purpose.
    private val _videoGenModel = MutableStateFlow(getVideoGenModelDirect())
    val videoGenModel: StateFlow<String> = _videoGenModel.asStateFlow()

    private val _videoAspectRatio = MutableStateFlow(getVideoAspectRatioDirect())
    val videoAspectRatio: StateFlow<String> = _videoAspectRatio.asStateFlow()

    private val _videoResolution = MutableStateFlow(getVideoResolutionDirect())
    val videoResolution: StateFlow<String> = _videoResolution.asStateFlow()

    private val _videoAudioEnabled = MutableStateFlow(getVideoAudioEnabledDirect())
    val videoAudioEnabled: StateFlow<Boolean> = _videoAudioEnabled.asStateFlow()

    // Echo Adviser / Echo Fusion: which saved profile/panel is currently active in chat.
    private val _echoAdviserProfileId = MutableStateFlow(getEchoAdviserProfileIdDirect())
    val echoAdviserProfileId: StateFlow<String> = _echoAdviserProfileId.asStateFlow()

    private val _echoFusionPanelId = MutableStateFlow(getEchoFusionPanelIdDirect())
    val echoFusionPanelId: StateFlow<String> = _echoFusionPanelId.asStateFlow()

    private val _echoAgentProfileId = MutableStateFlow(getEchoAgentProfileIdDirect())
    val echoAgentProfileId: StateFlow<String> = _echoAgentProfileId.asStateFlow()

    // Echo Labs master switches: each experimental mode can be turned off entirely (hides it
    // from the in-chat "+" menu). Stable modes default on; the beta one (Browser Flow) is opt-in.
    private val _echoAdviserEnabled = MutableStateFlow(getEchoAdviserEnabledDirect())
    val echoAdviserEnabled: StateFlow<Boolean> = _echoAdviserEnabled.asStateFlow()

    private val _echoFusionEnabled = MutableStateFlow(getEchoFusionEnabledDirect())
    val echoFusionEnabled: StateFlow<Boolean> = _echoFusionEnabled.asStateFlow()

    private val _echoAgentEnabled = MutableStateFlow(getEchoAgentEnabledDirect())
    val echoAgentEnabled: StateFlow<Boolean> = _echoAgentEnabled.asStateFlow()

    // Jev Router (TypeSafe System One classifier; Echo Labs opt-in, cloud chats only).
    private val _jevEnabled = MutableStateFlow(getJevEnabledDirect())
    val jevEnabled: StateFlow<Boolean> = _jevEnabled.asStateFlow()

    private val _jevApiKey = MutableStateFlow(getJevApiKeyDirect())
    val jevApiKey: StateFlow<String> = _jevApiKey.asStateFlow()

    // Inference parameters: one global set for on-device models, one for OpenRouter models.
    private val _localInferenceParams = MutableStateFlow(getInferenceParamsDirect(local = true))
    val localInferenceParams: StateFlow<InferenceParams> = _localInferenceParams.asStateFlow()

    private val _cloudInferenceParams = MutableStateFlow(getInferenceParamsDirect(local = false))
    val cloudInferenceParams: StateFlow<InferenceParams> = _cloudInferenceParams.asStateFlow()

    private val _customProviderConfig = MutableStateFlow(getCustomProviderConfigDirect())
    val customProviderConfig: StateFlow<CustomProviderConfig> = _customProviderConfig.asStateFlow()

    fun getApiKeyDirect(): String {
        return prefs.getString("openrouter_api_key", "").orEmpty()
    }

    fun saveApiKey(key: String) {
        prefs.edit().putString("openrouter_api_key", key).apply()
        _apiKey.value = key
    }

    fun getSelectedModelDirect(): String {
        return prefs.getString("selected_model", DefaultChatModels.DEFAULT_MODEL_ID).orEmpty()
    }

    fun saveSelectedModel(modelId: String) {
        prefs.edit().putString("selected_model", modelId).apply()
        _selectedModel.value = modelId
    }

    fun getDefaultModelDirect(): String? =
        prefs.getString("default_model", null)?.takeIf { it.isNotBlank() }

    fun saveDefaultModel(modelId: String?) {
        prefs.edit().apply { if (modelId == null) remove("default_model") else putString("default_model", modelId) }.apply()
        _defaultModel.value = modelId
    }

    fun getThemeColorDirect(): String {
        // Default to Material You wallpaper-sampled dynamic color; Theme.kt falls back to Ocean
        // on devices older than Android 12.
        return prefs.getString("theme_color", "dynamic").orEmpty()
    }

    fun saveThemeColor(colorName: String) {
        prefs.edit().putString("theme_color", colorName).apply()
        _themeColor.value = colorName
        com.echoflow.weave.widget.WeaveWidgets.redrawSoon(appContext) // widgets follow the palette (05 §16.5)
    }

    fun getDarkModeDirect(): String {
        return prefs.getString("dark_mode", "system").orEmpty()
    }

    fun saveDarkMode(mode: String) {
        prefs.edit().putString("dark_mode", mode).apply()
        _darkMode.value = mode
        com.echoflow.weave.widget.WeaveWidgets.redrawSoon(appContext)
    }

    fun getWebSearchProviderDirect(): String {
        val stored = prefs.getString(KEY_SEARCH_PROVIDER, "off").orEmpty()
        return if (stored in WEB_SEARCH_PROVIDERS) stored else "off"
    }

    fun saveWebSearchProvider(provider: String) {
        prefs.edit().putString(KEY_SEARCH_PROVIDER, provider).apply()
        _webSearchProvider.value = provider
        // Remember the last real provider so the in-chat "+ → Web Search" toggle can turn
        // search on without the user reopening Settings.
        if (provider != "off") {
            prefs.edit().putString(KEY_LAST_SEARCH_PROVIDER, provider).apply()
        }
    }

    /**
     * The provider the in-chat Web Search toggle should use: the active provider when one
     * is on, otherwise the last one the user picked, otherwise any client provider that
     * still has a key saved. Returns null when nothing is configured.
     */
    fun resolveChipSearchProvider(): String? {
        val active = getWebSearchProviderDirect()
        if (active != "off") return active
        val last = prefs.getString(KEY_LAST_SEARCH_PROVIDER, null)
        if (!last.isNullOrBlank() && last in WEB_SEARCH_PROVIDERS) {
            if (last == "openrouter" ||
                last == ClientSearchProviders.ECHOCRAWL ||
                getSearchApiKeyDirect(last).isNotBlank()
            ) {
                return last
            }
        }
        return ClientSearchProviders.keyedIds.firstOrNull { getSearchApiKeyDirect(it).isNotBlank() }
    }

    fun getWebSearchScopeDirect(): String {
        return prefs.getString(KEY_SEARCH_SCOPE, "both").orEmpty()
    }

    fun saveWebSearchScope(scope: String) {
        prefs.edit().putString(KEY_SEARCH_SCOPE, scope).apply()
        _webSearchScope.value = scope
    }

    private val _echoCrawlIntroDismissed = MutableStateFlow(getEchoCrawlIntroDismissedDirect())
    val echoCrawlIntroDismissed: StateFlow<Boolean> = _echoCrawlIntroDismissed.asStateFlow()

    fun getEchoCrawlIntroDismissedDirect(): Boolean =
        prefs.getBoolean(KEY_ECHOCRAWL_INTRO_DISMISSED, false)

    /** Either intro action (open Settings or Don't show again) calls this — this banner version never returns. */
    fun dismissEchoCrawlIntro() {
        prefs.edit().putBoolean(KEY_ECHOCRAWL_INTRO_DISMISSED, true).apply()
        _echoCrawlIntroDismissed.value = true
    }

    fun getSearchApiKeyDirect(provider: String): String {
        val key = when (provider) {
            "exa" -> "exa_api_key"
            "parallel" -> "parallel_api_key"
            "firecrawl" -> "firecrawl_api_key"
            ClientSearchProviders.CONTEXT_DEV -> "context_dev_api_key"
            else -> return ""
        }
        return prefs.getString(key, "").orEmpty()
    }

    fun saveSearchApiKey(provider: String, value: String) {
        val key = when (provider) {
            "exa" -> "exa_api_key"
            "parallel" -> "parallel_api_key"
            "firecrawl" -> "firecrawl_api_key"
            ClientSearchProviders.CONTEXT_DEV -> "context_dev_api_key"
            else -> return
        }
        prefs.edit().putString(key, value).apply()
        when (provider) {
            "exa" -> _exaApiKey.value = value
            "parallel" -> _parallelApiKey.value = value
            "firecrawl" -> _firecrawlApiKey.value = value
            ClientSearchProviders.CONTEXT_DEV -> _contextDevApiKey.value = value
        }
    }

    fun getLocalModelsEnabledDirect(): Boolean {
        return prefs.getBoolean("local_models_enabled", false)
    }

    fun saveLocalModelsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("local_models_enabled", enabled).apply()
        _localModelsEnabled.value = enabled
    }

    fun getGgufEnabledDirect(): Boolean {
        return prefs.getBoolean("gguf_enabled", false)
    }

    fun saveGgufEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("gguf_enabled", enabled).apply()
        _ggufEnabled.value = enabled
    }

    // Lives in its own prefs file so the process-wide local engine sees changes immediately.
    val keepLocalModelLoaded: Flow<Boolean> = LocalModelResidency.keepLoadedChanges(appContext)
    fun getKeepLocalModelLoadedDirect(): Boolean = LocalModelResidency.keepLoaded(appContext)
    fun saveKeepLocalModelLoaded(enabled: Boolean) = LocalModelResidency.setKeepLoaded(appContext, enabled)

    fun getHfAccessTokenDirect(): String {
        return prefs.getString("hf_access_token", "").orEmpty()
    }

    fun saveHfAccessToken(token: String) {
        prefs.edit().putString("hf_access_token", token).apply()
        _hfAccessToken.value = token
    }

    // ── Echo Adviser / Echo Fusion selection ───────────────────────────────────────────

    fun getEchoAdviserProfileIdDirect(): String =
        prefs.getString("echo_adviser_profile_id", "").orEmpty()

    fun saveEchoAdviserProfileId(id: String) {
        prefs.edit().putString("echo_adviser_profile_id", id).apply()
        _echoAdviserProfileId.value = id
    }

    fun getEchoFusionPanelIdDirect(): String =
        prefs.getString("echo_fusion_panel_id", "").orEmpty()

    fun saveEchoFusionPanelId(id: String) {
        prefs.edit().putString("echo_fusion_panel_id", id).apply()
        _echoFusionPanelId.value = id
    }

    fun getEchoAgentProfileIdDirect(): String =
        prefs.getString("echo_agent_profile_id", "").orEmpty()

    fun saveEchoAgentProfileId(id: String) {
        prefs.edit().putString("echo_agent_profile_id", id).apply()
        _echoAgentProfileId.value = id
    }

    // ── Inference parameters ───────────────────────────────────────────────────────────

    /**
     * Reads the stored sampler params for one side, falling back to the shipped defaults for
     * any value never set. [local] picks the on-device set; otherwise the OpenRouter set.
     */
    fun getInferenceParamsDirect(local: Boolean): InferenceParams = inferenceStore.read(local)

    fun saveInferenceParams(local: Boolean, params: InferenceParams) {
        inferenceStore.write(local, params)
        if (local) _localInferenceParams.value = params else _cloudInferenceParams.value = params
    }

    fun resetInferenceParams(local: Boolean) {
        saveInferenceParams(local, inferenceStore.defaults(local))
    }

    // ── Custom provider (Echo Labs prerelease) ────────────────────────────────────────

    fun getCustomProviderConfigDirect(): CustomProviderConfig {
        val config = customProviderStore.read()
        val merged = mergeSarvamCatalog(config.sarvamModels)
        return if (merged == config.sarvamModels) config else config.copy(sarvamModels = merged)
    }

    /**
     * Adds newly shipped serverless chat models to a list that still holds the previous
     * built-in catalog. A cleared or hand-edited list is left alone, and nothing is selected.
     */
    private fun mergeSarvamCatalog(stored: String): String {
        val lines = stored.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        if (lines.isEmpty()) return stored
        val previous = setOf("sarvam-105b", "sarvam-105b-conversations")
        val shipped = CustomProviderConfig.SARVAM_CHAT_MODELS.lines()
        if (!lines.all { it in shipped } || lines.toSet() == shipped.toSet()) return stored
        if (!previous.all { it in lines }) return stored
        return (lines + shipped.filter { it !in lines }).joinToString("\n")
    }

    fun saveCustomProviderConfig(config: CustomProviderConfig) {
        val clean = config.copy(
            openAiApiKey = config.openAiApiKey.trim(),
            openAiModel = config.openAiModel.trim(),
            claudeApiKey = config.claudeApiKey.trim(),
            claudeModel = config.claudeModel.trim(),
            geminiApiKey = config.geminiApiKey.trim(),
            geminiModel = config.geminiModel.trim(),
            cerebrasApiKey = config.cerebrasApiKey.trim(),
            cerebrasModel = config.cerebrasModel.trim(),
            sarvamApiKey = config.sarvamApiKey.trim(),
            sarvamModel = config.sarvamModel.trim(),
            deepgramApiKey = config.deepgramApiKey.trim(),
            elevenLabsApiKey = config.elevenLabsApiKey.trim(),
            xAiApiKey = config.xAiApiKey.trim(),
            xAiModel = config.xAiModel.trim(),
            vercelApiKey = config.vercelApiKey.trim(),
            vercelModel = config.vercelModel.trim(),
            neonApiKey = config.neonApiKey.trim(),
            neonGatewayUrl = NeonGateway.host(config.neonGatewayUrl)?.let { "https://$it" } ?: config.neonGatewayUrl.trim(),
            neonModel = config.neonModel.trim(),
            groqApiKey = config.groqApiKey.trim(),
            groqModel = config.groqModel.trim(),
            togetherApiKey = config.togetherApiKey.trim(),
            togetherModel = config.togetherModel.trim(),
            enclaveApiKey = config.enclaveApiKey.trim(),
            enclaveModel = config.enclaveModel.trim(),
            experientialApiKey = config.experientialApiKey.trim(),
            coniferApiKey = config.coniferApiKey.trim(),
            tensorxApiKey = config.tensorxApiKey.trim(),
            experientialModel = config.experientialModel.trim(),
            coniferModel = config.coniferModel.trim(),
            tensorxModel = config.tensorxModel.trim(),
            trustedRouterApiKey = config.trustedRouterApiKey.trim(),
            aiApiNetworkApiKey = config.aiApiNetworkApiKey.trim(),
            trustedRouterModel = config.trustedRouterModel.trim(),
            aiApiNetworkModel = config.aiApiNetworkModel.trim(),
            mistralApiKey = config.mistralApiKey.trim(),
            mistralModel = config.mistralModel.trim(),
            cloudflareApiKey = config.cloudflareApiKey.trim(),
            cloudflareModel = config.cloudflareModel.trim(),
            cloudflareAccountId = config.cloudflareAccountId.trim(),
            ollamaBaseUrl = config.ollamaBaseUrl.trim(),
            ollamaModel = config.ollamaModel.trim(),
            openAiBaseUrl = config.openAiBaseUrl.trim(),
            openAiCompatibleApiKey = config.openAiCompatibleApiKey.trim(),
            openAiCompatibleModel = config.openAiCompatibleModel.trim(),
        )
        customProviderStore.write(clean)
        saveSttCloudModel(_sttCloudModel.value)
        _customProviderConfig.value = clean
    }

    // ── Deep Research ────────────────────────────────────────────────────────────────

    fun getDeepResearchModelDirect(): String = deepResearchStore.model()

    fun saveDeepResearchModel(id: String) {
        deepResearchStore.setModel(id)
        _deepResearchModel.value = id
    }

    fun getDeepResearchSearchProviderDirect(): String = deepResearchStore.searchProvider()

    fun saveDeepResearchSearchProvider(provider: String) {
        deepResearchStore.setSearchProvider(provider)
        _deepResearchSearchProvider.value = provider
    }

    fun getDeepResearchMaxSearchesDirect(): Int = deepResearchStore.maxSearches()

    fun saveDeepResearchMaxSearches(value: Int) {
        deepResearchStore.setMaxSearches(value)
        _deepResearchMaxSearches.value = value
    }

    fun getDeepResearchMaxSourcesDirect(): Int = deepResearchStore.maxSources()

    fun saveDeepResearchMaxSources(value: Int) {
        deepResearchStore.setMaxSources(value)
        _deepResearchMaxSources.value = value
    }

    fun getDeepResearchExaEffortDirect(): String = deepResearchStore.exaEffort()

    fun saveDeepResearchExaEffort(value: String) {
        deepResearchStore.setExaEffort(value)
        _deepResearchExaEffort.value = value
    }

    // ── Data Agent ───────────────────────────────────────────────────────────────────

    fun getDataAgentEnabledDirect(): Boolean =
        prefs.getBoolean("data_agent_enabled", false)

    fun saveDataAgentEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("data_agent_enabled", enabled).apply()
        _dataAgentEnabled.value = enabled
    }

    fun getDataAgentEngineDirect(): String =
        prefs.getString("data_agent_engine", "").orEmpty()

    fun saveDataAgentEngine(id: String) {
        prefs.edit().putString("data_agent_engine", id).apply()
        _dataAgentEngine.value = id
    }

    fun getDataAgentMaxCreditsDirect(): Int =
        prefs.getInt("data_agent_max_credits", 2500)

    fun saveDataAgentMaxCredits(value: Int) {
        prefs.edit().putInt("data_agent_max_credits", value).apply()
        _dataAgentMaxCredits.value = value
    }

    // ── Echo Labs master switches ──────────────────────────────────────────────────────

    fun getEchoAdviserEnabledDirect(): Boolean = prefs.getBoolean("echo_adviser_enabled", true)
    fun saveEchoAdviserEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("echo_adviser_enabled", enabled).apply()
        _echoAdviserEnabled.value = enabled
    }

    fun getEchoFusionEnabledDirect(): Boolean = prefs.getBoolean("echo_fusion_enabled", true)
    fun saveEchoFusionEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("echo_fusion_enabled", enabled).apply()
        _echoFusionEnabled.value = enabled
    }

    fun getEchoAgentEnabledDirect(): Boolean = prefs.getBoolean("echo_agent_enabled", true)
    fun saveEchoAgentEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("echo_agent_enabled", enabled).apply()
        _echoAgentEnabled.value = enabled
    }

    // ── Jev Router ───────────────────────────────────────────────────────────────────

    /** Contextual routing requires a new opt-in after the original prompt-only version. */
    fun getJevEnabledDirect(): Boolean = prefs.getBoolean("jev_enabled", false) &&
        prefs.getInt("jev_consent_version", 0) == 2
    fun saveJevEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("jev_enabled", enabled)
            .putInt("jev_consent_version", if (enabled) 2 else 0).apply()
        _jevEnabled.value = enabled
    }

    fun getJevApiKeyDirect(): String = prefs.getString("jev_api_key", "").orEmpty()
    fun saveJevApiKey(key: String) {
        val clean = key.trim()
        prefs.edit().putString("jev_api_key", clean).apply()
        _jevApiKey.value = clean
    }

    // ── Browser Flow (beta) ────────────────────────────────────────────────────────────

    fun getBrowserFlowEnabledDirect(): Boolean =
        prefs.getBoolean("browser_flow_enabled", false) // beta — opt-in

    fun saveBrowserFlowEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("browser_flow_enabled", enabled).apply()
        _browserFlowEnabled.value = enabled
    }

    // ── Artifacts ──────────────────────────────────────────────────────────────────────

    /** When true, artifact HTML must be fully self-contained (no CDN) so it renders offline. */
    fun getArtifactsOfflineDirect(): Boolean =
        prefs.getBoolean("artifacts_offline", false)

    fun saveArtifactsOffline(enabled: Boolean) {
        prefs.edit().putBoolean("artifacts_offline", enabled).apply()
        _artifactsOffline.value = enabled
    }

    // ── Echo UI ──────────────────────────────────────────────────────────────────────────

    /** Absent or unknown → Balanced (05 §11.1). */
    fun getIntelligentUiLevelDirect(): com.echoflow.weave.core.prompt.IntelligentUiLevel =
        com.echoflow.weave.core.prompt.IntelligentUiLevel.fromStorage(prefs.getString("intelligent_ui_level", null))

    fun setIntelligentUiLevel(level: com.echoflow.weave.core.prompt.IntelligentUiLevel) {
        prefs.edit().putString("intelligent_ui_level", level.storageKey).apply()
        _intelligentUiLevel.value = level
    }

    fun setEchoUiAutoFix(enabled: Boolean) {
        prefs.edit().putBoolean("echoui_autofix", enabled).apply()
        _echoUiAutoFix.value = enabled
    }

    fun setEchoUiScripts(enabled: Boolean) {
        prefs.edit().putBoolean("echoui_scripts", enabled).apply()
        _echoUiScripts.value = enabled
    }

    fun setEchoUiModel(modelId: String?) {
        prefs.edit().apply { if (modelId == null) remove("echoui_model") else putString("echoui_model", modelId) }.apply()
        _echoUiModel.value = modelId
    }

    fun getEchoUiAppEngineDirect(): String =
        prefs.getString("echoui_app_engine", "auto")?.takeIf { it in setOf("auto", "cloud", "local") } ?: "auto"

    fun setEchoUiAppEngine(engine: String) {
        val clean = engine.lowercase().takeIf { it in setOf("auto", "cloud", "local") } ?: "auto"
        prefs.edit().putString("echoui_app_engine", clean).apply()
        _echoUiAppEngine.value = clean
    }

    fun getEchoUiLocalModelDirect(): String? = prefs.getString("echoui_local_model", null)?.takeIf { it.isNotBlank() }

    fun setEchoUiLocalModel(modelId: String?) {
        val clean = modelId?.trim()?.takeIf { it.isNotBlank() }
        prefs.edit().apply { if (clean == null) remove("echoui_local_model") else putString("echoui_local_model", clean) }.apply()
        _echoUiLocalModel.value = clean
    }

    /** "Live UI capability" override for one model (05 §10.3); null = automatic. */
    fun getEchoUiTierOverride(modelId: String): Int? =
        prefs.getInt("echoui_tier_override_$modelId", -1).takeIf { it in 0..4 }

    fun setEchoUiTierOverride(modelId: String, tier: Int?) {
        prefs.edit().apply { if (tier == null) remove("echoui_tier_override_$modelId") else putInt("echoui_tier_override_$modelId", tier) }.apply()
    }

    /** Raw SharedPreferences access for the Echo UI quality record (05 §10.4). */
    fun getEchoUiString(key: String): String? = prefs.getString(key, null)
    fun putEchoUiString(key: String, value: String?) {
        prefs.edit().apply { if (value == null) remove(key) else putString(key, value) }.apply()
    }

    // ── Speech to text ───────────────────────────────────────────────────────────────────

    fun getSttModeDirect(): SttMode = SttMode.fromStorage(prefs.getString("stt_mode", null))

    fun saveSttMode(mode: SttMode) {
        prefs.edit().putString("stt_mode", mode.storageKey).apply()
        _sttMode.value = mode
    }

    fun getSttCloudModelDirect(): String {
        val stored = prefs.getString("stt_cloud_model", SttCatalog.DEFAULT_MODEL_ID).orEmpty()
        val resolved = SttCatalog.resolveAvailable(stored, getCustomProviderConfigDirect()).id
        if (stored != resolved) prefs.edit().putString("stt_cloud_model", resolved).apply()
        return resolved
    }

    fun saveSttCloudModel(id: String) {
        val resolvedId = SttCatalog.resolveAvailable(id, getCustomProviderConfigDirect()).id
        prefs.edit().putString("stt_cloud_model", resolvedId).apply()
        _sttCloudModel.value = resolvedId
    }

    fun getSarvamHinglishEnabledDirect(): Boolean =
        prefs.getBoolean("sarvam_hinglish_enabled", true)

    fun saveSarvamHinglishEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("sarvam_hinglish_enabled", enabled).apply()
        _sarvamHinglishEnabled.value = enabled
    }

    fun getSttRamblerEnabledDirect(): Boolean = prefs.getBoolean("stt_gemini_rambler_enabled", false)

    fun saveSttRamblerEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("stt_gemini_rambler_enabled", enabled).apply()
        _sttRamblerEnabled.value = enabled
    }

    fun getSttScribeSmartEnabledDirect(): Boolean = prefs.getBoolean("stt_scribe_smart_enabled", false)

    fun saveSttScribeSmartEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("stt_scribe_smart_enabled", enabled).apply()
        _sttScribeSmartEnabled.value = enabled
    }

    fun getSttVocabularyDirect(): List<String> =
        DictationVocabulary.decode(prefs.getString(KEY_STT_VOCABULARY, null))

    fun saveSttVocabulary(terms: List<String>) {
        val normalized = DictationVocabulary.normalize(terms)
        prefs.edit().putString(KEY_STT_VOCABULARY, DictationVocabulary.encode(normalized)).apply()
        _sttVocabulary.value = normalized
    }

    // ── App mode ───────────────────────────────────────────────────────────────────────

    fun getAppModeDirect(): AppMode = AppMode.fromStorage(prefs.getString(KEY_APP_MODE, null))

    fun saveAppMode(mode: AppMode) {
        prefs.edit().putString(KEY_APP_MODE, mode.storageKey).apply()
        _appMode.value = mode
    }

    fun getImagineMediaDirect(): ImagineMedia =
        ImagineMedia.fromStorage(prefs.getString(KEY_IMAGINE_MEDIA, null))

    fun saveImagineMedia(media: ImagineMedia) {
        prefs.edit().putString(KEY_IMAGINE_MEDIA, media.storageKey).apply()
        _imagineMedia.value = media
    }

    /**
     * Image framing. Unlike video, OpenRouter image models take their shape from the prompt
     * rather than a parameter, so this is passed to the model as an instruction — which is why
     * it is stored as one of our own labels rather than a provider enum.
     */
    fun getImageAspectRatioDirect(): String =
        prefs.getString(KEY_IMAGE_ASPECT, VideoRequestPolicy.DEFAULT_ASPECT_RATIO).orEmpty()
            .takeIf { it in VideoRequestPolicy.ASPECT_RATIOS } ?: VideoRequestPolicy.DEFAULT_ASPECT_RATIO

    fun saveImageAspectRatio(ratio: String) {
        val clean = ratio.takeIf { it in VideoRequestPolicy.ASPECT_RATIOS }
            ?: VideoRequestPolicy.DEFAULT_ASPECT_RATIO
        prefs.edit().putString(KEY_IMAGE_ASPECT, clean).apply()
        _imageAspectRatio.value = clean
    }

    /**
     * Where each mode was left, remembered separately, as one of three states:
     *
     *  - [ModePosition.Thread] — a conversation was open
     *  - [ModePosition.Blank]  — a blank composer was open. That is a place the user chose to
     *                            be, so it has to be returned to like any other
     *  - [ModePosition.Unset]  — this mode has never been visited
     *
     * Collapsing Blank into Unset is precisely the bug this shape exists to prevent: leaving a
     * fresh composer, switching modes and coming back would silently reopen an old
     * conversation the user had already navigated away from.
     */
    fun getLastPositionDirect(mode: AppMode): ModePosition =
        when (val stored = prefs.getString(positionKey(mode), null)) {
            null, "" -> ModePosition.Unset
            BLANK_POSITION -> ModePosition.Blank
            else -> ModePosition.Thread(stored)
        }

    fun saveLastPosition(mode: AppMode, position: ModePosition) {
        val stored = when (position) {
            is ModePosition.Thread -> position.chatId
            ModePosition.Blank -> BLANK_POSITION
            ModePosition.Unset -> null
        }
        prefs.edit().putString(positionKey(mode), stored).apply()
    }

    private fun positionKey(mode: AppMode) = "last_thread_${mode.storageKey}"

    // ── Image generation ───────────────────────────────────────────────────────────────

    fun getImageGenModelDirect(): String =
        prefs.getString("image_gen_model", DEFAULT_IMAGE_MODEL_ID).orEmpty()

    fun saveImageGenModel(id: String) {
        prefs.edit().putString("image_gen_model", id).apply()
        _imageGenModel.value = id
    }

    // ── Video generation ───────────────────────────────────────────────────────────────
    // Cloud only: OpenRouter is the sole route. There is deliberately no duration setting —
    // the model decides how long each clip runs.

    fun getVideoGenModelDirect(): String =
        prefs.getString("video_gen_model", DEFAULT_VIDEO_MODEL_ID).orEmpty()
            .ifBlank { DEFAULT_VIDEO_MODEL_ID }

    fun saveVideoGenModel(id: String) {
        prefs.edit().putString("video_gen_model", id).apply()
        _videoGenModel.value = id
    }

    fun getVideoAspectRatioDirect(): String =
        prefs.getString("video_aspect_ratio", null).orEmpty().trim()
            .ifEmpty { VideoRequestPolicy.DEFAULT_ASPECT_RATIO }

    fun saveVideoAspectRatio(ratio: String) = saveVideoFraming(
        key = "video_aspect_ratio",
        value = ratio,
        fallback = VideoRequestPolicy.DEFAULT_ASPECT_RATIO,
        state = _videoAspectRatio,
    )

    fun getVideoResolutionDirect(): String =
        prefs.getString("video_resolution", null).orEmpty().trim()
            .ifEmpty { VideoRequestPolicy.DEFAULT_RESOLUTION }

    fun saveVideoResolution(resolution: String) = saveVideoFraming(
        key = "video_resolution",
        value = resolution,
        fallback = VideoRequestPolicy.DEFAULT_RESOLUTION,
        state = _videoResolution,
    )

    /**
     * Stores a framing preference as given, checking only that it is not blank.
     *
     * These used to be validated against [VideoRequestPolicy]'s house lists, which turned a
     * stale constant into a silent veto: the picker offers whatever the *model* declares, so
     * choosing 4K on a model that offers it wrote nothing and snapped the selection back to
     * 720p, with no error and no way to tell why.
     *
     * A store cannot know what any given provider supports, and it does not need to. The
     * reconciliation belongs at request time in [VideoRequestPolicy.resolveResolution], which
     * runs against the actual model's capability set and already downgrades gracefully.
     */
    private fun saveVideoFraming(
        key: String,
        value: String,
        fallback: String,
        state: MutableStateFlow<String>,
    ) {
        val clean = value.trim().ifEmpty { fallback }
        prefs.edit().putString(key, clean).apply()
        state.value = clean
    }

    /** Audio roughly doubles the per-second price, so it starts off and is opt-in. */
    fun getVideoAudioEnabledDirect(): Boolean = prefs.getBoolean("video_generate_audio", false)

    fun saveVideoAudioEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("video_generate_audio", enabled).apply()
        _videoAudioEnabled.value = enabled
    }

    /** Minutes of inactivity before Browser Flow auto-stops the session (cost guard). 0 = off. */
    fun getBrowserIdleMinutesDirect(): Int =
        prefs.getInt("browser_idle_minutes", 3)

    fun saveBrowserIdleMinutes(value: Int) {
        prefs.edit().putInt("browser_idle_minutes", value).apply()
        _browserIdleMinutes.value = value
    }

    /**
     * PR #147 stored `monid` as a search backend. After that merge is reverted, a leftover
     * selection would look like search is on while every key lookup returns empty.
     */
    private fun migrateRemovedMonidSearchSelections() {
        val edit = prefs.edit()
        var changed = false
        if (prefs.getString(KEY_SEARCH_PROVIDER, null) == "monid") {
            edit.putString(KEY_SEARCH_PROVIDER, "off")
            changed = true
        }
        if (prefs.getString(KEY_LAST_SEARCH_PROVIDER, null) == "monid") {
            edit.remove(KEY_LAST_SEARCH_PROVIDER)
            changed = true
        }
        if (prefs.getString(KEY_DEEP_RESEARCH_SEARCH_PROVIDER, null) == "monid") {
            edit.putString(KEY_DEEP_RESEARCH_SEARCH_PROVIDER, "auto")
            changed = true
        }
        if (prefs.contains(KEY_MONID_API_KEY)) {
            edit.remove(KEY_MONID_API_KEY)
            changed = true
        }
        if (changed) edit.apply()
    }

    companion object {
        private const val KEY_APP_MODE = "app_mode"
        private const val KEY_STT_VOCABULARY = "stt_custom_vocabulary"

        /**
         * Marks "a blank composer was open". A reserved token rather than an empty string,
         * because empty is indistinguishable from never-written — and thread ids are UUIDs,
         * so this can never collide with a real one.
         */
        private const val BLANK_POSITION = "__blank__"
        private const val KEY_IMAGINE_MEDIA = "imagine_media"
        private const val KEY_IMAGE_ASPECT = "image_aspect_ratio"
        private const val KEY_SEARCH_PROVIDER = "web_search_provider"
        private const val KEY_SEARCH_SCOPE = "web_search_scope"
        private const val KEY_LAST_SEARCH_PROVIDER = "last_search_provider"
        private const val KEY_DEEP_RESEARCH_SEARCH_PROVIDER = DeepResearchSettingsStore.KEY_SEARCH_PROVIDER
        // v3: stacked copy + labeled buttons. Earlier dismiss keys do not hide this once.
        private const val KEY_ECHOCRAWL_INTRO_DISMISSED = "echocrawl_intro_dismissed_v3"
        const val KEY_INTELLIGENT_UI_INTRO = "intelligent_ui_intro_seen"
        private const val KEY_MONID_API_KEY = "monid_api_key"
        private val WEB_SEARCH_PROVIDERS = setOf(
            "off",
            "openrouter",
            ClientSearchProviders.EXA,
            ClientSearchProviders.PARALLEL,
            ClientSearchProviders.FIRECRAWL,
            ClientSearchProviders.CONTEXT_DEV,
            ClientSearchProviders.ECHOCRAWL,
        )
        const val DEFAULT_MODEL_ID = DefaultChatModels.DEFAULT_MODEL_ID
        const val DEFAULT_IMAGE_MODEL_ID = "google/gemini-2.5-flash-image"

        /** Veo 3.1 Fast: good quality without the flagship's per-second price. */
        const val DEFAULT_VIDEO_MODEL_ID = "google/veo-3.1-fast"
        const val DEFAULT_VIDEO_MODEL_NAME = "Veo 3.1 Fast"
    }
}
