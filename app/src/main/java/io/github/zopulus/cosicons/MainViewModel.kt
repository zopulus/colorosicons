package io.github.zopulus.cosicons

import android.app.Application
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.Toast
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.zopulus.cosicons.core.AiHistoryTurn
import io.github.zopulus.cosicons.core.AiProviderEntry
import io.github.zopulus.cosicons.core.AiReasoningEffort
import io.github.zopulus.cosicons.core.AiRedrawBackend
import io.github.zopulus.cosicons.core.AppDiagnosticLogger
import io.github.zopulus.cosicons.core.AppIconEntry
import io.github.zopulus.cosicons.core.AppUpdateChecker
import io.github.zopulus.cosicons.core.AppUpdateInfo
import io.github.zopulus.cosicons.core.CloudAiConfig
import io.github.zopulus.cosicons.core.CloudAiRedrawEngine
import io.github.zopulus.cosicons.core.CloudChatAttachment
import io.github.zopulus.cosicons.core.CloudMultiRatioSlots
import io.github.zopulus.cosicons.core.CloudPromptEntry
import io.github.zopulus.cosicons.core.CloudRedrawPreviousAssets
import io.github.zopulus.cosicons.core.PromptScope
import io.github.zopulus.cosicons.core.CompanionIconPackBuilder
import io.github.zopulus.cosicons.core.CustomTileSlot
import io.github.zopulus.cosicons.core.FolderBackupItem
import io.github.zopulus.cosicons.core.GeneratedStudioBundle
import io.github.zopulus.cosicons.core.IconPackCornerPreset
import io.github.zopulus.cosicons.core.IconPackStyle
import io.github.zopulus.cosicons.core.IconTargetMode
import io.github.zopulus.cosicons.core.InstalledPackStatus
import io.github.zopulus.cosicons.core.LocalAiExtensionState
import io.github.zopulus.cosicons.core.LocalAiRedrawEngine
import io.github.zopulus.cosicons.core.ManagedByMode
import io.github.zopulus.cosicons.core.OnnxSalientSegmenter
import io.github.zopulus.cosicons.core.PreparedIconLayers
import io.github.zopulus.cosicons.core.PureIconScanner
import io.github.zopulus.cosicons.core.RootDeployer
import io.github.zopulus.cosicons.core.SafeBitmaps
import io.github.zopulus.cosicons.core.StagedByMode
import io.github.zopulus.cosicons.core.StudioStyleConfig
import io.github.zopulus.cosicons.core.UnifiedIconComposer
import io.github.zopulus.cosicons.core.UpdateCheckResult
import io.github.zopulus.cosicons.core.WorkMode
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Collections
import java.util.IdentityHashMap
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import org.json.JSONArray
import org.json.JSONObject

enum class AdaptedFilterTab(val title: String) {
    UNADAPTED("未适配"),
    ADAPTED("已适配"),
    STAGED("待打包"),
}

data class StudioCropRequest(
    val slot: CustomTileSlot,
    val sourceBitmap: Bitmap,
)

data class StudioSession(
    val app: AppIconEntry,
    val targetMode: IconTargetMode,
    val originalPreview240: Bitmap? = null,
    val preparedLayers: PreparedIconLayers? = null,
    val aiBaseBundle: GeneratedStudioBundle? = null,
    val previewBundle: GeneratedStudioBundle? = null,
    val modeSafeRatio: Float,
    val renderedAtRatio: Float,
    val brandTintWhite: Boolean,
    val renderedBrandTintWhite: Boolean = brandTintWhite,
    val customModeEnabled: Boolean = false,
    val customTiles: Map<CustomTileSlot, Bitmap> = emptyMap(),
    val customScale: Float = 1.00f,
    val renderedCustomScale: Float = 1.00f,
    val pendingCrop: StudioCropRequest? = null,
    val isApplyingCrop: Boolean = false,
    val isBottomBleed: Boolean = false,
    val isFullBleed: Boolean = false,
    val isGenerating: Boolean = false,
    val isBusy: Boolean = false,
) {
    val hasCustomImage: Boolean get() = customTiles.isNotEmpty()
}

sealed interface PendingBackupImport {
    val sourceMode: WorkMode
    val appCount: Int
    val displayTime: String?

    data class FromLocal(val item: FolderBackupItem) : PendingBackupImport {
        override val sourceMode: WorkMode get() = item.sourceMode
        override val appCount: Int get() = item.appCount
        override val displayTime: String get() = item.displayTime
    }

    data class FromUri(
        val uri: Uri,
        override val sourceMode: WorkMode,
        override val appCount: Int,
        override val displayTime: String?,
    ) : PendingBackupImport
}

data class CloudModeDraft(
    val bundle: GeneratedStudioBundle,
    val rawBitmap: Bitmap,
    val transparentForeground: Boolean,
    val safeRatio: Float,
    val artBgBitmap: Bitmap? = null,
    val multiRatioSlots: CloudMultiRatioSlots? = null,
)

data class CloudChatMessage(
    val id: Long,
    val isUser: Boolean,
    val mode: IconTargetMode,
    val text: String,
    val backend: AiRedrawBackend = AiRedrawBackend.CLOUD,
    val attachments: List<CloudChatAttachment> = emptyList(),
    val rawModelOutput: String = "",
    val snapshotDraft: CloudModeDraft? = null,
)

data class ChatSlotKey(
    val backend: AiRedrawBackend,
    val mode: IconTargetMode,
) {
    val storageKey: String get() = "${backend.name}_${mode.name}"
}

data class CloudChatSession(
    val app: AppIconEntry,
    val targetMode: IconTargetMode,
    val originalPreview: Bitmap? = null,
    val slotDrafts: Map<ChatSlotKey, CloudModeDraft> = emptyMap(),
    val slotSafeRatios: Map<ChatSlotKey, Float> = emptyMap(),
    val selectedSlots: Map<ChatSlotKey, Set<CustomTileSlot>> = emptyMap(),
    val sendingSlots: Set<ChatSlotKey> = emptySet(),
    val slotErrors: Map<ChatSlotKey, String> = emptyMap(),
    val pendingAttachments: List<CloudChatAttachment> = emptyList(),
    val messages: List<CloudChatMessage> = emptyList(),
    val isApplying: Boolean = false,
    val isReverting: Boolean = false,
    val isRestoringHistory: Boolean = false,
    val pendingInputRestore: Pair<Long, String>? = null,
) {
    val hasAnySending: Boolean get() = sendingSlots.isNotEmpty()
    fun draftFor(backend: AiRedrawBackend, mode: IconTargetMode = targetMode): CloudModeDraft? =
        slotDrafts[ChatSlotKey(backend, mode)]
    fun safeRatioFor(backend: AiRedrawBackend, mode: IconTargetMode = targetMode, fallback: Float = 0.72f): Float =
        slotSafeRatios[ChatSlotKey(backend, mode)] ?: fallback
    fun selectedTilesFor(backend: AiRedrawBackend, mode: IconTargetMode = targetMode): Set<CustomTileSlot> =
        selectedSlots[ChatSlotKey(backend, mode)].orEmpty()
    fun isSendingSlot(backend: AiRedrawBackend, mode: IconTargetMode = targetMode): Boolean =
        ChatSlotKey(backend, mode) in sendingSlots
    fun errorFor(backend: AiRedrawBackend, mode: IconTargetMode = targetMode): String? =
        slotErrors[ChatSlotKey(backend, mode)]
}

@Immutable
data class EditingPromptTarget(
    val entryId: String?,
    val scope: PromptScope,
)

@Immutable
data class BatchProgress(
    val title: String,
    val current: Int,
    val total: Int,
    val currentLabel: String,
)

data class UiState(
    val isLoading: Boolean = true,
    val workMode: WorkMode = WorkMode.NORMAL,
    val packStyle: IconPackStyle = IconPackStyle.DARK,
    val packCornerPreset: IconPackCornerPreset = IconPackCornerPreset.ROUNDED_RECT,
    val packStagedByMode: StagedByMode = StagedByMode(),
    val packPendingByMode: StagedByMode = StagedByMode(),
    val installedPackStatus: InstalledPackStatus = InstalledPackStatus(),
    val showInstallPermissionDialog: Boolean = false,
    val pendingCrossModeBackupImport: PendingBackupImport? = null,
    val showRootColorOs17Warning: Boolean = false,
    val hasRoot: Boolean = false,
    val apps: List<AppIconEntry> = emptyList(),
    val managedByMode: ManagedByMode = ManagedByMode(),
    val stagedByMode: StagedByMode = StagedByMode(),
    val folderBackups: List<FolderBackupItem> = emptyList(),
    // Tab 0: On-Device Icon Generation
    val localMode: IconTargetMode = IconTargetMode.DARK,
    val localAdaptedTab: AdaptedFilterTab = AdaptedFilterTab.UNADAPTED,
    val localQuery: String = "",
    val localSelecting: Boolean = false,
    val localSelectedDark: Set<String> = emptySet(),
    val localSelectedArt: Set<String> = emptySet(),
    val localSelectedMonet: Set<String> = emptySet(),
    val localSelectedStaged: Set<String> = emptySet(),
    // Tab 1: AI Redraw (Local AI vs Cloud AI -> Select App -> Choose Type & Chat)
    val aiRedrawBackend: AiRedrawBackend = AiRedrawBackend.CLOUD,
    val localAiStatus: LocalAiExtensionState = LocalAiExtensionState(),
    val aiHistoryPackages: Set<String> = emptySet(),
    val cloudQuery: String = "",
    val cloudChatSession: CloudChatSession? = null,
    val inFlightChatSessions: Map<String, CloudChatSession> = emptyMap(),
    // Settings & Global State
    val styleConfig: StudioStyleConfig = StudioStyleConfig(),
    val cloudAiConfig: CloudAiConfig = CloudAiConfig(),
    val aiProviders: List<AiProviderEntry> = emptyList(),
    val activeAiProviderId: String = "",
    val fetchedAiModels: List<String> = emptyList(),
    val showModelPickerSheet: Boolean = false,
    val modelPickerProviderId: String = "",
    val promptEntries: List<CloudPromptEntry> = CloudAiRedrawEngine.defaultPromptEntries(),
    val hasCustomizedPrompts: Boolean = false,
    val editingPromptTarget: EditingPromptTarget? = null,
    val autoCheckUpdate: Boolean = true,
    val isCheckingUpdate: Boolean = false,
    val availableUpdate: AppUpdateInfo? = null,
    val batchProgress: BatchProgress? = null,
    val studioSession: StudioSession? = null,
    val busyMessage: String? = null,
    val uxRestorableDark: Set<String> = emptySet(),
    val uxRestorableArt: Set<String> = emptySet(),
    val uxRestorableMonet: Set<String> = emptySet(),
    val uxRestorableAll: Set<String> = emptySet(),
) {
    fun selectedForLocal(mode: IconTargetMode): Set<String> = when (mode) {
        IconTargetMode.DARK -> localSelectedDark
        IconTargetMode.ART_PLUS -> localSelectedArt
        IconTargetMode.MONET -> localSelectedMonet
    }

    fun selectedForTab(mode: IconTargetMode, tab: AdaptedFilterTab): Set<String> =
        if (tab == AdaptedFilterTab.STAGED) localSelectedStaged else selectedForLocal(mode)

    fun safeRatioFor(mode: IconTargetMode): Float = when (mode) {
        IconTargetMode.DARK -> styleConfig.darkSafeRatio
        IconTargetMode.ART_PLUS -> styleConfig.artSafeRatio
        IconTargetMode.MONET -> styleConfig.monetSafeRatio
    }

    fun uxRestorableFor(mode: IconTargetMode): Set<String> = when (mode) {
        IconTargetMode.DARK -> uxRestorableDark
        IconTargetMode.ART_PLUS -> uxRestorableArt
        IconTargetMode.MONET -> uxRestorableMonet
    }

    val hasAnyRootIconsToBackup: Boolean
        get() = uxRestorableAll.isNotEmpty() ||
            stagedByMode.allPackages.isNotEmpty() ||
            apps.any { it.hasUxDark || it.hasUxArtPlus || it.hasUxMonochrome }

    val hasRunningAiChat: Boolean
        get() = cloudChatSession?.hasAnySending == true || inFlightChatSessions.isNotEmpty()
}

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs by lazy { app.getSharedPreferences("monet_prefs", Context.MODE_PRIVATE) }
    private val segmenter = OnnxSalientSegmenter(app)
    private val composer = UnifiedIconComposer(segmenter)
    private val generatedRoot by lazy { File(app.filesDir, "generated_uxicons").apply { mkdirs() } }
    // Byte-bounded 16 MB icon preview cache (instead of unbounded 180-entry bitmap count)
    private val iconCache = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount.coerceAtLeast(1)
    }
    private val emptyFallbackIcon96 by lazy { Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888) }
    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeSystemToast: Toast? = null
    private var batchJob: Job? = null
    private var previewLoadJob: Job? = null
    private var cloudPreviewLoadJob: Job? = null
    private var customPreviewJob: Job? = null
    private var cropLoadJob: Job? = null
    private val historyMutex = Mutex()
    private val refreshMutex = Mutex()
    private val runningCloudChatJobs = ConcurrentHashMap<String, Job>()
    private var localAiDownloadJob: Job? = null
    private var updateCheckJob: Job? = null
    @Volatile private var pendingInstallApk: File? = null
    @Volatile private var pendingReinstallAfterUninstallApk: File? = null
    @Volatile private var pendingInstallAction: (() -> Unit)? = null
    private val companionPackPackageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            val pkg = intent.data?.schemeSpecificPart ?: return
            if (pkg != CompanionIconPackBuilder.COMPANION_PACK_PACKAGE) return
            val appCtx = getApplication<Application>()
            when (action) {
                Intent.ACTION_PACKAGE_REMOVED -> {
                    val replacing = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
                    if (!replacing) {
                        refreshInstalledPackStatusAsync()
                        val nextApk = pendingReinstallAfterUninstallApk
                        if (nextApk != null && nextApk.isFile) {
                            pendingReinstallAfterUninstallApk = null
                            triggerPackInstallOnMain(nextApk)
                        }
                    }
                }
                Intent.ACTION_PACKAGE_ADDED, Intent.ACTION_PACKAGE_REPLACED -> {
                    pendingReinstallAfterUninstallApk = null
                    File(File(appCtx.cacheDir, "shared_apks"), "CosIcons_CompanionPack.apk").delete()
                    refreshInstalledPackStatusAsync()
                    val toastAt = prefs.getLong("pending_pack_install_toast_at_ms", 0L)
                    if (toastAt > 0L && System.currentTimeMillis() - toastAt in 0L..600_000L) {
                        prefs.edit().remove("pending_pack_install_toast_at_ms").apply()
                        postSnack("伴生图标包已安装更新")
                    }
                }
            }
        }
    }
    private val nextMsgId = AtomicLong(System.currentTimeMillis())
    private val warmChatSessions = LinkedHashMap<String, CloudChatSession>(4, 0.75f, true)

    private data class StudioParamTick(
        val sessionAppPkg: String,
        val targetMode: IconTargetMode,
        val safeRatio: Float,
        val brandTintWhite: Boolean,
        val prepared: PreparedIconLayers,
        val includeLargeTiles: Boolean,
        val seq: Long,
    )

    private data class CloudRatioTick(
        val sessionAppPkg: String,
        val slot: ChatSlotKey,
        val draft: CloudModeDraft,
        val safeRatio: Float,
        val seq: Long,
    )

    private val tickSeq = AtomicLong(1L)
    private val studioParamTicks = MutableStateFlow<StudioParamTick?>(null)
    private val runningCloudRatioJobs = ConcurrentHashMap<String, Job>()

    @Volatile
    internal var testSliderRecomposeHook: (suspend (IconTargetMode) -> Unit)? = null

    @Volatile
    internal var testCropApplyHook: (() -> Unit)? = null

    @Volatile
    internal var testSkipPackBuildOnImport: Boolean = false

    private val aiPrefsLock = Any()
    @Volatile
    private var aiPrefsHydrated = false

    private val _studioLiveRatio = MutableStateFlow(0.72f)
    val studioLiveRatio: StateFlow<Float> = _studioLiveRatio.asStateFlow()

    private val _cloudLiveRatio = MutableStateFlow(0.72f)
    val cloudLiveRatio: StateFlow<Float> = _cloudLiveRatio.asStateFlow()

    private data class InitialAiSettingsState(
        val providers: List<AiProviderEntry>,
        val activeProviderId: String,
        val config: CloudAiConfig,
    )

    private fun inferProviderNameFromUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return "自定义供应商"
        return runCatching {
            val withScheme = if (trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true)
            ) {
                trimmed
            } else {
                "https://$trimmed"
            }
            Uri.parse(withScheme).host
                ?.removePrefix("api.")
                ?.removePrefix("www.")
                ?.takeIf { it.isNotBlank() }
        }.getOrNull() ?: "自定义供应商"
    }

    private fun buildDefaultSlotRatios(cfg: StudioStyleConfig): Map<ChatSlotKey, Float> {
        val map = HashMap<ChatSlotKey, Float>(6)
        for (b in AiRedrawBackend.entries) {
            map[ChatSlotKey(b, IconTargetMode.DARK)] = cfg.darkSafeRatio
            map[ChatSlotKey(b, IconTargetMode.ART_PLUS)] = cfg.artSafeRatio
            map[ChatSlotKey(b, IconTargetMode.MONET)] = cfg.monetSafeRatio
        }
        return map
    }

    private fun Job.isInFlight(): Boolean = !isCompleted && !isCancelled

    private fun jobKeyFor(pkg: String, slot: ChatSlotKey): String = "$pkg:${slot.storageKey}"

    private fun hasActiveJobsForPackage(pkg: String): Boolean {
        val prefix = "$pkg:"
        return runningCloudChatJobs.entries.any { it.key.startsWith(prefix) && it.value.isInFlight() }
    }

    private fun cancelJobsForPackage(pkg: String) {
        val prefix = "$pkg:"
        val keys = runningCloudChatJobs.keys().toList().filter { it.startsWith(prefix) }
        for (k in keys) {
            runningCloudChatJobs.remove(k)?.cancel()
        }
        syncKeepAliveService()
    }

    private fun syncKeepAliveService() {
        val activeCnt = runningCloudChatJobs.values.count { it.isInFlight() }
        AiRedrawKeepAliveService.syncActiveCount(getApplication(), activeCnt)
    }

    private fun serializeAiProviders(list: List<AiProviderEntry>): String {
        val arr = JSONArray()
        for (p in list) {
            val modelsArr = JSONArray()
            p.models.distinct().forEach { if (it.isNotBlank()) modelsArr.put(it.trim()) }
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("baseUrl", p.baseUrl)
                    .put("apiKey", p.apiKey)
                    .put("models", modelsArr)
                    .put("selectedModel", p.selectedModel.trim()),
            )
        }
        return arr.toString()
    }

    private fun deserializeAiProviders(rawJson: String): List<AiProviderEntry> {
        return runCatching {
            val arr = JSONArray(rawJson)
            val list = ArrayList<AiProviderEntry>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = if (obj.isNull("id")) "prov_$i" else obj.optString("id", "").ifBlank { "prov_$i" }
                val baseUrl = if (obj.isNull("baseUrl")) "" else obj.optString("baseUrl", "").trim()
                if (baseUrl.isEmpty()) continue
                val name = (if (obj.isNull("name")) "" else obj.optString("name", "").trim())
                    .ifBlank { inferProviderNameFromUrl(baseUrl) }
                val apiKey = if (obj.isNull("apiKey")) "" else obj.optString("apiKey", "").trim()
                val mArr = obj.optJSONArray("models")
                val models = ArrayList<String>()
                if (mArr != null) {
                    for (j in 0 until mArr.length()) {
                        if (mArr.isNull(j)) continue
                        val m = mArr.optString(j, "").trim()
                        if (m.isNotEmpty()) models.add(m)
                    }
                }
                val distinctModels = models.distinct()
                val sel = (if (obj.isNull("selectedModel")) "" else obj.optString("selectedModel", "").trim())
                    .ifBlank { distinctModels.firstOrNull().orEmpty() }
                list.add(
                    AiProviderEntry(
                        id = id,
                        name = name,
                        baseUrl = baseUrl,
                        apiKey = apiKey,
                        models = distinctModels,
                        selectedModel = sel,
                    ),
                )
            }
            list
        }.getOrDefault(emptyList())
    }

    private fun loadInitialAiStateFromPrefs(): InitialAiSettingsState {
        val effortRaw = prefs.getString("ai_reasoning_effort", AiReasoningEffort.FOLLOW_MODEL.name).orEmpty()
        val effort = runCatching { AiReasoningEffort.valueOf(effortRaw) }.getOrDefault(AiReasoningEffort.FOLLOW_MODEL)

        val storedJson = prefs.getString("ai_providers_v1", null)
        val hasLegacyKeys = prefs.contains("ai_protocol") ||
            prefs.contains("ai_base_url") ||
            prefs.contains("ai_api_key") ||
            prefs.contains("ai_model")

        val providers = if (storedJson != null) {
            if (hasLegacyKeys) {
                prefs.edit()
                    .remove("ai_protocol")
                    .remove("ai_base_url")
                    .remove("ai_api_key")
                    .remove("ai_model")
                    .apply()
            }
            deserializeAiProviders(storedJson)
        } else {
            val legacyGemini = prefs.getString("ai_protocol", null) == "GEMINI_NATIVE"
            val defUrl = if (legacyGemini) "https://generativelanguage.googleapis.com" else "https://api.openai.com"
            val legacyUrl = (prefs.getString("ai_base_url", defUrl) ?: defUrl).trim()
            val legacyKey = (prefs.getString("ai_api_key", "") ?: "").trim()
            val legacyModel = (prefs.getString("ai_model", "gpt-4o") ?: "gpt-4o").trim()
            if (legacyKey.isNotEmpty() || (legacyUrl.isNotEmpty() && legacyUrl != "https://api.openai.com")) {
                val migrated = listOf(
                    AiProviderEntry(
                        id = "prov_migrated",
                        name = inferProviderNameFromUrl(legacyUrl),
                        baseUrl = legacyUrl,
                        apiKey = legacyKey,
                        models = listOfNotNull(legacyModel.takeIf { it.isNotEmpty() }),
                        selectedModel = legacyModel,
                    ),
                )
                prefs.edit()
                    .putString("ai_providers_v1", serializeAiProviders(migrated))
                    .putString("ai_active_provider_id", "prov_migrated")
                    .remove("ai_protocol")
                    .remove("ai_base_url")
                    .remove("ai_api_key")
                    .remove("ai_model")
                    .apply()
                migrated
            } else {
                if (hasLegacyKeys) {
                    prefs.edit()
                        .remove("ai_protocol")
                        .remove("ai_base_url")
                        .remove("ai_api_key")
                        .remove("ai_model")
                        .apply()
                }
                emptyList()
            }
        }

        val savedActiveId = prefs.getString("ai_active_provider_id", "").orEmpty()
        val activeProv = providers.firstOrNull { it.id == savedActiveId } ?: providers.firstOrNull()
        val activeId = activeProv?.id.orEmpty()
        val resolvedModel = when {
            activeProv == null -> ""
            activeProv.selectedModel.isNotEmpty() && (activeProv.models.isEmpty() || activeProv.models.contains(activeProv.selectedModel)) ->
                activeProv.selectedModel
            else -> activeProv.models.firstOrNull().orEmpty()
        }
        val cfg = CloudAiConfig(
            baseUrl = activeProv?.baseUrl.orEmpty().ifBlank { "https://api.openai.com" },
            apiKey = activeProv?.apiKey.orEmpty(),
            modelName = resolvedModel,
            reasoningEffort = effort,
        )
        return InitialAiSettingsState(
            providers = providers,
            activeProviderId = activeId,
            config = cfg,
        )
    }

    private fun persistAiProvidersAndSyncState(
        providers: List<AiProviderEntry>,
        preferredActiveProviderId: String,
        preferredModelName: String,
        effort: AiReasoningEffort,
    ) {
        val rawActiveProv = providers.firstOrNull { it.id == preferredActiveProviderId } ?: providers.firstOrNull()
        val resolvedActiveId = rawActiveProv?.id.orEmpty()
        val resolvedModel = when {
            rawActiveProv == null -> ""
            preferredModelName.isNotBlank() && (rawActiveProv.models.isEmpty() || rawActiveProv.models.contains(preferredModelName.trim())) ->
                preferredModelName.trim()
            rawActiveProv.selectedModel.isNotBlank() && (rawActiveProv.models.isEmpty() || rawActiveProv.models.contains(rawActiveProv.selectedModel)) ->
                rawActiveProv.selectedModel
            else -> rawActiveProv.models.firstOrNull().orEmpty()
        }
        val syncedProviders = providers.map { p ->
            if (p.id == resolvedActiveId && resolvedModel.isNotEmpty()) {
                p.copy(selectedModel = resolvedModel)
            } else {
                p
            }
        }
        val activeProv = syncedProviders.firstOrNull { it.id == resolvedActiveId }
        val nextCfg = CloudAiConfig(
            baseUrl = activeProv?.baseUrl.orEmpty().ifBlank { "https://api.openai.com" },
            apiKey = activeProv?.apiKey.orEmpty(),
            modelName = resolvedModel,
            reasoningEffort = effort,
        )
        AppDiagnosticLogger.registerSecrets(syncedProviders.map { it.apiKey })
        prefs.edit()
            .remove("ai_protocol")
            .remove("ai_base_url")
            .remove("ai_api_key")
            .remove("ai_model")
            .putString("ai_providers_v1", serializeAiProviders(syncedProviders))
            .putString("ai_active_provider_id", resolvedActiveId)
            .putString("ai_reasoning_effort", effort.name)
            .apply()
        _state.update {
            it.copy(
                aiProviders = syncedProviders,
                activeAiProviderId = resolvedActiveId,
                cloudAiConfig = nextCfg,
            )
        }
    }

    private fun loadAiRedrawBackendFromPrefs(): AiRedrawBackend {
        val raw = prefs.getString("ai_redraw_backend", AiRedrawBackend.CLOUD.name).orEmpty()
        return runCatching { AiRedrawBackend.valueOf(raw) }.getOrDefault(AiRedrawBackend.CLOUD)
    }

    private fun loadWorkModeFromPrefs(): WorkMode {
        val raw = prefs.getString("work_mode", WorkMode.NORMAL.name).orEmpty()
        return runCatching { WorkMode.valueOf(raw) }.getOrDefault(WorkMode.NORMAL)
    }

    private fun loadPackCornerFromPrefs(): IconPackCornerPreset {
        val raw = prefs.getString("pack_corner_preset", IconPackCornerPreset.ROUNDED_RECT.name)
        return IconPackCornerPreset.fromStoredName(raw)
    }

    private fun loadPackStyleFromPrefs(): IconPackStyle {
        val raw = prefs.getString("pack_style", null)
        val hasLegacyMonet = prefs.contains("pack_use_monet")
        val legacyMonet = prefs.getBoolean("pack_use_monet", false)
        val resolved = IconPackStyle.fromStoredName(raw, legacyMonet)
        if (hasLegacyMonet) {
            prefs.edit()
                .putString("pack_style", resolved.name)
                .remove("pack_use_monet")
                .apply()
        }
        return resolved
    }

    private fun ensureAiStateHydrated() {
        if (aiPrefsHydrated) return
        synchronized(aiPrefsLock) {
            if (aiPrefsHydrated) return
            val initialAiState = loadInitialAiStateFromPrefs()
            AppDiagnosticLogger.registerSecrets(
                initialAiState.providers.map { it.apiKey } + initialAiState.config.apiKey,
            )
            _state.update {
                it.copy(
                    cloudAiConfig = initialAiState.config,
                    aiProviders = initialAiState.providers,
                    activeAiProviderId = initialAiState.activeProviderId,
                )
            }
            aiPrefsHydrated = true
        }
    }

    private fun buildInitialUiStateSync(): UiState {
        val autoCheck = prefs.getBoolean("auto_check_update", true)
        val initialStyle = loadPackStyleFromPrefs()
        return UiState(
            workMode = loadWorkModeFromPrefs(),
            aiRedrawBackend = loadAiRedrawBackendFromPrefs(),
            packStyle = initialStyle,
            packCornerPreset = loadPackCornerFromPrefs(),
            styleConfig = StudioStyleConfig(
                darkSafeRatio = prefs.getFloat("dark_safe_ratio", 0.72f),
                artSafeRatio = prefs.getFloat("art_safe_ratio", 0.72f),
                monetSafeRatio = prefs.getFloat("monet_safe_ratio", 0.72f),
                tintPureWhiteForegroundWithBrand = prefs.getBoolean("brand_tint_white", true),
            ),
            autoCheckUpdate = autoCheck,
        )
    }

    private val _state = MutableStateFlow(buildInitialUiStateSync())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        runCatching {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REPLACED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addDataScheme("package")
            }
            ContextCompat.registerReceiver(
                app,
                companionPackPackageReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED,
            )
        }
        if (_state.value.autoCheckUpdate) {
            viewModelScope.launch {
                delay(1600L)
                if (_state.value.autoCheckUpdate) {
                    checkForAppUpdate(manual = false)
                }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            ensureAiStateHydrated()
            AppDiagnosticLogger.info(
                "App",
                "启动初始化 ver=${AppUpdateChecker.APP_VERSION_DISPLAY}, workMode=${_state.value.workMode.name}",
            )
            val appCtx = getApplication<Application>()
            // 1. SWR instant local snapshot hydration (~2ms, before PackageManager scan)
            val cachedApps = PureIconScanner.loadCachedAppSnapshot(appCtx)
            val managed = RootDeployer.getManagedByMode(appCtx)
            val staged = RootDeployer.scanModuleStage(appCtx)
            val packStaged = CompanionIconPackBuilder.scanPackStage(appCtx)
            val packStatus = CompanionIconPackBuilder.queryInstalledPackStatus(appCtx)
            val packPending = CompanionIconPackBuilder.scanPendingPackStage(appCtx, packStatus)
            val backups = RootDeployer.listFolderBackups(appCtx)
            val loadedPromptEntries = CloudAiRedrawEngine.loadPromptEntries(appCtx)
            val hasCustomPrompts = CloudAiRedrawEngine.hasAnyPromptCustomization(loadedPromptEntries)
            val localAiExt = LocalAiRedrawEngine.inspectState(appCtx)
            val historyPkgs = AiChatHistoryStore.scanPackagesWithHistory(appCtx)
            _state.update { s ->
                s.copy(
                    isLoading = cachedApps.isEmpty(),
                    apps = if (cachedApps.isNotEmpty()) cachedApps else s.apps,
                    managedByMode = managed,
                    stagedByMode = staged,
                    packStagedByMode = packStaged,
                    packPendingByMode = packPending,
                    installedPackStatus = packStatus,
                    folderBackups = backups,
                    promptEntries = loadedPromptEntries,
                    hasCustomizedPrompts = hasCustomPrompts,
                    localAiStatus = localAiExt,
                    aiHistoryPackages = historyPkgs,
                    uxRestorableDark = managed.dark,
                    uxRestorableArt = managed.artPlus,
                    uxRestorableMonet = managed.monet,
                    uxRestorableAll = managed.allPackages,
                )
            }
            // 2. Background incremental PackageManager reconciliation (zero su in NORMAL mode)
            refreshAppListInternal(showSpinner = false)
        }
        viewModelScope.launch {
            studioParamTicks.collectLatest { tick ->
                if (tick == null) return@collectLatest
                val snapSession = _state.value.studioSession ?: return@collectLatest
                if (snapSession.app.packageName != tick.sessionAppPkg) return@collectLatest
                if (snapSession.targetMode != tick.targetMode) return@collectLatest
                if (snapSession.hasCustomImage || snapSession.customModeEnabled) return@collectLatest
                val prepared = tick.prepared
                if (snapSession.preparedLayers !== prepared) return@collectLatest
                val baseBundle = snapSession.aiBaseBundle ?: snapSession.previewBundle ?: return@collectLatest
                val base = _state.value.styleConfig
                val cfg = when (tick.targetMode) {
                    IconTargetMode.DARK -> base.copy(
                        darkSafeRatio = tick.safeRatio,
                        tintPureWhiteForegroundWithBrand = tick.brandTintWhite,
                    )
                    IconTargetMode.ART_PLUS -> base.copy(artSafeRatio = tick.safeRatio)
                    IconTargetMode.MONET -> base.copy(monetSafeRatio = tick.safeRatio)
                }
                val recomposed = try {
                    withContext(Dispatchers.Default) {
                        testSliderRecomposeHook?.invoke(tick.targetMode)
                        composer.recomposeSingleMode(
                            prepared = prepared,
                            baseBundle = baseBundle,
                            mode = tick.targetMode,
                            config = cfg,
                            includeLargeTiles = tick.includeLargeTiles,
                        )
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    AppDiagnosticLogger.warn("StudioPreview", "重算安全区比例失败 pkg=${tick.sessionAppPkg}", t)
                    return@collectLatest
                }
                var accepted = false
                _state.update { st ->
                    val s = st.studioSession ?: return@update st
                    if (s.app.packageName != tick.sessionAppPkg || s.targetMode != tick.targetMode) return@update st
                    if (s.hasCustomImage || s.customModeEnabled) return@update st
                    if (s.preparedLayers !== prepared) return@update st
                    if (abs(s.modeSafeRatio - tick.safeRatio) >= 0.002f || s.brandTintWhite != tick.brandTintWhite) {
                        return@update st
                    }
                    accepted = true
                    st.copy(
                        studioSession = s.copy(
                            aiBaseBundle = recomposed,
                            previewBundle = recomposed,
                            modeSafeRatio = tick.safeRatio,
                            renderedAtRatio = tick.safeRatio,
                            brandTintWhite = tick.brandTintWhite,
                            renderedBrandTintWhite = tick.brandTintWhite,
                        ),
                    )
                }
                if (!accepted) {
                    val keep = _state.value.studioSession?.let {
                        it.previewBundle?.allBitmaps().orEmpty() +
                            it.aiBaseBundle?.allBitmaps().orEmpty() +
                            it.preparedLayers?.plateBitmaps().orEmpty()
                    }.orEmpty()
                    recomposed.recycleOwnedBitmaps(preserve = keep)
                }
            }
        }
    }

    private fun cancelCloudRatioJobsForPackage(pkg: String? = null) {
        if (pkg == null) {
            for (job in runningCloudRatioJobs.values) {
                job.cancel()
            }
            runningCloudRatioJobs.clear()
            return
        }
        val prefix = "$pkg:"
        val keys = runningCloudRatioJobs.keys.filter { it.startsWith(prefix) }
        for (k in keys) {
            runningCloudRatioJobs.remove(k)?.cancel()
        }
    }

    private fun launchCloudRatioRecompose(tick: CloudRatioTick) {
        val jobKey = jobKeyFor(tick.sessionAppPkg, tick.slot)
        runningCloudRatioJobs.remove(jobKey)?.cancel()
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                val snapChat = _state.value.cloudChatSession ?: return@launch
                if (snapChat.app.packageName != tick.sessionAppPkg) return@launch
                val slot = tick.slot
                val draft = tick.draft
                if (snapChat.slotDrafts[slot] !== draft) return@launch
                if (draft.rawBitmap.isRecycled) return@launch
                val baseCfg = _state.value.styleConfig
                val cfg = when (slot.mode) {
                    IconTargetMode.DARK -> baseCfg.copy(darkSafeRatio = tick.safeRatio)
                    IconTargetMode.ART_PLUS -> baseCfg.copy(artSafeRatio = tick.safeRatio)
                    IconTargetMode.MONET -> baseCfg.copy(monetSafeRatio = tick.safeRatio)
                }
                val includeLarge = _state.value.workMode == WorkMode.ROOT
                val recomposed = try {
                    withContext(Dispatchers.Default) {
                        testSliderRecomposeHook?.invoke(slot.mode)
                        composer.composeFromCloudRedraw(
                            aiBitmap = draft.rawBitmap,
                            alreadyTransparentForeground = draft.transparentForeground,
                            targetMode = slot.mode,
                            baseBundle = null,
                            config = cfg,
                            artBgBitmap = draft.artBgBitmap,
                            multiRatioSlots = draft.multiRatioSlots,
                            includeLargeTiles = includeLarge,
                        )
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    AppDiagnosticLogger.warn("AiPreview", "重算 AI 重绘比例失败 pkg=${tick.sessionAppPkg}", t)
                    return@launch
                }
                var savedSnapshot: CloudChatSession? = null
                var accepted = false
                _state.update { st ->
                    val s = st.cloudChatSession ?: return@update st
                    if (s.app.packageName != tick.sessionAppPkg) return@update st
                    if (s.slotDrafts[slot] !== draft) return@update st
                    val desiredRatio = s.slotSafeRatios[slot]
                    if (desiredRatio != null && abs(desiredRatio - tick.safeRatio) >= 0.002f) {
                        return@update st
                    }
                    accepted = true
                    val updatedDraft = draft.copy(bundle = recomposed, safeRatio = tick.safeRatio)
                    val syncedMessages = if (s.messages.any { it.snapshotDraft === draft }) {
                        s.messages.map { m -> if (m.snapshotDraft === draft) m.copy(snapshotDraft = updatedDraft) else m }
                    } else {
                        s.messages
                    }
                    val nextSession = s.copy(
                        slotDrafts = s.slotDrafts + (slot to updatedDraft),
                        messages = syncedMessages,
                    )
                    savedSnapshot = nextSession
                    st.copy(cloudChatSession = nextSession)
                }
                if (!accepted) {
                    recomposed.recycleOwnedBitmaps()
                }
                savedSnapshot?.let { persistChatSessionAsync(it) }
            } finally {
                runningCloudRatioJobs.remove(jobKey, coroutineContext[Job])
            }
        }
        runningCloudRatioJobs[jobKey] = job
        job.start()
    }

    private fun postSnack(msg: String) {
        mainHandler.post {
            activeSystemToast?.cancel()
            activeSystemToast = Toast.makeText(getApplication(), msg, Toast.LENGTH_SHORT).also {
                it.show()
            }
        }
    }

    fun notifyToast(msg: String) {
        postSnack(msg)
    }

    fun openGitHubFeedback() {
        val snap = _state.value
        viewModelScope.launch(Dispatchers.IO) {
            val appCtx = getApplication<Application>()
            val url = AppDiagnosticLogger.buildGitHubFeedbackUrl(
                context = appCtx,
                workMode = snap.workMode,
                hasRoot = snap.hasRoot,
                packStatus = snap.installedPackStatus,
            )
            mainHandler.post {
                runCatching {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    appCtx.startActivity(intent)
                }.onFailure { e ->
                    AppDiagnosticLogger.warn("Feedback", "无法调起浏览器打开 GitHub Issue", e)
                    postSnack("无法打开浏览器，请访问 GitHub 提交反馈")
                }
            }
        }
    }

    fun exportDiagnosticLogToDownloads(reportText: String) {
        viewModelScope.launch(Dispatchers.IO) {
            AppDiagnosticLogger.saveReportToDownloads(getApplication(), reportText).fold(
                onSuccess = { path -> postSnack("诊断日志已保存至 $path") },
                onFailure = { e ->
                    AppDiagnosticLogger.error("DiagExport", "保存诊断日志至下载目录失败", e)
                    postSnack("导出失败：${e.message}")
                },
            )
        }
    }

    fun shareDiagnosticLog(reportText: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val appCtx = getApplication<Application>()
            AppDiagnosticLogger.buildShareReportIntent(appCtx, reportText).fold(
                onSuccess = { chooserIntent ->
                    mainHandler.post {
                        runCatching { appCtx.startActivity(chooserIntent) }
                            .onFailure { e -> postSnack("无法调起系统分享：${e.message}") }
                    }
                },
                onFailure = { e ->
                    AppDiagnosticLogger.error("DiagShare", "生成诊断日志分享文件失败", e)
                    postSnack("分享失败：${e.message}")
                },
            )
        }
    }

    fun peekCachedAppIcon(packageName: String): Bitmap? =
        iconCache.get(_state.value.workMode.name + ":" + packageName)?.takeIf { !it.isRecycled }

    suspend fun getOrLoadAppIcon(packageName: String): Bitmap = withContext(Dispatchers.IO) {
        val mode = _state.value.workMode
        val key = mode.name + ":" + packageName
        iconCache.get(key)?.takeIf { !it.isRecycled }?.let { return@withContext it }
        val bmp = PureIconScanner.extractPreview240(getApplication(), packageName)
            ?: return@withContext emptyFallbackIcon96
        if (_state.value.workMode == mode) iconCache.put(key, bmp)
        bmp
    }

    // -----------------------------------------------------------------------
    // Tab 0 Controls (On-Device Generation + Multi-Select)
    // -----------------------------------------------------------------------

    fun setLocalMode(mode: IconTargetMode) {
        _state.update { s ->
            if (s.localMode == mode) {
                s
            } else if (s.workMode == WorkMode.NORMAL && s.localAdaptedTab == AdaptedFilterTab.STAGED) {
                s.copy(
                    localMode = mode,
                    localSelecting = false,
                    localSelectedStaged = emptySet(),
                )
            } else {
                s.copy(localMode = mode)
            }
        }
    }

    fun setLocalAdaptedTab(tab: AdaptedFilterTab) {
        _state.update { s ->
            if (s.localAdaptedTab == tab) {
                s
            } else {
                val crossingStagedBoundary =
                    (s.localAdaptedTab == AdaptedFilterTab.STAGED) != (tab == AdaptedFilterTab.STAGED)
                if (crossingStagedBoundary) {
                    s.copy(
                        localAdaptedTab = tab,
                        localSelecting = false,
                        localSelectedDark = emptySet(),
                        localSelectedArt = emptySet(),
                        localSelectedMonet = emptySet(),
                        localSelectedStaged = emptySet(),
                    )
                } else {
                    s.copy(localAdaptedTab = tab)
                }
            }
        }
    }

    fun setLocalQuery(q: String) {
        _state.update { it.copy(localQuery = q) }
    }

    fun setCloudQuery(q: String) {
        _state.update { it.copy(cloudQuery = q) }
    }

    fun enterLocalMultiSelect(initialPkg: String? = null) {
        _state.update { s ->
            if (s.localAdaptedTab == AdaptedFilterTab.STAGED) {
                val next = if (initialPkg != null) s.localSelectedStaged + initialPkg else s.localSelectedStaged
                s.copy(localSelecting = true, localSelectedStaged = next)
            } else {
                val mode = s.localMode
                val nextSet = if (initialPkg != null) s.selectedForLocal(mode) + initialPkg else s.selectedForLocal(mode)
                updateLocalSelectedSet(s.copy(localSelecting = true), mode, nextSet)
            }
        }
    }

    fun enterLocalMultiSelectFromSearch(initialPkg: String) {
        _state.update { s ->
            if (s.localAdaptedTab == AdaptedFilterTab.STAGED) {
                val stagedBucket = if (s.workMode == WorkMode.NORMAL) {
                    s.packStagedByMode.forMode(s.localMode)
                } else {
                    s.stagedByMode.allPackages
                }
                if (stagedBucket.contains(initialPkg)) {
                    s.copy(
                        localSelecting = true,
                        localSelectedStaged = s.localSelectedStaged + initialPkg,
                    )
                } else {
                    val mode = s.localMode
                    val nextSet = s.selectedForLocal(mode) + initialPkg
                    updateLocalSelectedSet(
                        s.copy(
                            localAdaptedTab = AdaptedFilterTab.UNADAPTED,
                            localSelecting = true,
                            localSelectedStaged = emptySet(),
                        ),
                        mode,
                        nextSet,
                    )
                }
            } else {
                val mode = s.localMode
                val nextSet = s.selectedForLocal(mode) + initialPkg
                updateLocalSelectedSet(s.copy(localSelecting = true), mode, nextSet)
            }
        }
    }

    internal fun setAppsForTest(apps: List<AppIconEntry>) {
        _state.update { it.copy(isLoading = false, apps = apps) }
    }

    fun exitLocalMultiSelect() {
        _state.update {
            it.copy(
                localSelecting = false,
                localSelectedDark = emptySet(),
                localSelectedArt = emptySet(),
                localSelectedMonet = emptySet(),
                localSelectedStaged = emptySet(),
            )
        }
    }

    fun toggleLocalSelection(mode: IconTargetMode, pkg: String) {
        _state.update { s ->
            if (s.localAdaptedTab == AdaptedFilterTab.STAGED) {
                val cur = s.localSelectedStaged.toMutableSet()
                if (!cur.add(pkg)) cur.remove(pkg)
                s.copy(localSelectedStaged = cur)
            } else {
                val cur = s.selectedForLocal(mode).toMutableSet()
                if (!cur.add(pkg)) cur.remove(pkg)
                updateLocalSelectedSet(s, mode, cur)
            }
        }
    }

    fun selectAllLocalVisible(mode: IconTargetMode, visibleApps: List<AppIconEntry>) {
        _state.update { s ->
            val visSet = visibleApps.mapTo(HashSet()) { it.packageName }
            if (s.localAdaptedTab == AdaptedFilterTab.STAGED) {
                val cur = s.localSelectedStaged
                val allSel = visSet.isNotEmpty() && cur.containsAll(visSet)
                val next = if (allSel) cur - visSet else cur + visSet
                s.copy(localSelectedStaged = next)
            } else {
                val cur = s.selectedForLocal(mode)
                val allSel = visSet.isNotEmpty() && cur.containsAll(visSet)
                val next = if (allSel) cur - visSet else cur + visSet
                updateLocalSelectedSet(s, mode, next)
            }
        }
    }

    private fun updateLocalSelectedSet(s: UiState, mode: IconTargetMode, set: Set<String>): UiState = when (mode) {
        IconTargetMode.DARK -> s.copy(localSelectedDark = set)
        IconTargetMode.ART_PLUS -> s.copy(localSelectedArt = set)
        IconTargetMode.MONET -> s.copy(localSelectedMonet = set)
    }

    fun refreshAppList() {
        viewModelScope.launch(Dispatchers.IO) {
            refreshAppListInternal(showSpinner = _state.value.apps.isEmpty())
        }
    }

    fun dismissRootColorOs17Warning() {
        _state.update { it.copy(showRootColorOs17Warning = false) }
    }

    fun requestSwitchWorkMode(target: WorkMode, confirmNonCos17: Boolean = false) {
        if (target == WorkMode.ROOT) {
            if (!PureIconScanner.isSupportedRootColorOs && !confirmNonCos17) {
                _state.update { it.copy(showRootColorOs17Warning = true) }
                return
            }
            prefs.edit().putString("work_mode", WorkMode.ROOT.name).apply()
            _state.update {
                it.copy(
                    workMode = WorkMode.ROOT,
                    showRootColorOs17Warning = false,
                    localSelecting = false,
                    localSelectedDark = emptySet(),
                    localSelectedArt = emptySet(),
                    localSelectedMonet = emptySet(),
                    localSelectedStaged = emptySet(),
                )
            }
            viewModelScope.launch(Dispatchers.IO) {
                hydrateAllCachedArtPlusDraftsForRoot()
                val rootOk = RootDeployer.checkRootAccess()
                AppDiagnosticLogger.info("WorkMode", "切换至 ROOT 模式 (hasRoot=$rootOk)")
                if (!rootOk) {
                    AppDiagnosticLogger.warn("Root", "切换至 ROOT 模式但未获得 Root 授权")
                    postSnack("未检测到 Root 权限，ROOT 模式功能需授权后生效")
                }
                refreshAppListInternal(showSpinner = false)
            }
        } else {
            AppDiagnosticLogger.info("WorkMode", "切换至普通模式 (伴生图标包)")
            prefs.edit().putString("work_mode", WorkMode.NORMAL.name).apply()
            _state.update {
                it.copy(
                    workMode = WorkMode.NORMAL,
                    showRootColorOs17Warning = false,
                    localSelecting = false,
                    localSelectedDark = emptySet(),
                    localSelectedArt = emptySet(),
                    localSelectedMonet = emptySet(),
                    localSelectedStaged = emptySet(),
                )
            }
            viewModelScope.launch(Dispatchers.IO) {
                refreshAppListInternal(showSpinner = false)
            }
        }
    }

    fun updatePackStyle(style: IconPackStyle) {
        if (_state.value.busyMessage != null) return
        prefs.edit().putString("pack_style", style.name).apply()
        _state.update { it.copy(packStyle = style) }
    }

    fun updatePackCornerPreset(preset: IconPackCornerPreset) {
        if (_state.value.busyMessage != null) return
        prefs.edit().putString("pack_corner_preset", preset.name).apply()
        _state.update { it.copy(packCornerPreset = preset) }
    }

    fun openSystemIconStyleSettings() {
        val appCtx = getApplication<Application>()
        if (!CompanionIconPackBuilder.openColorOsIconStyleSettings(appCtx)) {
            postSnack("请长按桌面空白处 → 图标 → 选用「ColorOS 图标工坊」")
        }
    }

    private fun runWithInstallPermission(action: () -> Unit) {
        val appCtx = getApplication<Application>()
        if (appCtx.packageManager.canRequestPackageInstalls()) {
            action()
        } else {
            pendingInstallAction = action
            _state.update { it.copy(showInstallPermissionDialog = true) }
        }
    }

    fun dismissInstallPermissionDialog() {
        pendingInstallAction = null
        pendingInstallApk = null
        _state.update { it.copy(showInstallPermissionDialog = false) }
    }

    fun confirmOpenInstallPermissionSettings() {
        val appCtx = getApplication<Application>()
        _state.update { it.copy(showInstallPermissionDialog = false) }
        CompanionIconPackBuilder.openUnknownSourcesPermissionSettings(appCtx)
    }

    private fun refreshInstalledPackStatusAsync() {
        val appCtx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val packStatus = CompanionIconPackBuilder.queryInstalledPackStatus(appCtx)
            val packStaged = CompanionIconPackBuilder.scanPackStage(appCtx)
            val packPending = CompanionIconPackBuilder.scanPendingPackStage(appCtx, packStatus)
            _state.update {
                it.copy(
                    installedPackStatus = packStatus,
                    packStagedByMode = packStaged,
                    packPendingByMode = packPending,
                )
            }
        }
    }

    private fun triggerPackInstallOnMain(apkFile: File) {
        mainHandler.post {
            val appCtx = getApplication<Application>()
            if (appCtx.packageManager.canRequestPackageInstalls()) {
                pendingInstallApk = null
                if (CompanionIconPackBuilder.hasInstalledPackSignatureMismatch(appCtx)) {
                    pendingReinstallAfterUninstallApk = apkFile
                    postSnack("检测到旧版伴生图标包签名不一致，请先确认卸载后自动安装")
                    CompanionIconPackBuilder.launchUninstallCompanionPack(appCtx)
                } else {
                    CompanionIconPackBuilder.launchApkInstaller(appCtx, apkFile)
                }
            } else {
                pendingInstallApk = apkFile
                _state.update { it.copy(showInstallPermissionDialog = true) }
            }
        }
    }

    fun onActivityResumed() {
        val appCtx = getApplication<Application>()
        val pendingAfterUninstall = pendingReinstallAfterUninstallApk
        if (pendingAfterUninstall != null &&
            pendingAfterUninstall.isFile &&
            !CompanionIconPackBuilder.isCompanionPackInstalled(appCtx)
        ) {
            pendingReinstallAfterUninstallApk = null
            triggerPackInstallOnMain(pendingAfterUninstall)
        }
        if (appCtx.packageManager.canRequestPackageInstalls()) {
            val resumeApk = pendingInstallApk
            val resumeAction = pendingInstallAction
            if (resumeApk != null && resumeApk.isFile) {
                pendingInstallApk = null
                pendingInstallAction = null
                triggerPackInstallOnMain(resumeApk)
            } else if (resumeAction != null) {
                pendingInstallAction = null
                resumeAction()
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            val packStatus = CompanionIconPackBuilder.queryInstalledPackStatus(appCtx)
            val packStaged = CompanionIconPackBuilder.scanPackStage(appCtx)
            val packPending = CompanionIconPackBuilder.scanPendingPackStage(appCtx, packStatus)
            _state.update {
                it.copy(
                    installedPackStatus = packStatus,
                    packStagedByMode = packStaged,
                    packPendingByMode = packPending,
                )
            }
            val snap = _state.value
            if (snap.workMode == WorkMode.ROOT && !snap.hasRoot) {
                refreshAppListInternal(showSpinner = false)
            }
        }
    }

    private suspend fun refreshAppListInternal(showSpinner: Boolean) = refreshMutex.withLock {
        withContext(Dispatchers.IO) {
            if (showSpinner) {
                _state.update { it.copy(isLoading = true) }
            }
            val appCtx = getApplication<Application>()
            val isRootMode = _state.value.workMode == WorkMode.ROOT
            val rootOk = if (isRootMode) RootDeployer.checkRootAccess() else false
            var managed = RootDeployer.getManagedByMode(appCtx)
            if (isRootMode && rootOk) {
                RootDeployer.ensureSelfUxIcons(appCtx)
                RootDeployer.syncManagedActivityAliasPrefixes(appCtx, managed)
            }
            val uxState = if (isRootMode && rootOk) {
                RootDeployer.scanUxIconStates(appCtx, managed).also {
                    managed = RootDeployer.getManagedByMode(appCtx)
                }
            } else {
                RootDeployer.scanOfficialModesWithoutRoot(appCtx)
            }
            val staged = RootDeployer.scanModuleStage(appCtx)
            val packStaged = CompanionIconPackBuilder.scanPackStage(appCtx)
            val packStatus = CompanionIconPackBuilder.queryInstalledPackStatus(appCtx)
            val packPending = CompanionIconPackBuilder.scanPendingPackStage(appCtx, packStatus)
            val backups = RootDeployer.listFolderBackups(appCtx)
            val allScannedApps = PureIconScanner.scanLauncherApps(appCtx, uxState)

            _state.update { s ->
                if ((s.workMode == WorkMode.ROOT) != isRootMode) return@update s
                val validPkgs = allScannedApps.mapTo(HashSet()) { it.packageName }
                val activeStagedPool = if (s.workMode == WorkMode.NORMAL) {
                    packStaged.forMode(s.localMode)
                } else {
                    staged.allPackages
                }
                s.copy(
                    isLoading = false,
                    hasRoot = rootOk,
                    apps = allScannedApps,
                    managedByMode = managed,
                    stagedByMode = staged,
                    packStagedByMode = packStaged,
                    packPendingByMode = packPending,
                    installedPackStatus = packStatus,
                    folderBackups = backups,
                    localSelectedDark = s.localSelectedDark.intersect(validPkgs),
                    localSelectedArt = s.localSelectedArt.intersect(validPkgs),
                    localSelectedMonet = s.localSelectedMonet.intersect(validPkgs),
                    localSelectedStaged = s.localSelectedStaged.intersect(activeStagedPool),
                    uxRestorableDark = if (isRootMode && rootOk) uxState.restorableDark else managed.dark,
                    uxRestorableArt = if (isRootMode && rootOk) uxState.restorableArtPlus else managed.artPlus,
                    uxRestorableMonet = if (isRootMode && rootOk) uxState.restorableMonet else managed.monet,
                    uxRestorableAll = if (isRootMode && rootOk) uxState.restorableAll else managed.allPackages,
                )
            }
        }
    }

    fun triggerLauncherRefresh() {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = RootDeployer.refreshColorOsLauncher()
            postSnack(if (ok) "已刷新桌面图标缓存" else "刷新失败，请检查 Root 权限")
        }
    }

    // -----------------------------------------------------------------------
    // Tab 0 Single-App On-Device Preview Sheet (Strictly Isolated per Mode)
    // -----------------------------------------------------------------------

    fun openOnDevicePreview(app: AppIconEntry, mode: IconTargetMode) {
        previewLoadJob?.cancel()
        customPreviewJob?.cancel()
        cropLoadJob?.cancel()
        studioParamTicks.value = null
        val snap = _state.value
        // 0ms immediate bottom-sheet open with in-card loading spinner
        val defaultRatio = snap.safeRatioFor(mode)
        _studioLiveRatio.value = defaultRatio
        val placeholderSession = StudioSession(
            app = app,
            targetMode = mode,
            modeSafeRatio = defaultRatio,
            renderedAtRatio = defaultRatio,
            brandTintWhite = snap.styleConfig.tintPureWhiteForegroundWithBrand,
            isGenerating = true,
        )
        _state.update { it.copy(studioSession = placeholderSession) }

        val includeLarge = snap.workMode == WorkMode.ROOT
        previewLoadJob = viewModelScope.launch {
            val loaded = try {
                withContext(Dispatchers.Default) {
                    val stagedMeta = if (!includeLarge) {
                        CompanionIconPackBuilder.loadPackStageMeta(getApplication(), app.packageName)
                    } else {
                        RootDeployer.loadStagedMeta(getApplication(), app.packageName)
                    }
                    val initialRatio = stagedMeta.ratioFor(mode) ?: snap.safeRatioFor(mode)
                    val initialTintWhite = if (mode == IconTargetMode.DARK) {
                        stagedMeta.darkTintWhite ?: snap.styleConfig.tintPureWhiteForegroundWithBrand
                    } else {
                        snap.styleConfig.tintPureWhiteForegroundWithBrand
                    }
                    val cfg = when (mode) {
                        IconTargetMode.DARK -> snap.styleConfig.copy(
                            darkSafeRatio = initialRatio,
                            tintPureWhiteForegroundWithBrand = initialTintWhite,
                        )
                        IconTargetMode.ART_PLUS -> snap.styleConfig.copy(artSafeRatio = initialRatio)
                        IconTargetMode.MONET -> snap.styleConfig.copy(monetSafeRatio = initialRatio)
                    }
                    val raw = PureIconScanner.extractRawLayers(getApplication(), app.packageName) ?: return@withContext null
                    var keepPreview240 = false
                    var prepared: PreparedIconLayers? = null
                    try {
                        prepared = composer.prepareLayers(
                            layers = raw,
                            targetMode = mode,
                            includeLargeTiles = includeLarge,
                        )
                        raw.recycleNonPreviewLayers()
                        val bundle = composer.recomposeSingleMode(
                            prepared = prepared,
                            baseBundle = UnifiedIconComposer.emptyStubBundle,
                            mode = mode,
                            config = cfg,
                            includeLargeTiles = includeLarge,
                        )
                        keepPreview240 = true
                        StudioSession(
                            app = app,
                            targetMode = mode,
                            originalPreview240 = raw.preview240,
                            preparedLayers = prepared,
                            aiBaseBundle = bundle,
                            previewBundle = bundle,
                            modeSafeRatio = initialRatio,
                            renderedAtRatio = initialRatio,
                            brandTintWhite = initialTintWhite,
                            isBottomBleed = prepared.bottomBleed,
                            isFullBleed = prepared.isFullBleedIllustration,
                            isGenerating = false,
                        )
                    } finally {
                        if (!keepPreview240) {
                            prepared?.recycle()
                            raw.recycleAll()
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                AppDiagnosticLogger.warn("StudioPreview", "加载应用图标预览异常 pkg=${app.packageName}", t)
                null
            }
            if (loaded != null) {
                var published = false
                if (_state.value.studioSession === placeholderSession) {
                    _studioLiveRatio.value = loaded.modeSafeRatio
                    _state.update { st ->
                        if (st.studioSession === placeholderSession) {
                            published = true
                            st.copy(studioSession = loaded)
                        } else {
                            st
                        }
                    }
                }
                if (!published) {
                    loaded.previewBundle?.recycleOwnedBitmaps()
                    loaded.preparedLayers?.recycle()
                    loaded.originalPreview240?.let { if (!it.isRecycled) it.recycle() }
                }
            } else if (_state.value.studioSession === placeholderSession) {
                closeStudio()
                postSnack("无法读取「${app.label}」图标资源")
            }
        }
    }

    private fun collectSessionBitmaps(session: CloudChatSession?): Set<Bitmap> {
        val set = Collections.newSetFromMap(IdentityHashMap<Bitmap, Boolean>())
        if (session == null) return set
        session.originalPreview?.let { set.add(it) }
        for (d in session.slotDrafts.values) {
            set.addAll(d.bundle.allBitmaps())
            set.add(d.rawBitmap)
            d.artBgBitmap?.let { set.add(it) }
            d.multiRatioSlots?.allBitmaps()?.let { set.addAll(it) }
        }
        for (msg in session.messages) {
            msg.snapshotDraft?.let { d ->
                set.addAll(d.bundle.allBitmaps())
                set.add(d.rawBitmap)
                d.artBgBitmap?.let { set.add(it) }
                d.multiRatioSlots?.allBitmaps()?.let { set.addAll(it) }
            }
            for (att in msg.attachments) {
                att.previewBitmap?.let { set.add(it) }
            }
        }
        for (att in session.pendingAttachments) {
            att.previewBitmap?.let { set.add(it) }
        }
        return set
    }

    // Published bitmaps are shared by Compose, background composition and history snapshots.
    // Releasing references lets the runtime free the pixels after the last reader finishes.
    private fun enqueueHistoryWrite(block: () -> Unit) {
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            historyMutex.withLock { withContext(Dispatchers.IO) { block() } }
        }
    }

    internal suspend fun awaitPendingHistoryWritesForTest() {
        historyMutex.withLock { }
    }

    internal fun evictWarmChatSessionsForTest() {
        cloudPreviewLoadJob?.cancel()
        synchronized(warmChatSessions) {
            warmChatSessions.clear()
        }
        _state.update { it.copy(cloudChatSession = null) }
    }

    private fun persistChatSessionOnIoLocked(session: CloudChatSession) {
        val pkg = session.app.packageName
        val appCtx = getApplication<Application>()
        val saved = AiChatHistoryStore.saveSession(appCtx, session)
        val hasOnDisk = if (saved) true else AiChatHistoryStore.hasSavedSessionOnDisk(appCtx, pkg)
        if (saved) {
            synchronized(warmChatSessions) {
                warmChatSessions[pkg]?.let { warm ->
                    warmChatSessions[pkg] = AiChatHistoryStore.rebindSavedPayloadFiles(appCtx, warm)
                }
            }
        }
        _state.update { st ->
            val nextPkgs = if (hasOnDisk) st.aiHistoryPackages + pkg else st.aiHistoryPackages - pkg
            val reboundVisible = if (saved && st.cloudChatSession?.app?.packageName == pkg) {
                AiChatHistoryStore.rebindSavedPayloadFiles(appCtx, st.cloudChatSession)
            } else {
                st.cloudChatSession
            }
            val reboundInFlight = if (saved && st.inFlightChatSessions.containsKey(pkg)) {
                val curBg = st.inFlightChatSessions[pkg]!!
                st.inFlightChatSessions + (pkg to AiChatHistoryStore.rebindSavedPayloadFiles(appCtx, curBg))
            } else {
                st.inFlightChatSessions
            }
            if (nextPkgs == st.aiHistoryPackages &&
                reboundVisible === st.cloudChatSession &&
                reboundInFlight === st.inFlightChatSessions
            ) {
                st
            } else {
                st.copy(
                    aiHistoryPackages = nextPkgs,
                    cloudChatSession = reboundVisible,
                    inFlightChatSessions = reboundInFlight,
                )
            }
        }
    }

    private fun persistChatSessionAsync(session: CloudChatSession) {
        enqueueHistoryWrite {
            persistChatSessionOnIoLocked(session)
        }
    }

    private fun ensureArtPlusDraftLargeTiles(
        draft: CloudModeDraft,
        mode: IconTargetMode,
    ): CloudModeDraft {
        if (mode != IconTargetMode.ART_PLUS || draft.bundle.hasArtPlusLargeTiles || draft.rawBitmap.isRecycled) {
            return draft
        }
        val cfg = _state.value.styleConfig.copy(artSafeRatio = draft.safeRatio)
        val upgradedBundle = composer.composeFromCloudRedraw(
            aiBitmap = draft.rawBitmap,
            alreadyTransparentForeground = draft.transparentForeground,
            targetMode = IconTargetMode.ART_PLUS,
            baseBundle = null,
            config = cfg,
            artBgBitmap = draft.artBgBitmap,
            multiRatioSlots = draft.multiRatioSlots,
            includeLargeTiles = true,
        )
        return draft.copy(bundle = upgradedBundle)
    }

    private fun sessionNeedsArtPlusLargeTiles(session: CloudChatSession): Boolean {
        for ((slot, draft) in session.slotDrafts) {
            if (slot.mode == IconTargetMode.ART_PLUS && !draft.bundle.hasArtPlusLargeTiles && !draft.rawBitmap.isRecycled) {
                return true
            }
        }
        for (msg in session.messages) {
            val snap = msg.snapshotDraft ?: continue
            if (msg.mode == IconTargetMode.ART_PLUS && !snap.bundle.hasArtPlusLargeTiles && !snap.rawBitmap.isRecycled) {
                return true
            }
        }
        return false
    }

    private fun hydrateSessionArtPlusDraftsSync(
        session: CloudChatSession,
    ): Pair<CloudChatSession, List<GeneratedStudioBundle>> {
        if (!sessionNeedsArtPlusLargeTiles(session)) return session to emptyList()
        val upgradedByOld = IdentityHashMap<CloudModeDraft, CloudModeDraft>()
        val obsoleteBundles = ArrayList<GeneratedStudioBundle>()
        fun upgrade(d: CloudModeDraft, mode: IconTargetMode): CloudModeDraft {
            if (mode != IconTargetMode.ART_PLUS || d.bundle.hasArtPlusLargeTiles || d.rawBitmap.isRecycled) {
                return d
            }
            upgradedByOld[d]?.let { return it }
            val next = ensureArtPlusDraftLargeTiles(d, mode)
            if (next !== d) {
                upgradedByOld[d] = next
                obsoleteBundles.add(d.bundle)
            }
            return next
        }
        var changed = false
        val nextSlotDrafts = HashMap<ChatSlotKey, CloudModeDraft>(session.slotDrafts.size)
        for ((slot, d) in session.slotDrafts) {
            val up = upgrade(d, slot.mode)
            if (up !== d) changed = true
            nextSlotDrafts[slot] = up
        }
        val nextMessages = session.messages.map { msg ->
            val snap = msg.snapshotDraft
            if (snap != null && msg.mode == IconTargetMode.ART_PLUS) {
                val up = upgrade(snap, msg.mode)
                if (up !== snap) {
                    changed = true
                    msg.copy(snapshotDraft = up)
                } else {
                    msg
                }
            } else {
                msg
            }
        }
        return if (changed) {
            session.copy(slotDrafts = nextSlotDrafts, messages = nextMessages) to obsoleteBundles
        } else {
            session to emptyList()
        }
    }

    private suspend fun hydrateAllCachedArtPlusDraftsForRoot() = withContext(Dispatchers.Default) {
        val warmSnapshots = synchronized(warmChatSessions) { warmChatSessions.toMap() }
        for ((pkg, warm) in warmSnapshots) {
            if (!sessionNeedsArtPlusLargeTiles(warm)) continue
            val (hydrated, obsolete) = hydrateSessionArtPlusDraftsSync(warm)
            var replaced = false
            synchronized(warmChatSessions) {
                if (warmChatSessions[pkg] === warm) {
                    warmChatSessions[pkg] = hydrated
                    replaced = true
                }
            }
            if (replaced) {
                obsolete.forEach { it.recycleOwnedBitmaps() }
            } else if (hydrated !== warm) {
                val keep = warm.slotDrafts.values.flatMap { it.bundle.allBitmaps() } +
                    warm.messages.mapNotNull { it.snapshotDraft }.flatMap { it.bundle.allBitmaps() }
                hydrated.slotDrafts.values.forEach { it.bundle.recycleOwnedBitmaps(preserve = keep) }
            }
        }

        val snapState = _state.value
        val vis = snapState.cloudChatSession
        if (vis != null && sessionNeedsArtPlusLargeTiles(vis)) {
            val (hydratedVis, obsoleteVis) = hydrateSessionArtPlusDraftsSync(vis)
            if (hydratedVis !== vis) {
                var applied = false
                _state.update { st ->
                    val cur = st.cloudChatSession
                    if (cur === vis) {
                        applied = true
                        st.copy(cloudChatSession = hydratedVis)
                    } else {
                        st
                    }
                }
                if (applied) {
                    obsoleteVis.forEach { it.recycleOwnedBitmaps() }
                } else {
                    val keep = vis.slotDrafts.values.flatMap { it.bundle.allBitmaps() } +
                        vis.messages.mapNotNull { it.snapshotDraft }.flatMap { it.bundle.allBitmaps() }
                    hydratedVis.slotDrafts.values.forEach { it.bundle.recycleOwnedBitmaps(preserve = keep) }
                }
            }
        }

        for ((pkg, bg) in snapState.inFlightChatSessions) {
            if (!sessionNeedsArtPlusLargeTiles(bg)) continue
            val (hydratedBg, obsoleteBg) = hydrateSessionArtPlusDraftsSync(bg)
            if (hydratedBg !== bg) {
                var applied = false
                _state.update { st ->
                    if (st.inFlightChatSessions[pkg] === bg) {
                        applied = true
                        st.copy(inFlightChatSessions = st.inFlightChatSessions + (pkg to hydratedBg))
                    } else {
                        st
                    }
                }
                if (applied) {
                    obsoleteBg.forEach { it.recycleOwnedBitmaps() }
                } else {
                    val keep = bg.slotDrafts.values.flatMap { it.bundle.allBitmaps() } +
                        bg.messages.mapNotNull { it.snapshotDraft }.flatMap { it.bundle.allBitmaps() }
                    hydratedBg.slotDrafts.values.forEach { it.bundle.recycleOwnedBitmaps(preserve = keep) }
                }
            }
        }
    }

    internal fun setStudioSessionForTest(session: StudioSession?) {
        _state.update { it.copy(studioSession = session) }
        if (session != null) {
            _studioLiveRatio.value = session.modeSafeRatio
        }
    }

    internal fun setCloudChatSessionForTest(session: CloudChatSession?) {
        _state.update { it.copy(cloudChatSession = session) }
        if (session != null) {
            _cloudLiveRatio.value = session.safeRatioFor(_state.value.aiRedrawBackend, session.targetMode)
        }
    }

    internal fun setInstalledPackStateForTest(
        installed: InstalledPackStatus,
        staged: StagedByMode,
        pending: StagedByMode,
    ) {
        _state.update {
            it.copy(
                installedPackStatus = installed,
                packStagedByMode = staged,
                packPendingByMode = pending,
            )
        }
    }

    internal suspend fun applyNormalPackImportSummaryForTest(
        summary: io.github.zopulus.cosicons.core.NormalPackImportSummary,
    ) {
        applyNormalPackImportSummaryAndInstall(summary)
    }

    internal fun clearForTest() {
        onCleared()
    }

    private fun stashCloudSession(old: CloudChatSession) {
        val hasContent = old.messages.isNotEmpty() || old.slotDrafts.isNotEmpty() || old.slotErrors.isNotEmpty()
        if (!hasContent || old.isRestoringHistory) return
        val cleaned = old.copy(
            pendingAttachments = emptyList(),
            sendingSlots = emptySet(),
            isApplying = false,
            isReverting = false,
            isRestoringHistory = false,
            pendingInputRestore = null,
        )
        synchronized(warmChatSessions) {
            warmChatSessions[cleaned.app.packageName] = cleaned
            val budget = minOf(24L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 12)
            var retainedBytes = 0L
            for ((pkg, entry) in warmChatSessions.entries.toList().asReversed()) {
                val bytes = collectSessionBitmaps(entry).sumOf { it.allocationByteCount.toLong() }
                if (bytes <= budget - retainedBytes) retainedBytes += bytes else warmChatSessions.remove(pkg)
            }
            while (warmChatSessions.size > 3) warmChatSessions.remove(warmChatSessions.keys.first())
        }
        persistChatSessionAsync(cleaned)
    }

    fun closeStudio() {
        previewLoadJob?.cancel()
        customPreviewJob?.cancel()
        cropLoadJob?.cancel()
        studioParamTicks.value = null
        _state.update { it.copy(studioSession = null) }
    }

    /**
     * Zero-CPU, zero-allocation live slider drag handler: updates ONLY [_studioLiveRatio]
     * so Compose scales the foreground or custom image layer directly on the GPU RenderThread at 165Hz.
     */
    fun dragStudioSafeRatio(newSafeRatio: Float) {
        val s = _state.value.studioSession
        val isCustom = if (_state.value.workMode == WorkMode.NORMAL) {
            s?.hasCustomImage == true
        } else {
            s?.customModeEnabled == true
        }
        _studioLiveRatio.value = if (isCustom) {
            newSafeRatio.coerceIn(0.50f, 1.20f)
        } else {
            newSafeRatio.coerceIn(0.50f, 1.10f)
        }
    }

    fun finishStudioSliderDrag() {
        val snapState = _state.value
        val s = snapState.studioSession ?: return
        val isCustom = if (snapState.workMode == WorkMode.NORMAL) s.hasCustomImage else s.customModeEnabled
        if (isCustom) {
            customPreviewJob?.cancel()
            val committedScale = _studioLiveRatio.value.coerceIn(0.50f, 1.20f)
            val aiBase = s.aiBaseBundle ?: s.previewBundle ?: return
            val customTiles = s.customTiles
            if (customTiles.isEmpty() || abs(committedScale - s.renderedCustomScale) < 0.002f) {
                _state.update { st ->
                    val cur = st.studioSession ?: return@update st
                    st.copy(studioSession = cur.copy(customScale = committedScale, renderedCustomScale = if (customTiles.isEmpty()) committedScale else cur.renderedCustomScale))
                }
                return
            }
            val mode = s.targetMode
            val darkBg = snapState.styleConfig.darkBgColor
            _state.update { st ->
                val cur = st.studioSession ?: return@update st
                st.copy(studioSession = cur.copy(customScale = committedScale))
            }
            customPreviewJob = viewModelScope.launch {
                val nextBundle = try {
                    withContext(Dispatchers.Default) {
                        composer.applyDirectCustomTiles(
                            baseBundle = aiBase,
                            mode = mode,
                            customTiles = customTiles,
                            customScale = committedScale,
                            darkBgColor = darkBg,
                        )
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    AppDiagnosticLogger.warn("StudioCustom", "缩放自定义图片失败", t)
                    return@launch
                }
                var accepted = false
                _state.update { st ->
                    val cur = st.studioSession ?: return@update st
                    if (cur.preparedLayers !== s.preparedLayers || cur.customTiles !== customTiles) return@update st
                    if (abs(cur.customScale - committedScale) >= 0.002f) return@update st
                    accepted = true
                    st.copy(
                        studioSession = cur.copy(
                            previewBundle = nextBundle,
                            customScale = committedScale,
                            renderedCustomScale = committedScale,
                        ),
                    )
                }
                if (!accepted) {
                    val keep = _state.value.studioSession?.let {
                        it.previewBundle?.allBitmaps().orEmpty() +
                            it.aiBaseBundle?.allBitmaps().orEmpty() +
                            it.preparedLayers?.plateBitmaps().orEmpty()
                    }.orEmpty()
                    nextBundle.recycleOwnedBitmaps(preserve = keep)
                }
            }
            return
        }

        val committed = _studioLiveRatio.value.coerceIn(0.50f, 1.10f)
        _state.update { st ->
            val cur = st.studioSession ?: return@update st
            st.copy(studioSession = cur.copy(modeSafeRatio = committed))
        }
        if (abs(committed - s.renderedAtRatio) < 0.002f && s.brandTintWhite == s.renderedBrandTintWhite) {
            val curTick = studioParamTicks.value
            if (curTick == null || (curTick.sessionAppPkg == s.app.packageName && curTick.targetMode == s.targetMode)) {
                studioParamTicks.value = null
            }
            return
        }
        studioParamTicks.value = StudioParamTick(
            sessionAppPkg = s.app.packageName,
            targetMode = s.targetMode,
            safeRatio = committed,
            brandTintWhite = s.brandTintWhite,
            prepared = s.preparedLayers ?: return,
            includeLargeTiles = snapState.workMode == WorkMode.ROOT,
            seq = tickSeq.incrementAndGet(),
        )
    }

    fun updateStudioModeParams(
        newSafeRatio: Float = _studioLiveRatio.value,
        newBrandTintWhite: Boolean = _state.value.studioSession?.brandTintWhite ?: true,
    ) {
        val snapState = _state.value
        val current = snapState.studioSession ?: return
        val clamped = newSafeRatio.coerceIn(0.50f, 1.10f)
        _studioLiveRatio.value = clamped
        _state.update { st ->
            val s = st.studioSession ?: return@update st
            st.copy(studioSession = s.copy(modeSafeRatio = clamped, brandTintWhite = newBrandTintWhite))
        }
        studioParamTicks.value = StudioParamTick(
            sessionAppPkg = current.app.packageName,
            targetMode = current.targetMode,
            safeRatio = clamped,
            brandTintWhite = newBrandTintWhite,
            prepared = current.preparedLayers ?: return,
            includeLargeTiles = snapState.workMode == WorkMode.ROOT,
            seq = tickSeq.incrementAndGet(),
        )
    }

    private suspend fun decodeCustomImageFromUri(uri: Uri, maxEdge: Int = 1536): Bitmap? {
        return SafeBitmaps.decodeUri(getApplication(), uri, maxEdge = maxEdge)
    }

    fun openStudioCropFromUri(slot: CustomTileSlot, uri: Uri) {
        val current = _state.value.studioSession ?: return
        if (current.isBusy || current.isGenerating) return
        cropLoadJob?.cancel()
        cropLoadJob = viewModelScope.launch {
            val decoded = try {
                decodeCustomImageFromUri(uri, maxEdge = 1536)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
            if (decoded == null) {
                val readable = withContext(Dispatchers.IO) {
                    runCatching { SafeBitmaps.canOpenUri(getApplication(), uri) }.getOrDefault(true)
                }
                postSnack(
                    if (!readable) "无法读取所选图片，若在云相册或网盘中请先下载到本地"
                    else "无法解析所选图片"
                )
                return@launch
            }
            _state.update { st ->
                val cur = st.studioSession
                if (cur == null || cur.preparedLayers !== current.preparedLayers) st
                else st.copy(studioSession = cur.copy(pendingCrop = StudioCropRequest(slot, decoded)))
            }
        }
    }

    fun cancelStudioCrop() {
        cropLoadJob?.cancel()
        if (_state.value.studioSession?.isApplyingCrop == true) {
            customPreviewJob?.cancel()
        }
        _state.update { st ->
            val cur = st.studioSession ?: return@update st
            st.copy(studioSession = cur.copy(pendingCrop = null, isApplyingCrop = false))
        }
    }

    fun confirmStudioCrop(slot: CustomTileSlot, croppedBitmap: Bitmap) {
        val snapState = _state.value
        val current = snapState.studioSession ?: return
        if (current.isApplyingCrop) return
        val crop = current.pendingCrop?.takeIf { it.slot == slot } ?: return
        val aiBase = current.aiBaseBundle ?: current.previewBundle ?: return
        val mode = current.targetMode
        val wasEmpty = current.customTiles.isEmpty()
        val nextScale = if (wasEmpty) 1.00f else current.customScale.coerceIn(0.50f, 1.20f)
        val safeCropped = SafeBitmaps.ensureSoftwareArgb(croppedBitmap, recycleInputIfConverted = false)
        val nextTiles = current.customTiles + (slot to safeCropped)
        val darkBg = snapState.styleConfig.darkBgColor

        _state.update { st ->
            val cur = st.studioSession ?: return@update st
            if (cur.pendingCrop !== crop) st else st.copy(studioSession = cur.copy(isApplyingCrop = true))
        }

        customPreviewJob?.cancel()
        customPreviewJob = viewModelScope.launch {
            val nextBundle = try {
                withContext(Dispatchers.Default) {
                    testCropApplyHook?.invoke()
                    composer.applyDirectCustomTiles(
                        baseBundle = aiBase,
                        mode = mode,
                        customTiles = nextTiles,
                        customScale = nextScale,
                        darkBgColor = darkBg,
                    )
                }
            } catch (ce: CancellationException) {
                _state.update { st ->
                    val cur = st.studioSession ?: return@update st
                    if (cur.pendingCrop === crop && cur.isApplyingCrop) {
                        st.copy(studioSession = cur.copy(isApplyingCrop = false))
                    } else {
                        st
                    }
                }
                throw ce
            } catch (t: Throwable) {
                AppDiagnosticLogger.warn("StudioCustom", "应用裁剪图片失败 slot=${slot.name}", t)
                _state.update { st ->
                    val cur = st.studioSession ?: return@update st
                    if (cur.pendingCrop === crop) {
                        st.copy(studioSession = cur.copy(isApplyingCrop = false))
                    } else {
                        st
                    }
                }
                postSnack("处理所选图片失败")
                return@launch
            }
            _studioLiveRatio.value = nextScale
            _state.update { st ->
                val cur = st.studioSession
                if (cur != null && cur.pendingCrop === crop && cur.customTiles === current.customTiles) {
                    st.copy(
                        studioSession = cur.copy(
                            previewBundle = nextBundle,
                            customTiles = cur.customTiles + (slot to safeCropped),
                            customScale = nextScale,
                            renderedCustomScale = nextScale,
                            pendingCrop = null,
                            isApplyingCrop = false,
                        ),
                    )
                } else {
                    st
                }
            }
        }
    }

    fun setStudioCustomModeEnabled(enabled: Boolean) {
        val current = _state.value.studioSession ?: return
        if (current.isBusy || current.isGenerating) return
        customPreviewJob?.cancel()
        if (enabled) {
            _studioLiveRatio.value = current.customScale.coerceIn(0.50f, 1.20f)
            _state.update { st ->
                val cur = st.studioSession ?: return@update st
                st.copy(studioSession = cur.copy(customModeEnabled = true))
            }
        } else {
            val aiBase = current.aiBaseBundle ?: current.previewBundle ?: return
            _studioLiveRatio.value = current.modeSafeRatio.coerceIn(0.50f, 1.10f)

            _state.update { st ->
                val cur = st.studioSession ?: return@update st

                st.copy(
                    studioSession = cur.copy(
                        previewBundle = aiBase,
                        customModeEnabled = false,
                        customTiles = emptyMap(),
                        customScale = 1.00f,
                        renderedCustomScale = 1.00f,
                    ),
                )
            }

        }
    }

    fun resetStudioCustomImage() {
        val current = _state.value.studioSession ?: return
        if (!current.hasCustomImage || current.isBusy || current.isGenerating) return
        val aiBase = current.aiBaseBundle ?: current.previewBundle ?: return
        _studioLiveRatio.value = current.modeSafeRatio.coerceIn(0.50f, 1.10f)

        _state.update { st ->
            val cur = st.studioSession ?: return@update st

            st.copy(
                studioSession = cur.copy(
                    previewBundle = aiBase,
                    customTiles = emptyMap(),
                    customScale = 1.00f,
                    renderedCustomScale = 1.00f,
                ),
            )
        }

    }

    fun stageStudioToPack() {
        saveStudioToPackInternal(installNow = false)
    }

    fun applyStudioToPackAndInstall() {
        saveStudioToPackInternal(installNow = true)
    }

    private fun saveStudioToPackInternal(installNow: Boolean) {
        val current = _state.value.studioSession ?: return
        if (current.isBusy || current.isGenerating) return
        val prepared = current.preparedLayers ?: return
        val aiBase = current.aiBaseBundle ?: current.previewBundle ?: return
        val useDirectCustom = current.hasCustomImage
        val effectiveRatio = _studioLiveRatio.value.coerceIn(0.50f, if (useDirectCustom) 1.20f else 1.10f)
        val mode = current.targetMode
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { st ->
                st.copy(studioSession = st.studioSession?.copy(isBusy = true))
            }
            try {
                val baseCfg = _state.value.styleConfig
                val hqBundle = withContext(Dispatchers.Default) {
                    if (useDirectCustom) {
                        composer.applyDirectCustomTiles(
                            baseBundle = aiBase,
                            mode = mode,
                            customTiles = current.customTiles,
                            customScale = effectiveRatio,
                            darkBgColor = baseCfg.darkBgColor,
                        )
                    } else {
                        val finalCfg = when (mode) {
                            IconTargetMode.DARK -> baseCfg.copy(
                                darkSafeRatio = effectiveRatio,
                                tintPureWhiteForegroundWithBrand = current.brandTintWhite,
                            )
                            IconTargetMode.ART_PLUS -> baseCfg.copy(artSafeRatio = effectiveRatio)
                            IconTargetMode.MONET -> baseCfg.copy(monetSafeRatio = effectiveRatio)
                        }
                        composer.recomposeSingleMode(
                            prepared = prepared,
                            baseBundle = aiBase,
                            mode = mode,
                            config = finalCfg,
                            includeLargeTiles = false,
                        )
                    }
                }
                val appCtx = getApplication<Application>()
                val pkg = current.app.packageName
                CompanionIconPackBuilder.saveBundleToPackStage(appCtx, pkg, hqBundle, mode)
                val preserveList = (current.previewBundle?.allBitmaps().orEmpty()) + aiBase.allBitmaps() + prepared.plateBitmaps()
                hqBundle.recycleOwnedBitmaps(preserve = preserveList)
                CompanionIconPackBuilder.savePackStageMeta(
                    context = appCtx,
                    pkg = pkg,
                    mode = mode,
                    safeRatio = if (useDirectCustom) null else effectiveRatio,
                    brandTintWhite = if (useDirectCustom) null else current.brandTintWhite,
                )
                val nextPackStaged = CompanionIconPackBuilder.scanPackStage(appCtx)
                val nextPackPending = CompanionIconPackBuilder.scanPendingPackStage(appCtx, _state.value.installedPackStatus)
                closeStudio()
                _state.update {
                    it.copy(
                        packStagedByMode = nextPackStaged,
                        packPendingByMode = nextPackPending,
                    )
                }
                if (installNow) {
                    mainHandler.post { buildAndInstallPackForMode(mode) }
                } else {
                    postSnack("已将「${current.app.label}」加入${mode.shortTitle}图标包（共 ${nextPackStaged.forMode(mode).size} 项）")
                }
            } finally {
                _state.update { st ->
                    st.copy(studioSession = st.studioSession?.copy(isBusy = false))
                }
            }
        }
    }

    fun applyStudioToSystem() {
        val current = _state.value.studioSession ?: return
        if (current.isBusy || current.isGenerating) return
        val prepared = current.preparedLayers ?: return
        val aiBase = current.aiBaseBundle ?: current.previewBundle ?: return
        val useDirectCustom = current.customModeEnabled && current.hasCustomImage
        val effectiveRatio = _studioLiveRatio.value.coerceIn(0.50f, if (useDirectCustom) 1.20f else 1.10f)
        val mode = current.targetMode
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { st ->
                st.copy(studioSession = st.studioSession?.copy(isBusy = true))
            }
            try {
                val baseCfg = _state.value.styleConfig
                val hqBundle = withContext(Dispatchers.Default) {
                    if (useDirectCustom) {
                        composer.applyDirectCustomTiles(
                            baseBundle = aiBase,
                            mode = mode,
                            customTiles = current.customTiles,
                            customScale = effectiveRatio,
                            darkBgColor = baseCfg.darkBgColor,
                        )
                    } else {
                        val finalCfg = when (mode) {
                            IconTargetMode.DARK -> baseCfg.copy(
                                darkSafeRatio = current.modeSafeRatio.takeIf { current.customModeEnabled } ?: effectiveRatio,
                                tintPureWhiteForegroundWithBrand = current.brandTintWhite,
                            )
                            IconTargetMode.ART_PLUS -> baseCfg.copy(
                                artSafeRatio = current.modeSafeRatio.takeIf { current.customModeEnabled } ?: effectiveRatio,
                            )
                            IconTargetMode.MONET -> baseCfg.copy(
                                monetSafeRatio = current.modeSafeRatio.takeIf { current.customModeEnabled } ?: effectiveRatio,
                            )
                        }
                        composer.recomposeSingleMode(
                            prepared = prepared,
                            baseBundle = aiBase,
                            mode = mode,
                            config = finalCfg,
                        )
                    }
                }
                val pkg = current.app.packageName
                hqBundle.writeModeToDirectory(File(generatedRoot, pkg), mode)
                val preserveList = (current.previewBundle?.allBitmaps().orEmpty()) + aiBase.allBitmaps() + prepared.plateBitmaps()
                hqBundle.recycleOwnedBitmaps(preserve = preserveList)
                val res = RootDeployer.deployModePackages(
                    context = getApplication(),
                    generatedUxDir = generatedRoot,
                    packages = listOf(pkg),
                    modes = setOf(mode),
                    refreshLauncher = true,
                )
                closeStudio()
                res.fold(
                    onSuccess = {
                        AppDiagnosticLogger.info("RootDeploy", "单项写入成功 pkg=$pkg, mode=${mode.name}")
                        postSnack("已写入「${current.app.label}」${mode.title}并刷新桌面")
                        refreshAppList()
                    },
                    onFailure = { e ->
                        AppDiagnosticLogger.error("RootDeploy", "单项写入失败 pkg=$pkg, mode=${mode.name}", e)
                        postSnack("写入失败：${e.message}")
                    },
                )
            } finally {
                _state.update { st ->
                    st.copy(studioSession = st.studioSession?.copy(isBusy = false))
                }
            }
        }
    }

    /**
     * Saves the currently previewed app & mode into the persistent module staging directory (`filesDir/module_stage`).
     */
    fun stageStudioCurrentMode() {
        val current = _state.value.studioSession ?: return
        if (current.isBusy || current.isGenerating) return
        val prepared = current.preparedLayers ?: return
        val aiBase = current.aiBaseBundle ?: current.previewBundle ?: return
        val useDirectCustom = current.customModeEnabled && current.hasCustomImage
        val effectiveRatio = _studioLiveRatio.value.coerceIn(0.50f, if (useDirectCustom) 1.20f else 1.10f)
        val mode = current.targetMode
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { st ->
                st.copy(studioSession = st.studioSession?.copy(isBusy = true))
            }
            try {
                val baseCfg = _state.value.styleConfig
                val hqBundle = withContext(Dispatchers.Default) {
                    if (useDirectCustom) {
                        composer.applyDirectCustomTiles(
                            baseBundle = aiBase,
                            mode = mode,
                            customTiles = current.customTiles,
                            customScale = effectiveRatio,
                            darkBgColor = baseCfg.darkBgColor,
                        )
                    } else {
                        val finalCfg = when (mode) {
                            IconTargetMode.DARK -> baseCfg.copy(
                                darkSafeRatio = current.modeSafeRatio.takeIf { current.customModeEnabled } ?: effectiveRatio,
                                tintPureWhiteForegroundWithBrand = current.brandTintWhite,
                            )
                            IconTargetMode.ART_PLUS -> baseCfg.copy(
                                artSafeRatio = current.modeSafeRatio.takeIf { current.customModeEnabled } ?: effectiveRatio,
                            )
                            IconTargetMode.MONET -> baseCfg.copy(
                                monetSafeRatio = current.modeSafeRatio.takeIf { current.customModeEnabled } ?: effectiveRatio,
                            )
                        }
                        composer.recomposeSingleMode(
                            prepared = prepared,
                            baseBundle = aiBase,
                            mode = mode,
                            config = finalCfg,
                        )
                    }
                }
                val appCtx = getApplication<Application>()
                val pkg = current.app.packageName
                val stageRoot = RootDeployer.moduleStageRoot(appCtx)
                hqBundle.writeModeToDirectory(File(stageRoot, pkg), mode)
                val preserveList = (current.previewBundle?.allBitmaps().orEmpty()) + aiBase.allBitmaps() + prepared.plateBitmaps()
                hqBundle.recycleOwnedBitmaps(preserve = preserveList)
                if (!useDirectCustom) {
                    RootDeployer.saveStagedMeta(
                        context = appCtx,
                        pkg = pkg,
                        mode = mode,
                        safeRatio = current.modeSafeRatio.takeIf { current.customModeEnabled } ?: effectiveRatio,
                        brandTintWhite = current.brandTintWhite,
                    )
                }
                val nextStaged = RootDeployer.scanModuleStage(appCtx)
                closeStudio()
                _state.update { it.copy(stagedByMode = nextStaged) }
                postSnack("已将「${current.app.label}」${mode.title}加入待打包（共 ${nextStaged.allPackages.size} 项）")
            } finally {
                _state.update { st ->
                    st.copy(studioSession = st.studioSession?.copy(isBusy = false))
                }
            }
        }
    }

    // -----------------------------------------------------------------------
    // Tab 1 Conversational Cloud AI Redraw Session
    // -----------------------------------------------------------------------

    fun openCloudChatForApp(app: AppIconEntry) {
        val snapBefore = _state.value
        val oldChat = snapBefore.cloudChatSession
        if (oldChat != null && oldChat.app.packageName == app.packageName) {
            return
        }

        cloudPreviewLoadJob?.cancel()
        cancelCloudRatioJobsForPackage(oldChat?.app?.packageName)
        val curBackend = snapBefore.aiRedrawBackend

        // Detach previous visible chat session without cancelling its background AI generation
        var idleOldToStash: CloudChatSession? = null
        var resumedInFlight: CloudChatSession? = null

        _state.update { st ->
            var nextMap = st.inFlightChatSessions
            val cur = st.cloudChatSession
            if (cur != null && cur.app.packageName != app.packageName) {
                val curRunning = cur.hasAnySending || hasActiveJobsForPackage(cur.app.packageName)
                if (curRunning) {
                    val detached = cur.copy(pendingAttachments = emptyList(), pendingInputRestore = null)
                    nextMap = nextMap + (cur.app.packageName to detached)
                } else {
                    idleOldToStash = cur
                }
            }
            val existingBg = nextMap[app.packageName]
            if (existingBg != null) {
                resumedInFlight = existingBg
                st.copy(
                    cloudChatSession = existingBg,
                    inFlightChatSessions = nextMap - app.packageName,
                )
            } else {
                st.copy(inFlightChatSessions = nextMap)
            }
        }

        idleOldToStash?.let { stashCloudSession(it) }

        resumedInFlight?.let { inFlight ->
            _cloudLiveRatio.value = inFlight.safeRatioFor(curBackend, inFlight.targetMode, _state.value.safeRatioFor(inFlight.targetMode))
            if (inFlight.originalPreview == null || inFlight.originalPreview.isRecycled) {
                cloudPreviewLoadJob = viewModelScope.launch {
                    val loadedBmp = getOrLoadAppIcon(app.packageName)
                    _state.update { st ->
                        val s = st.cloudChatSession
                        if (s != null && s.app.packageName == app.packageName) {
                            st.copy(cloudChatSession = s.copy(originalPreview = loadedBmp))
                        } else {
                            val bg = st.inFlightChatSessions[app.packageName]
                            if (bg != null) {
                                st.copy(inFlightChatSessions = st.inFlightChatSessions + (app.packageName to bg.copy(originalPreview = loadedBmp)))
                            } else {
                                st
                            }
                        }
                    }
                }
            }
            return
        }

        val cachedOrig = peekCachedAppIcon(app.packageName)
        val warm = synchronized(warmChatSessions) { warmChatSessions.remove(app.packageName) }
        if (warm != null) {
            val restored = warm.copy(
                app = app,
                originalPreview = warm.originalPreview?.takeIf { !it.isRecycled } ?: cachedOrig,
                sendingSlots = emptySet(),
                isApplying = false,
                isReverting = false,
                isRestoringHistory = false,
                pendingInputRestore = null,
            )
            val resolvedBack = resolvePreferredBackendForSession(restored, curBackend)
            _cloudLiveRatio.value = restored.safeRatioFor(resolvedBack, restored.targetMode, _state.value.safeRatioFor(restored.targetMode))
            _state.update { it.copy(aiRedrawBackend = resolvedBack, cloudChatSession = restored) }
            if (_state.value.workMode == WorkMode.ROOT && sessionNeedsArtPlusLargeTiles(restored)) {
                viewModelScope.launch { hydrateAllCachedArtPlusDraftsForRoot() }
            }
            if (restored.originalPreview == null) {
                cloudPreviewLoadJob = viewModelScope.launch {
                    val loadedBmp = getOrLoadAppIcon(app.packageName)
                    _state.update { st ->
                        val s = st.cloudChatSession
                        if (s != null && s.app.packageName == app.packageName) {
                            st.copy(cloudChatSession = s.copy(originalPreview = loadedBmp))
                        } else {
                            st
                        }
                    }
                }
            }
            return
        }

        val cfg = _state.value.styleConfig
        val hasDiskHistory = _state.value.aiHistoryPackages.contains(app.packageName)
        val instantSession = CloudChatSession(
            app = app,
            targetMode = IconTargetMode.ART_PLUS,
            originalPreview = cachedOrig,
            slotSafeRatios = buildDefaultSlotRatios(cfg),
            isRestoringHistory = hasDiskHistory,
        )
        _cloudLiveRatio.value = instantSession.safeRatioFor(curBackend, instantSession.targetMode, cfg.artSafeRatio)
        _state.update { it.copy(cloudChatSession = instantSession) }

        if (hasDiskHistory || cachedOrig == null) {
            cloudPreviewLoadJob = viewModelScope.launch {
                val loadedOrig = cachedOrig ?: getOrLoadAppIcon(app.packageName)
                val diskLoaded = if (hasDiskHistory) {
                    historyMutex.withLock { withContext(Dispatchers.IO) {
                        AiChatHistoryStore.loadSession(
                            context = getApplication(),
                            app = app,
                            originalPreview = loadedOrig,
                            composer = composer,
                            baseStyleConfig = _state.value.styleConfig,
                            includeLargeTiles = _state.value.workMode == WorkMode.ROOT,
                        )
                    } }
                } else {
                    null
                }

                if (diskLoaded != null) {
                    nextMsgId.accumulateAndGet(diskLoaded.maxMsgId + 1L) { cur, minNext ->
                        maxOf(cur, minNext)
                    }
                    _state.update { st ->
                        val s = st.cloudChatSession
                        if (s != null && s.app.packageName == app.packageName && s.isRestoringHistory && !s.hasAnySending && s.messages.isEmpty()) {
                            val loadedS = diskLoaded.session
                            val resolvedBack = resolvePreferredBackendForSession(loadedS, st.aiRedrawBackend)
                            _cloudLiveRatio.value = loadedS.safeRatioFor(resolvedBack, loadedS.targetMode, st.safeRatioFor(loadedS.targetMode))
                            st.copy(aiRedrawBackend = resolvedBack, cloudChatSession = loadedS)
                        } else {
                            st
                        }
                    }
                } else {
                    _state.update { st ->
                        val s = st.cloudChatSession
                        val updatedSession = if (s != null && s.app.packageName == app.packageName) {
                            s.copy(originalPreview = loadedOrig, isRestoringHistory = false)
                        } else {
                            s
                        }
                        st.copy(
                            cloudChatSession = updatedSession,
                            aiHistoryPackages = if (hasDiskHistory) st.aiHistoryPackages - app.packageName else st.aiHistoryPackages,
                        )
                    }
                }
            }
        }
    }

    private fun resolvePreferredBackendForSession(
        session: CloudChatSession,
        fallbackBackend: AiRedrawBackend,
    ): AiRedrawBackend {
        val hasFallbackHistory = session.messages.any { it.backend == fallbackBackend } ||
            session.slotDrafts.keys.any { it.backend == fallbackBackend }
        if (hasFallbackHistory) return fallbackBackend
        return session.messages.lastOrNull()?.backend
            ?: session.slotDrafts.keys.firstOrNull()?.backend
            ?: fallbackBackend
    }

    /**
     * Detaches the visible chat UI while allowing any active AI conversation job to continue
     * running in the background so the user can browse other pages or apps freely.
     */
    private fun hasActiveLocalAiJobs(): Boolean =
        runningCloudChatJobs.entries.any { it.key.contains(":${AiRedrawBackend.LOCAL.name}_") && it.value.isInFlight() }

    fun closeCloudChat() {
        cancelCloudRatioJobsForPackage(_state.value.cloudChatSession?.app?.packageName)
        cloudPreviewLoadJob?.cancel()
        var idleOld: CloudChatSession? = null
        _state.update { st ->
            val old = st.cloudChatSession ?: return@update st
            val isRunning = old.hasAnySending || hasActiveJobsForPackage(old.app.packageName)
            if (isRunning) {
                val detached = old.copy(pendingAttachments = emptyList(), pendingInputRestore = null)
                st.copy(
                    cloudChatSession = null,
                    inFlightChatSessions = st.inFlightChatSessions + (old.app.packageName to detached),
                )
            } else {
                idleOld = old
                st.copy(cloudChatSession = null)
            }
        }
        idleOld?.let { stashCloudSession(it) }
        if (!hasActiveLocalAiJobs()) {
            viewModelScope.launch(Dispatchers.IO) {
                if (!hasActiveLocalAiJobs()) {
                    LocalAiRedrawEngine.releaseRuntime()
                }
            }
        }
    }

    fun switchCloudChatMode(mode: IconTargetMode) {
        var nextSnapshot: CloudChatSession? = null
        _state.update { st ->
            val s = st.cloudChatSession ?: return@update st
            _cloudLiveRatio.value = s.safeRatioFor(st.aiRedrawBackend, mode, st.safeRatioFor(mode))
            val updated = s.copy(targetMode = mode)
            if (updated.messages.isNotEmpty() || updated.slotDrafts.isNotEmpty() || updated.slotErrors.isNotEmpty()) {
                nextSnapshot = updated
            }
            st.copy(cloudChatSession = updated)
        }
        nextSnapshot?.let { persistChatSessionAsync(it) }
    }

    fun addCloudAttachment(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                CloudAiRedrawEngine.loadAttachmentFromUri(getApplication(), uri, nextMsgId.incrementAndGet())
            }.fold(
                onSuccess = { att ->
                    _state.update { st ->
                        val s = st.cloudChatSession ?: return@update st
                        val slot = ChatSlotKey(st.aiRedrawBackend, s.targetMode)
                        st.copy(
                            cloudChatSession = s.copy(
                                pendingAttachments = (s.pendingAttachments + att).takeLast(6),
                                slotErrors = s.slotErrors - slot,
                            ),
                        )
                    }
                },
                onFailure = { e ->
                    if (e is CancellationException) throw e
                    postSnack(e.message ?: "无法读取所选附件")
                },
            )
        }
    }

    fun removeCloudAttachment(id: Long) {
        _state.update { st ->
            val s = st.cloudChatSession ?: return@update st
            st.copy(
                cloudChatSession = s.copy(
                    pendingAttachments = s.pendingAttachments.filterNot { it.id == id },
                ),
            )
        }
    }

    fun dragCloudChatSafeRatio(ratio: Float) {
        _cloudLiveRatio.value = ratio.coerceIn(0.50f, 1.10f)
    }

    fun finishCloudSliderDrag() {
        val snap = _state.value
        val s = snap.cloudChatSession ?: return
        val slot = ChatSlotKey(snap.aiRedrawBackend, s.targetMode)
        val committed = _cloudLiveRatio.value.coerceIn(0.50f, 1.10f)
        _state.update { st ->
            val cur = st.cloudChatSession ?: return@update st
            st.copy(cloudChatSession = cur.copy(slotSafeRatios = cur.slotSafeRatios + (slot to committed)))
        }
        val draft = s.slotDrafts[slot] ?: return
        val slotJobKey = jobKeyFor(s.app.packageName, slot)
        if (abs(committed - draft.safeRatio) < 0.002f) {
            runningCloudRatioJobs.remove(slotJobKey)?.cancel()
            return
        }
        launchCloudRatioRecompose(
            CloudRatioTick(
                sessionAppPkg = s.app.packageName,
                slot = slot,
                draft = draft,
                safeRatio = committed,
                seq = tickSeq.incrementAndGet(),
            ),
        )
    }

    fun adoptCloudSnapshot(msg: CloudChatMessage) {
        val snapDraft = msg.snapshotDraft ?: return
        val slot = ChatSlotKey(msg.backend, msg.mode)
        _state.value.cloudChatSession?.let { s ->
            runningCloudRatioJobs.remove(jobKeyFor(s.app.packageName, slot))?.cancel()
        }
        _cloudLiveRatio.value = snapDraft.safeRatio
        var updatedSession: CloudChatSession? = null
        _state.update { st ->
            val s = st.cloudChatSession ?: return@update st
            val next = s.copy(
                targetMode = msg.mode,
                slotDrafts = s.slotDrafts + (slot to snapDraft),
                slotSafeRatios = s.slotSafeRatios + (slot to snapDraft.safeRatio),
            )
            updatedSession = next
            st.copy(
                aiRedrawBackend = msg.backend,
                cloudChatSession = next,
            )
        }
        updatedSession?.let { persistChatSessionAsync(it) }
        if (_state.value.workMode == WorkMode.ROOT && msg.mode == IconTargetMode.ART_PLUS && !snapDraft.bundle.hasArtPlusLargeTiles) {
            viewModelScope.launch { hydrateAllCachedArtPlusDraftsForRoot() }
        }
    }

    fun consumeCloudInputRestore() {
        _state.update { st ->
            val s = st.cloudChatSession ?: return@update st
            if (s.pendingInputRestore == null) st else st.copy(cloudChatSession = s.copy(pendingInputRestore = null))
        }
    }

    fun copyCloudChatMessage(msg: CloudChatMessage) {
        val textToCopy = if (msg.isUser) {
            msg.text
        } else {
            msg.rawModelOutput.ifBlank { msg.text }
        }
        if (textToCopy.isBlank()) return
        val appCtx = getApplication<Application>()
        val cm = appCtx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("cosicons_ai_message", textToCopy))
        postSnack("已复制到剪贴板")
    }

    fun countRevertAffectedTurns(userMsg: CloudChatMessage): Int {
        val s = _state.value.cloudChatSession ?: return 0
        return s.messages.count {
            it.isUser &&
                it.backend == userMsg.backend &&
                it.mode == userMsg.mode &&
                it.id >= userMsg.id
        }
    }

    fun revertCloudChatMessage(userMsgId: Long) {
        val cur = _state.value.cloudChatSession ?: return
        if (cur.isApplying || cur.isReverting) return
        val initialTarget = cur.messages.firstOrNull { it.id == userMsgId && it.isUser } ?: return
        val pkg = cur.app.packageName

        _state.update { st ->
            val s = st.cloudChatSession
            if (s != null && s.app.packageName == pkg && !s.isReverting) {
                st.copy(cloudChatSession = s.copy(isReverting = true))
            } else {
                st
            }
        }

        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            historyMutex.withLock {
                withContext(Dispatchers.IO) {
                    val snapBeforeCopy = _state.value.cloudChatSession
                    val targetMsg = snapBeforeCopy
                        ?.takeIf { it.app.packageName == pkg }
                        ?.messages
                        ?.firstOrNull { it.id == userMsgId && it.isUser }
                        ?: initialTarget.takeIf { snapBeforeCopy?.app?.packageName == pkg }
                    if (targetMsg == null) {
                        _state.update { st ->
                            val s = st.cloudChatSession
                            if (s != null && s.app.packageName == pkg && s.isReverting) {
                                st.copy(cloudChatSession = s.copy(isReverting = false))
                            } else {
                                st
                            }
                        }
                        return@withContext
                    }

                    val appCtx = getApplication<Application>()
                    val restoredAttachments = try {
                        CloudAiRedrawEngine.restageAttachmentsForPending(
                            context = appCtx,
                            attachments = targetMsg.attachments.takeLast(6),
                            nextIdProvider = { nextMsgId.incrementAndGet() },
                        )
                    } catch (ce: CancellationException) {
                        _state.update { st ->
                            val s = st.cloudChatSession
                            if (s != null && s.app.packageName == pkg && s.isReverting) {
                                st.copy(cloudChatSession = s.copy(isReverting = false))
                            } else {
                                st
                            }
                        }
                        throw ce
                    } catch (t: Throwable) {
                        AppDiagnosticLogger.warn("AiRevert", "撤回消息复制附件失败 pkg=$pkg, msgId=$userMsgId", t)
                        _state.update { st ->
                            val s = st.cloudChatSession
                            if (s != null && s.app.packageName == pkg && s.isReverting) {
                                st.copy(cloudChatSession = s.copy(isReverting = false))
                            } else {
                                st
                            }
                        }
                        postSnack("撤回失败：无法读取或暂存历史附件")
                        return@withContext
                    }

                    val slot = ChatSlotKey(targetMsg.backend, targetMsg.mode)
                    var committedSession: CloudChatSession? = null
                    var committedRatio: Float? = null
                    _state.update { st ->
                        val active = st.cloudChatSession
                        if (active == null || active.app.packageName != pkg ||
                            active.messages.none { it.id == userMsgId && it.isUser }
                        ) {
                            return@update st
                        }
                        val remainingMessages = active.messages.filterNot {
                            it.backend == targetMsg.backend &&
                                it.mode == targetMsg.mode &&
                                it.id >= targetMsg.id
                        }
                        val cfg = st.styleConfig
                        val rebuiltDrafts = HashMap(active.slotDrafts)
                        val rebuiltRatios = HashMap(active.slotSafeRatios)
                        val curSlotDraft = active.slotDrafts[slot]
                        val stillInRemaining = curSlotDraft != null && remainingMessages.any { msg ->
                            val snap = msg.snapshotDraft
                            msg.backend == slot.backend &&
                                msg.mode == slot.mode &&
                                snap != null &&
                                (snap === curSlotDraft || snap.rawBitmap === curSlotDraft.rawBitmap)
                        }
                        if (!stillInRemaining) {
                            val fallbackSnap = remainingMessages.lastOrNull {
                                it.backend == slot.backend && it.mode == slot.mode && it.snapshotDraft != null
                            }?.snapshotDraft
                            if (fallbackSnap != null) {
                                rebuiltDrafts[slot] = fallbackSnap
                                rebuiltRatios[slot] = fallbackSnap.safeRatio
                            } else {
                                rebuiltDrafts.remove(slot)
                                rebuiltRatios[slot] = when (slot.mode) {
                                    IconTargetMode.DARK -> cfg.darkSafeRatio
                                    IconTargetMode.ART_PLUS -> cfg.artSafeRatio
                                    IconTargetMode.MONET -> cfg.monetSafeRatio
                                }
                            }
                        }

                        val nextSending = active.sendingSlots - slot
                        val nextSession = active.copy(
                            targetMode = targetMsg.mode,
                            slotDrafts = rebuiltDrafts,
                            slotSafeRatios = rebuiltRatios,
                            sendingSlots = nextSending,
                            slotErrors = active.slotErrors - slot,
                            pendingAttachments = restoredAttachments,
                            messages = remainingMessages,
                            isReverting = false,
                            pendingInputRestore = nextMsgId.incrementAndGet() to targetMsg.text,
                        )
                        committedSession = nextSession
                        committedRatio = nextSession.safeRatioFor(
                            targetMsg.backend,
                            targetMsg.mode,
                            st.safeRatioFor(targetMsg.mode),
                        )
                        st.copy(
                            aiRedrawBackend = targetMsg.backend,
                            cloudChatSession = nextSession,
                            inFlightChatSessions = if (nextSending.isEmpty()) st.inFlightChatSessions - pkg else st.inFlightChatSessions,
                        )
                    }

                    val finalSession = committedSession
                    if (finalSession == null) {
                        for (att in restoredAttachments) {
                            att.payloadFile?.let { runCatching { it.delete() } }
                            att.previewBitmap?.let { if (!it.isRecycled) runCatching { it.recycle() } }
                        }
                        return@withContext
                    }

                    runningCloudRatioJobs.remove(jobKeyFor(pkg, slot))?.cancel()
                    runningCloudChatJobs.remove(jobKeyFor(pkg, slot))?.cancel()
                    syncKeepAliveService()
                    committedRatio?.let { _cloudLiveRatio.value = it }
                    persistChatSessionOnIoLocked(finalSession)
                }
            }
        }
    }

    fun clearCurrentCloudChatHistory() {
        cloudPreviewLoadJob?.cancel()
        val old = _state.value.cloudChatSession ?: return
        val pkg = old.app.packageName
        cancelCloudRatioJobsForPackage(pkg)
        cancelJobsForPackage(pkg)
        val cfg = _state.value.styleConfig
        synchronized(warmChatSessions) {
            warmChatSessions.remove(pkg)
        }
        val freshSession = CloudChatSession(
            app = old.app,
            targetMode = old.targetMode,
            originalPreview = old.originalPreview,
            slotSafeRatios = buildDefaultSlotRatios(cfg),
        )
        _cloudLiveRatio.value = freshSession.safeRatioFor(_state.value.aiRedrawBackend, freshSession.targetMode, _state.value.safeRatioFor(freshSession.targetMode))
        _state.update { st ->
            st.copy(
                cloudChatSession = freshSession,
                inFlightChatSessions = st.inFlightChatSessions - pkg,
                aiHistoryPackages = st.aiHistoryPackages - pkg,
            )
        }
        enqueueHistoryWrite {
            AiChatHistoryStore.clearPackageHistory(getApplication(), pkg)
            _state.update { it.copy(aiHistoryPackages = it.aiHistoryPackages - pkg) }
        }
        postSnack("已清除「${old.app.label}」对话与重绘记录")
    }

    fun clearAllAiChatHistory() {
        cloudPreviewLoadJob?.cancel()
        cancelCloudRatioJobsForPackage(null)
        runningCloudChatJobs.values.forEach { it.cancel() }
        runningCloudChatJobs.clear()
        syncKeepAliveService()
        synchronized(warmChatSessions) {
            warmChatSessions.clear()
        }
        val cfg = _state.value.styleConfig
        val oldActive = _state.value.cloudChatSession
        val freshActive = oldActive?.let { active ->
            CloudChatSession(
                app = active.app,
                targetMode = active.targetMode,
                originalPreview = active.originalPreview,
                slotSafeRatios = buildDefaultSlotRatios(cfg),
            )
        }
        if (freshActive != null) {
            _cloudLiveRatio.value = freshActive.safeRatioFor(_state.value.aiRedrawBackend, freshActive.targetMode, _state.value.safeRatioFor(freshActive.targetMode))
        }
        _state.update { st ->
            st.copy(
                cloudChatSession = freshActive,
                inFlightChatSessions = emptyMap(),
                aiHistoryPackages = emptySet(),
            )
        }
        enqueueHistoryWrite {
            AiChatHistoryStore.clearAllHistory(getApplication())
            _state.update { it.copy(aiHistoryPackages = emptySet()) }
        }
        postSnack("已清除全部 AI 对话与重绘记录")
    }

    fun setAiRedrawBackend(backend: AiRedrawBackend) {
        prefs.edit().putString("ai_redraw_backend", backend.name).apply()
        _state.update { st ->
            st.cloudChatSession?.let { s ->
                _cloudLiveRatio.value = s.safeRatioFor(backend, s.targetMode, st.safeRatioFor(s.targetMode))
            }
            st.copy(aiRedrawBackend = backend)
        }
    }

    fun startLocalAiDownload() {
        if (_state.value.localAiStatus.isDownloading) return
        localAiDownloadJob?.cancel()
        val appCtx = getApplication<Application>()
        _state.update { st ->
            st.copy(
                localAiStatus = st.localAiStatus.copy(
                    isDownloading = true,
                    errorMessage = null,
                    statusText = "正在连接镜像服务器…",
                ),
            )
        }
        localAiDownloadJob = viewModelScope.launch {
            try {
                val doneState = LocalAiRedrawEngine.downloadExtension(appCtx) { downloaded, total, step ->
                    val frac = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                    _state.update { st ->
                        st.copy(
                            localAiStatus = st.localAiStatus.copy(
                                isDownloading = true,
                                progress = frac,
                                downloadedBytes = downloaded,
                                totalBytes = total,
                                statusText = step,
                                errorMessage = null,
                            ),
                        )
                    }
                }
                _state.update { it.copy(localAiStatus = doneState) }
                postSnack("本地 AI 拓展下载完成，已可离线使用")
            } catch (cancelled: CancellationException) {
                _state.update { it.copy(localAiStatus = it.localAiStatus.copy(isDownloading = false, statusText = "下载已暂停")) }
                throw cancelled
            } catch (e: Throwable) {
                AppDiagnosticLogger.error("LocalAI", "本地 AI 拓展下载失败: ${e.message}", e)
                val snapped = withContext(Dispatchers.IO) { LocalAiRedrawEngine.inspectState(appCtx) }
                _state.update {
                    it.copy(
                        localAiStatus = snapped.copy(
                            isDownloading = false,
                            errorMessage = e.message ?: "下载失败",
                        ),
                    )
                }
                postSnack(e.message ?: "本地 AI 拓展下载失败")
            }
        }
    }

    fun cancelLocalAiDownload() {
        localAiDownloadJob?.cancel()
    }

    fun deleteLocalAiExtension() {
        val previousDownload = localAiDownloadJob
        previousDownload?.cancel()
        viewModelScope.launch(Dispatchers.IO) {
            previousDownload?.join()
            val appCtx = getApplication<Application>()
            LocalAiRedrawEngine.deleteExtension(appCtx)
            val fresh = LocalAiRedrawEngine.inspectState(appCtx)
            _state.update { it.copy(localAiStatus = fresh) }
            postSnack("已删除本地 AI 拓展并释放空间")
        }
    }

    fun sendCloudChatMessage(userText: String) {
        ensureAiStateHydrated()
        val current = _state.value.cloudChatSession ?: return
        val backend = _state.value.aiRedrawBackend
        val mode = current.targetMode
        val slot = ChatSlotKey(backend, mode)
        if (current.isSendingSlot(backend, mode)) return
        val aiCfg = _state.value.cloudAiConfig

        if (backend == AiRedrawBackend.LOCAL) {
            if (!_state.value.localAiStatus.isReady) {
                postSnack("请先下载本地 AI 拓展")
                return
            }
        } else {
            if (aiCfg.apiKey.isBlank()) {
                postSnack("请先配置云端 AI API Key")
                return
            }
        }

        val currentAtts = current.pendingAttachments
        val promptDisplay = userText.trim().ifEmpty {
            if (currentAtts.isNotEmpty()) {
                "参考上传的附件，重绘${mode.title}"
            } else if (backend == AiRedrawBackend.LOCAL) {
                "提取核心主体并优化${mode.title}"
            } else {
                "按${mode.title}风格清晰重绘"
            }
        }
        val userMsg = CloudChatMessage(
            id = nextMsgId.incrementAndGet(),
            isUser = true,
            mode = mode,
            text = promptDisplay,
            backend = backend,
            attachments = currentAtts,
        )

        val historyBefore = current.messages
            .filter { it.mode == mode && it.backend == backend }
            .map {
                AiHistoryTurn(
                    isUser = it.isUser,
                    text = it.text,
                    rawModelSvgOrReply = it.rawModelOutput,
                    attachments = it.attachments,
                )
            }

        val prevSlotDraft = current.slotDrafts[slot]
        val latestBmp = prevSlotDraft?.rawBitmap?.takeIf { !it.isRecycled }
        val previousAssets = prevSlotDraft?.takeIf { !it.rawBitmap.isRecycled }?.let {
            CloudRedrawPreviousAssets(
                rawBitmap = it.rawBitmap,
                transparentForeground = it.transparentForeground,
                artBgBitmap = it.artBgBitmap,
                multiRatioSlots = it.multiRatioSlots,
            )
        }
        val includeLargeTiles = _state.value.workMode == WorkMode.ROOT
        val activeRatio = current.safeRatioFor(backend, mode, _state.value.safeRatioFor(mode))
        val baseCfg = _state.value.styleConfig
        val styleCfg = when (mode) {
            IconTargetMode.DARK -> baseCfg.copy(darkSafeRatio = activeRatio)
            IconTargetMode.ART_PLUS -> baseCfg.copy(artSafeRatio = activeRatio)
            IconTargetMode.MONET -> baseCfg.copy(monetSafeRatio = activeRatio)
        }

        val pkg = current.app.packageName
        val appLabel = current.app.label
        val jobKey = jobKeyFor(pkg, slot)
        if (runningCloudChatJobs[jobKey]?.isInFlight() == true) return

        var sentSnapshot: CloudChatSession? = null
        _state.update { st ->
            val s = st.cloudChatSession ?: return@update st
            if (s.app.packageName != pkg) return@update st
            val next = s.copy(
                pendingAttachments = emptyList(),
                messages = s.messages + userMsg,
                sendingSlots = s.sendingSlots + slot,
                slotErrors = s.slotErrors - slot,
            )
            sentSnapshot = next
            st.copy(cloudChatSession = next)
        }
        sentSnapshot?.let { persistChatSessionAsync(it) }

        val launchedJob = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                runCatching {
                    if (backend == AiRedrawBackend.LOCAL) {
                        LocalAiRedrawEngine.chatRedrawLocal(
                            context = getApplication(),
                            composer = composer,
                            packageName = pkg,
                            originalPreview = current.originalPreview,
                            targetMode = mode,
                            history = historyBefore,
                            userInstruction = promptDisplay,
                            currentAttachments = currentAtts,
                            styleConfig = styleCfg,
                            includeLargeTiles = includeLargeTiles,
                        )
                    } else {
                        CloudAiRedrawEngine.chatRedrawForMode(
                            context = getApplication(),
                            composer = composer,
                            appLabel = appLabel,
                            packageName = pkg,
                            originalPreview = current.originalPreview,
                            latestPreviewOrNull = latestBmp,
                            targetMode = mode,
                            history = historyBefore,
                            userInstruction = promptDisplay,
                            currentAttachments = currentAtts,
                            aiConfig = aiCfg,
                            styleConfig = styleCfg,
                            includeLargeTiles = includeLargeTiles,
                            previousAssets = previousAssets,
                        )
                    }
                }.fold(
                    onSuccess = { rawRes ->
                        val res = if (_state.value.workMode == WorkMode.ROOT &&
                            mode == IconTargetMode.ART_PLUS &&
                            !rawRes.bundle.hasArtPlusLargeTiles &&
                            !rawRes.rawBitmap.isRecycled
                        ) {
                            val fullBundle = withContext(Dispatchers.Default) {
                                composer.composeFromCloudRedraw(
                                    aiBitmap = rawRes.rawBitmap,
                                    alreadyTransparentForeground = rawRes.transparentForeground,
                                    targetMode = mode,
                                    baseBundle = null,
                                    config = styleCfg,
                                    artBgBitmap = rawRes.artBgBitmap,
                                    multiRatioSlots = rawRes.multiRatioSlots,
                                    includeLargeTiles = true,
                                )
                            }
                            rawRes.bundle.recycleOwnedBitmaps()
                            rawRes.copy(bundle = fullBundle)
                        } else {
                            rawRes
                        }
                        var visibleSavedSession: CloudChatSession? = null
                        var bgCompletedToStash: CloudChatSession? = null
                        var bgPartialPersist: CloudChatSession? = null
                        _state.update { st ->
                            val visibleS = st.cloudChatSession?.takeIf { it.app.packageName == pkg }
                            val bgS = st.inFlightChatSessions[pkg]
                            val targetS = visibleS ?: bgS
                            if (targetS == null) {
                                res.bundle.recycleOwnedBitmaps()
                                if (!res.rawBitmap.isRecycled) res.rawBitmap.recycle()
                                res.artBgBitmap?.let { if (!it.isRecycled) it.recycle() }
                                res.multiRatioSlots?.recycleUnkept()
                                return@update st
                            }
                            val draft = CloudModeDraft(
                                bundle = res.bundle,
                                rawBitmap = res.rawBitmap,
                                transparentForeground = res.transparentForeground,
                                safeRatio = targetS.safeRatioFor(backend, mode, activeRatio),
                                artBgBitmap = res.artBgBitmap,
                                multiRatioSlots = res.multiRatioSlots,
                            )
                            val aiMsg = CloudChatMessage(
                                id = nextMsgId.incrementAndGet(),
                                isUser = false,
                                mode = mode,
                                text = res.replyText,
                                backend = backend,
                                rawModelOutput = res.rawModelOutput,
                                snapshotDraft = draft,
                            )
                            val nextSending = targetS.sendingSlots - slot
                            val nextSession = targetS.copy(
                                slotDrafts = targetS.slotDrafts + (slot to draft),
                                messages = targetS.messages + aiMsg,
                                sendingSlots = nextSending,
                                slotErrors = targetS.slotErrors - slot,
                            )
                            if (visibleS != null) {
                                visibleSavedSession = nextSession
                                st.copy(
                                    cloudChatSession = nextSession,
                                    inFlightChatSessions = if (nextSending.isEmpty()) st.inFlightChatSessions - pkg else st.inFlightChatSessions,
                                )
                            } else if (nextSending.isEmpty()) {
                                bgCompletedToStash = nextSession
                                st.copy(inFlightChatSessions = st.inFlightChatSessions - pkg)
                            } else {
                                bgPartialPersist = nextSession
                                st.copy(inFlightChatSessions = st.inFlightChatSessions + (pkg to nextSession))
                            }
                        }
                        visibleSavedSession?.let { persistChatSessionAsync(it) }
                        bgPartialPersist?.let {
                            persistChatSessionAsync(it)
                            postSnack("「$appLabel」${mode.title}重绘已完成")
                        }
                        bgCompletedToStash?.let { completed ->
                            stashCloudSession(completed)
                            postSnack("「$appLabel」${mode.title}重绘已完成")
                        }
                    },
                    onFailure = { e ->
                        if (e is CancellationException) throw e
                        val errText = e.message ?: "请求失败"
                        AppDiagnosticLogger.error(
                            "AIRedraw",
                            "重绘失败 pkg=$pkg, backend=${backend.name}, mode=${mode.name}: $errText",
                            e,
                        )
                        var visibleFailedPersist: CloudChatSession? = null
                        var bgFailedSession: CloudChatSession? = null
                        _state.update { st ->
                            val visibleS = st.cloudChatSession?.takeIf { it.app.packageName == pkg }
                            val bgS = st.inFlightChatSessions[pkg]
                            when {
                                visibleS != null -> {
                                    val nextSending = visibleS.sendingSlots - slot
                                    val updated = visibleS.copy(
                                        sendingSlots = nextSending,
                                        slotErrors = visibleS.slotErrors + (slot to errText),
                                    )
                                    visibleFailedPersist = updated
                                    st.copy(
                                        cloudChatSession = updated,
                                        inFlightChatSessions = if (nextSending.isEmpty()) st.inFlightChatSessions - pkg else st.inFlightChatSessions,
                                    )
                                }
                                bgS != null -> {
                                    val nextSending = bgS.sendingSlots - slot
                                    val updated = bgS.copy(
                                        sendingSlots = nextSending,
                                        slotErrors = bgS.slotErrors + (slot to errText),
                                    )
                                    bgFailedSession = updated
                                    if (nextSending.isEmpty()) {
                                        st.copy(inFlightChatSessions = st.inFlightChatSessions - pkg)
                                    } else {
                                        st.copy(inFlightChatSessions = st.inFlightChatSessions + (pkg to updated))
                                    }
                                }
                                else -> st
                            }
                        }
                        visibleFailedPersist?.let { persistChatSessionAsync(it) }
                        bgFailedSession?.let { failed ->
                            if (failed.hasAnySending) persistChatSessionAsync(failed) else stashCloudSession(failed)
                            postSnack("「$appLabel」重绘失败：$errText")
                        }
                    },
                )
            } finally {
                runningCloudChatJobs.remove(jobKey, coroutineContext[Job])
                syncKeepAliveService()
            }
        }
        runningCloudChatJobs[jobKey] = launchedJob
        launchedJob.start()
        syncKeepAliveService()
    }

    fun toggleCloudTileSelection(tileSlot: CustomTileSlot) {
        var persisted: CloudChatSession? = null
        _state.update { st ->
            val cur = st.cloudChatSession ?: return@update st
            val key = ChatSlotKey(st.aiRedrawBackend, cur.targetMode)
            val prev = cur.selectedSlots[key].orEmpty()
            val nextSet = if (tileSlot in prev) prev - tileSlot else prev + tileSlot
            val nextMap = if (nextSet.isEmpty()) {
                cur.selectedSlots - key
            } else {
                cur.selectedSlots + (key to nextSet)
            }
            val next = cur.copy(selectedSlots = nextMap)
            if (next.messages.isNotEmpty() || next.slotDrafts.isNotEmpty() || next.slotErrors.isNotEmpty()) {
                persisted = next
            }
            st.copy(cloudChatSession = next)
        }
        persisted?.let { persistChatSessionAsync(it) }
    }

    private fun modePrimaryMarkerName(mode: IconTargetMode): String = when (mode) {
        IconTargetMode.DARK -> "rec_night.png"
        IconTargetMode.ART_PLUS -> "recfg.png"
        IconTargetMode.MONET -> "monochrome.png"
    }

    private fun ensureBaseModeFilesInDir(
        appCtx: Application,
        pkg: String,
        mode: IconTargetMode,
        targetDir: File,
        preferPullFromDevice: Boolean,
    ) {
        val marker = modePrimaryMarkerName(mode)
        if (File(targetDir, marker).isFile) return
        if (!targetDir.exists()) targetDir.mkdirs()

        val allModeFiles = GeneratedStudioBundle.slotFileNames(mode, CustomTileSlot.entries.toSet())
        val candidates = listOf(
            File(generatedRoot, pkg),
            File(RootDeployer.moduleStageRoot(appCtx), pkg),
        )
        for (src in candidates) {
            if (src.absolutePath != targetDir.absolutePath && File(src, marker).isFile) {
                for (fn in allModeFiles) {
                    val sf = File(src, fn)
                    if (sf.isFile) runCatching { sf.copyTo(File(targetDir, fn), overwrite = true) }
                }
                if (File(targetDir, marker).isFile) return
            }
        }

        if (preferPullFromDevice && RootDeployer.pullExistingModeFilesFromDevice(appCtx, pkg, mode, targetDir)) {
            return
        }

        runCatching {
            val layers = PureIconScanner.extractRawLayers(appCtx, pkg) ?: return@runCatching
            try {
                val baseBundle = composer.composeSingleMode(
                    layers = layers,
                    mode = mode,
                    config = _state.value.styleConfig,
                    includeLargeTiles = true,
                )
                baseBundle.writeModeToDirectory(targetDir, mode)
                baseBundle.recycleOwnedBitmaps()
            } finally {
                layers.recycleAll()
            }
        }
    }

    fun applyCloudChatCurrentMode() {
        val snap = _state.value
        val current = snap.cloudChatSession ?: return
        if (current.isApplying) return
        val mode = current.targetMode
        val backend = snap.aiRedrawBackend
        val draft = current.draftFor(backend, mode) ?: return
        val selected = current.selectedTilesFor(backend, mode)
        val isPartialSlots = selected.isNotEmpty() && selected.size < CustomTileSlot.entries.size
        val selectedLabel = CustomTileSlot.entries.filter { it in selected }.joinToString("、") { it.label }

        viewModelScope.launch(Dispatchers.IO) {
            _state.update { st ->
                st.copy(cloudChatSession = st.cloudChatSession?.copy(isApplying = true))
            }
            try {
                val appCtx = getApplication<Application>()
                val pkg = current.app.packageName
                val outDir = File(generatedRoot, pkg)
                val slotKey = ChatSlotKey(backend, mode)
                val readyDraft = withContext(Dispatchers.Default) {
                    ensureArtPlusDraftLargeTiles(draft, mode)
                }
                if (readyDraft !== draft) {
                    var replacedOld = false
                    _state.update { st ->
                        val s = st.cloudChatSession ?: return@update st
                        if (s.app.packageName != pkg || s.slotDrafts[slotKey] !== draft) return@update st
                        replacedOld = true
                        val syncedMsgs = s.messages.map { m ->
                            if (m.snapshotDraft === draft) m.copy(snapshotDraft = readyDraft) else m
                        }
                        st.copy(cloudChatSession = s.copy(slotDrafts = s.slotDrafts + (slotKey to readyDraft), messages = syncedMsgs))
                    }
                    if (replacedOld) draft.bundle.recycleOwnedBitmaps()
                }

                val onlyNames: Set<String>? = if (isPartialSlots) {
                    val hasOnDevice = RootDeployer.hasDeployedModeOnDevice(appCtx, pkg, mode)
                    if (hasOnDevice) {
                        readyDraft.bundle.writeSelectedSlotsToDirectory(outDir, mode, selected)
                        GeneratedStudioBundle.slotFileNames(mode, selected)
                    } else {
                        ensureBaseModeFilesInDir(appCtx, pkg, mode, outDir, preferPullFromDevice = false)
                        readyDraft.bundle.writeSelectedSlotsToDirectory(outDir, mode, selected)
                        null
                    }
                } else {
                    readyDraft.bundle.writeModeToDirectory(outDir, mode)
                    null
                }
                if (readyDraft !== draft && _state.value.cloudChatSession?.slotDrafts?.get(slotKey) !== readyDraft) {
                    readyDraft.bundle.recycleOwnedBitmaps()
                }

                val res = RootDeployer.deployModePackages(
                    context = appCtx,
                    generatedUxDir = generatedRoot,
                    packages = listOf(pkg),
                    modes = setOf(mode),
                    refreshLauncher = true,
                    onlyFileNames = onlyNames,
                )
                res.fold(
                    onSuccess = {
                        AppDiagnosticLogger.info("RootDeploy", "AI 重绘写入成功 pkg=$pkg, mode=${mode.name}, partial=$isPartialSlots")
                        val msg = if (isPartialSlots) {
                            "已替换「${current.app.label}」${mode.shortTitle}（$selectedLabel）并刷新桌面"
                        } else {
                            "已写入「${current.app.label}」${mode.title}并刷新桌面"
                        }
                        postSnack(msg)
                        refreshAppList()
                    },
                    onFailure = { e ->
                        AppDiagnosticLogger.error("RootDeploy", "AI 重绘写入失败 pkg=$pkg, mode=${mode.name}", e)
                        postSnack("写入失败：${e.message}")
                    },
                )
            } finally {
                _state.update { st ->
                    st.copy(cloudChatSession = st.cloudChatSession?.copy(isApplying = false))
                }
            }
        }
    }

    fun stageCloudChatCurrentMode() {
        val snap = _state.value
        val current = snap.cloudChatSession ?: return
        if (current.isApplying) return
        val mode = current.targetMode
        val backend = snap.aiRedrawBackend
        val draft = current.draftFor(backend, mode) ?: return
        val selected = current.selectedTilesFor(backend, mode)
        val isPartialSlots = selected.isNotEmpty() && selected.size < CustomTileSlot.entries.size
        val selectedLabel = CustomTileSlot.entries.filter { it in selected }.joinToString("、") { it.label }

        viewModelScope.launch(Dispatchers.IO) {
            _state.update { st ->
                st.copy(cloudChatSession = st.cloudChatSession?.copy(isApplying = true))
            }
            try {
                val appCtx = getApplication<Application>()
                val pkg = current.app.packageName
                val stageRoot = RootDeployer.moduleStageRoot(appCtx)
                val stageDir = File(stageRoot, pkg)
                val slotKey = ChatSlotKey(backend, mode)
                val readyDraft = withContext(Dispatchers.Default) {
                    ensureArtPlusDraftLargeTiles(draft, mode)
                }
                if (readyDraft !== draft) {
                    var replacedOld = false
                    _state.update { st ->
                        val s = st.cloudChatSession ?: return@update st
                        if (s.app.packageName != pkg || s.slotDrafts[slotKey] !== draft) return@update st
                        replacedOld = true
                        val syncedMsgs = s.messages.map { m ->
                            if (m.snapshotDraft === draft) m.copy(snapshotDraft = readyDraft) else m
                        }
                        st.copy(cloudChatSession = s.copy(slotDrafts = s.slotDrafts + (slotKey to readyDraft), messages = syncedMsgs))
                    }
                    if (replacedOld) draft.bundle.recycleOwnedBitmaps()
                }
                if (isPartialSlots) {
                    ensureBaseModeFilesInDir(appCtx, pkg, mode, stageDir, preferPullFromDevice = true)
                    readyDraft.bundle.writeSelectedSlotsToDirectory(stageDir, mode, selected)
                } else {
                    readyDraft.bundle.writeModeToDirectory(stageDir, mode)
                }
                if (readyDraft !== draft && _state.value.cloudChatSession?.slotDrafts?.get(slotKey) !== readyDraft) {
                    readyDraft.bundle.recycleOwnedBitmaps()
                }
                RootDeployer.saveStagedMeta(appCtx, pkg, mode, draft.safeRatio, null)
                val nextStaged = RootDeployer.scanModuleStage(appCtx)
                _state.update { it.copy(stagedByMode = nextStaged) }
                val msg = if (isPartialSlots) {
                    "已替换「${current.app.label}」${mode.shortTitle}（$selectedLabel）加入待打包（共 ${nextStaged.allPackages.size} 项）"
                } else {
                    "已将「${current.app.label}」${mode.title}加入待打包（共 ${nextStaged.allPackages.size} 项）"
                }
                postSnack(msg)
            } finally {
                _state.update { st ->
                    st.copy(cloudChatSession = st.cloudChatSession?.copy(isApplying = false))
                }
            }
        }
    }

    fun stageCloudChatToPack() {
        saveCloudChatToPackInternal(installNow = false)
    }

    fun applyCloudChatToPackAndInstall() {
        saveCloudChatToPackInternal(installNow = true)
    }

    private fun saveCloudChatToPackInternal(installNow: Boolean) {
        val snap = _state.value
        val current = snap.cloudChatSession ?: return
        if (current.isApplying) return
        val mode = current.targetMode
        val draft = current.draftFor(snap.aiRedrawBackend, mode) ?: return
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { st ->
                st.copy(cloudChatSession = st.cloudChatSession?.copy(isApplying = true))
            }
            try {
                val appCtx = getApplication<Application>()
                val pkg = current.app.packageName
                CompanionIconPackBuilder.saveBundleToPackStage(appCtx, pkg, draft.bundle, mode)
                CompanionIconPackBuilder.savePackStageMeta(
                    context = appCtx,
                    pkg = pkg,
                    mode = mode,
                    safeRatio = draft.safeRatio,
                    brandTintWhite = null,
                )
                val nextPackStaged = CompanionIconPackBuilder.scanPackStage(appCtx)
                val nextPackPending = CompanionIconPackBuilder.scanPendingPackStage(appCtx, _state.value.installedPackStatus)
                _state.update { st ->
                    st.copy(
                        packStagedByMode = nextPackStaged,
                        packPendingByMode = nextPackPending,
                    )
                }
                if (installNow) {
                    mainHandler.post { buildAndInstallPackForMode(mode) }
                } else {
                    postSnack("已将「${current.app.label}」加入${mode.shortTitle}图标包（共 ${nextPackStaged.forMode(mode).size} 项）")
                }
            } finally {
                _state.update { st ->
                    st.copy(cloudChatSession = st.cloudChatSession?.copy(isApplying = false))
                }
            }
        }
    }

    // -----------------------------------------------------------------------
    // Batch On-Device Generation & Module / Restore
    // -----------------------------------------------------------------------

    fun cancelBatch() {
        batchJob?.cancel()
        _state.update { it.copy(batchProgress = null) }
    }

    fun runBatchOnDeviceDeploy(mode: IconTargetMode) {
        if (batchJob?.isActive == true) return
        val snap = _state.value
        val sel = snap.selectedForLocal(mode)
        val targets = filterAppsForWorkMode(snap.apps, WorkMode.ROOT).filter { sel.contains(it.packageName) }
        if (targets.isEmpty()) return

        batchJob = viewModelScope.launch(Dispatchers.Default) {
            try {
                val deployedPkgs = ArrayList<String>(targets.size)
                for ((idx, app) in targets.withIndex()) {
                    ensureActive()
                    _state.update {
                        it.copy(batchProgress = BatchProgress("正在生成${mode.title}", idx + 1, targets.size, app.label))
                    }
                    runCatching {
                        val layers = PureIconScanner.extractRawLayers(getApplication(), app.packageName) ?: return@runCatching
                        try {
                            val bundle = composer.composeSingleMode(
                                layers = layers,
                                mode = mode,
                                config = snap.styleConfig,
                                includeLargeTiles = true,
                            )
                            bundle.writeModeToDirectory(File(generatedRoot, app.packageName), mode)
                            bundle.recycleOwnedBitmaps()
                            deployedPkgs.add(app.packageName)
                        } finally {
                            layers.recycleAll()
                        }
                    }
                }
                ensureActive()
                _state.update { it.copy(batchProgress = null, busyMessage = "正在应用 ${deployedPkgs.size} 项${mode.title}…") }
                val res = withContext(Dispatchers.IO) {
                    RootDeployer.deployModePackages(
                        context = getApplication(),
                        generatedUxDir = generatedRoot,
                        packages = deployedPkgs,
                        modes = setOf(mode),
                        refreshLauncher = true,
                    )
                }
                _state.update { it.copy(busyMessage = null) }
                exitLocalMultiSelect()
                res.fold(
                    onSuccess = { cnt ->
                        AppDiagnosticLogger.info("RootDeploy", "批量写入成功 mode=${mode.name}, count=$cnt")
                        postSnack("已写入 $cnt 项${mode.title}并刷新桌面")
                        refreshAppList()
                    },
                    onFailure = { e ->
                        AppDiagnosticLogger.error("RootDeploy", "批量写入失败 mode=${mode.name}, count=${deployedPkgs.size}", e)
                        postSnack("写入失败：${e.message}")
                    },
                )
            } finally {
                _state.update { it.copy(batchProgress = null, busyMessage = null) }
            }
        }
    }

    /**
     * Accumulates generated icons for the currently selected packages & mode into
     * the persistent module staging directory (`filesDir/module_stage`).
     */
    fun runBatchStageModule(mode: IconTargetMode) {
        if (batchJob?.isActive == true) return
        val snap = _state.value
        val sel = snap.selectedForLocal(mode)
        val targets = filterAppsForWorkMode(snap.apps, WorkMode.ROOT).filter { sel.contains(it.packageName) }
        if (targets.isEmpty()) return

        batchJob = viewModelScope.launch(Dispatchers.Default) {
            val appCtx = getApplication<Application>()
            var finalStageRefreshed = false
            try {
                val stageRoot = RootDeployer.moduleStageRoot(appCtx)
                val defaultRatio = snap.safeRatioFor(mode)
                val defaultTint = snap.styleConfig.tintPureWhiteForegroundWithBrand
                var addedCount = 0
                for ((idx, app) in targets.withIndex()) {
                    ensureActive()
                    _state.update {
                        it.copy(batchProgress = BatchProgress("正在存入待打包列表", idx + 1, targets.size, app.label))
                    }
                    runCatching {
                        val layers = PureIconScanner.extractRawLayers(appCtx, app.packageName) ?: return@runCatching
                        try {
                            val bundle = composer.composeSingleMode(
                                layers = layers,
                                mode = mode,
                                config = snap.styleConfig,
                                includeLargeTiles = true,
                            )
                            bundle.writeModeToDirectory(File(stageRoot, app.packageName), mode)
                            bundle.recycleOwnedBitmaps()
                            RootDeployer.saveStagedMeta(appCtx, app.packageName, mode, defaultRatio, defaultTint)
                            addedCount++
                        } finally {
                            layers.recycleAll()
                        }
                    }
                }
                ensureActive()
                val nextStaged = withContext(Dispatchers.IO) { RootDeployer.scanModuleStage(appCtx) }
                _state.update { it.copy(batchProgress = null, stagedByMode = nextStaged) }
                finalStageRefreshed = true
                exitLocalMultiSelect()
                postSnack("已将 $addedCount 项${mode.title}加入待打包（共 ${nextStaged.allPackages.size} 项）")
            } finally {
                if (!finalStageRefreshed) {
                    val nextStaged = withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
                        RootDeployer.scanModuleStage(appCtx)
                    }
                    _state.update { it.copy(batchProgress = null, stagedByMode = nextStaged) }
                }
            }
        }
    }

    fun removeSingleStagedApp(pkg: String, label: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val appCtx = getApplication<Application>()
            RootDeployer.removeStagedPackages(appCtx, listOf(pkg))
            val nextStaged = RootDeployer.scanModuleStage(appCtx)
            _state.update { s ->
                s.copy(
                    stagedByMode = nextStaged,
                    localSelectedStaged = s.localSelectedStaged.intersect(nextStaged.allPackages),
                )
            }
            postSnack("已从待打包移出「$label」")
        }
    }

    fun removeSelectedStagedApps() {
        val sel = _state.value.localSelectedStaged
        if (sel.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val appCtx = getApplication<Application>()
            RootDeployer.removeStagedPackages(appCtx, sel)
            val nextStaged = RootDeployer.scanModuleStage(appCtx)
            exitLocalMultiSelect()
            _state.update { it.copy(stagedByMode = nextStaged) }
            postSnack("已从待打包移出 ${sel.size} 项应用")
        }
    }

    fun clearAllStagedApps() {
        viewModelScope.launch(Dispatchers.IO) {
            val appCtx = getApplication<Application>()
            RootDeployer.clearAllStaged(appCtx)
            val nextStaged = RootDeployer.scanModuleStage(appCtx)
            exitLocalMultiSelect()
            _state.update { it.copy(stagedByMode = nextStaged) }
            postSnack("已清空待打包列表")
        }
    }

    // -----------------------------------------------------------------------
    // Normal Mode: Companion Icon Pack Batch Staging & APK Build / Install
    // -----------------------------------------------------------------------

    fun runBatchPackAction(mode: IconTargetMode, installNow: Boolean) {
        if (batchJob?.isActive == true) return
        val snap = _state.value
        val sel = snap.selectedForLocal(mode)
        val targets = snap.apps.filter { sel.contains(it.packageName) }
        if (targets.isEmpty()) return

        batchJob = viewModelScope.launch(Dispatchers.Default) {
            val appCtx = getApplication<Application>()
            var finalStageRefreshed = false
            try {
                val defaultRatio = snap.safeRatioFor(mode)
                val defaultTint = snap.styleConfig.tintPureWhiteForegroundWithBrand
                var addedCount = 0
                for ((idx, app) in targets.withIndex()) {
                    ensureActive()
                    _state.update {
                        it.copy(batchProgress = BatchProgress("正在生成${mode.title}", idx + 1, targets.size, app.label))
                    }
                    runCatching {
                        val layers = PureIconScanner.extractRawLayers(appCtx, app.packageName) ?: return@runCatching
                        try {
                            val bundle = composer.composeSingleMode(
                                layers = layers,
                                mode = mode,
                                config = snap.styleConfig,
                                includeLargeTiles = false,
                            )
                            CompanionIconPackBuilder.saveBundleToPackStage(appCtx, app.packageName, bundle, mode)
                            bundle.recycleOwnedBitmaps()
                            CompanionIconPackBuilder.savePackStageMeta(appCtx, app.packageName, mode, defaultRatio, defaultTint)
                            addedCount++
                        } finally {
                            layers.recycleAll()
                        }
                    }
                }
                ensureActive()
                val (nextPackStaged, nextPackPending) = withContext(Dispatchers.IO) {
                    CompanionIconPackBuilder.scanPackStage(appCtx) to
                        CompanionIconPackBuilder.scanPendingPackStage(appCtx, _state.value.installedPackStatus)
                }
                _state.update {
                    it.copy(
                        batchProgress = null,
                        packStagedByMode = nextPackStaged,
                        packPendingByMode = nextPackPending,
                    )
                }
                finalStageRefreshed = true
                exitLocalMultiSelect()
                if (installNow && addedCount > 0) {
                    mainHandler.post { buildAndInstallPackForMode(mode) }
                } else {
                    postSnack("已将 $addedCount 项加入${mode.shortTitle}图标包（共 ${nextPackStaged.forMode(mode).size} 项）")
                }
            } finally {
                if (!finalStageRefreshed) {
                    val (nextPackStaged, nextPackPending) = withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
                        CompanionIconPackBuilder.scanPackStage(appCtx) to
                            CompanionIconPackBuilder.scanPendingPackStage(appCtx, _state.value.installedPackStatus)
                    }
                    _state.update {
                        it.copy(
                            batchProgress = null,
                            packStagedByMode = nextPackStaged,
                            packPendingByMode = nextPackPending,
                        )
                    }
                }
            }
        }
    }

    fun buildAndInstallPack() {
        runWithInstallPermission {
            viewModelScope.launch(Dispatchers.Default) {
                buildAndInstallPackInternal(_state.value.packStyle)
            }
        }
    }

    fun buildAndInstallPackForMode(mode: IconTargetMode = _state.value.localMode) {
        runWithInstallPermission {
            viewModelScope.launch(Dispatchers.Default) {
                buildAndInstallPackForModeInternal(mode)
            }
        }
    }

    fun buildAndInstallPackFromHome(currentTabMode: IconTargetMode) {
        val snap = _state.value
        val tabHasPending = snap.packPendingByMode.forMode(currentTabMode).isNotEmpty()
        if (tabHasPending) {
            buildAndInstallPackForMode(currentTabMode)
            return
        }
        val activeStyleMode = snap.packStyle.targetMode
        val installedCorner = snap.installedPackStatus.cornerPreset ?: IconPackCornerPreset.ROUNDED_RECT
        val styleOrCornerDirty = installedCorner != snap.packCornerPreset ||
            (snap.installedPackStatus.packages.isNotEmpty() && snap.installedPackStatus.packStyle != snap.packStyle)
        if (snap.packPendingByMode.forMode(activeStyleMode).isNotEmpty() || styleOrCornerDirty) {
            buildAndInstallPack()
        } else {
            buildAndInstallPackForMode(currentTabMode)
        }
    }

    private suspend fun buildAndInstallPackForModeInternal(mode: IconTargetMode) {
        val targetStyle = IconPackStyle.fromTargetMode(mode)
        prefs.edit().putString("pack_style", targetStyle.name).apply()
        _state.update { it.copy(packStyle = targetStyle) }
        buildAndInstallPackInternal(targetStyle)
    }

    private suspend fun buildAndInstallPackInternal(packStyle: IconPackStyle) {
        val appCtx = getApplication<Application>()
        val corner = _state.value.packCornerPreset
        val msg = "正在构建「${packStyle.title}」图标包…"
        _state.update { it.copy(busyMessage = msg) }
        val res = try {
            withContext(Dispatchers.IO) {
                CompanionIconPackBuilder.buildSignedIconPackApk(
                    context = appCtx,
                    packStyle = packStyle,
                    cornerPreset = corner,
                )
            }
        } finally {
            _state.update { it.copy(busyMessage = null) }
        }
        res.fold(
            onSuccess = { apkFile ->
                AppDiagnosticLogger.info("IconPack", "构建伴生图标包成功 style=${packStyle.name}, corner=${corner.name}, size=${apkFile.length()}")
                triggerPackInstallOnMain(apkFile)
            },
            onFailure = { e ->
                AppDiagnosticLogger.error("IconPack", "构建伴生图标包失败 style=${packStyle.name}, corner=${corner.name}", e)
                postSnack(e.message ?: "写入图标包失败")
            },
        )
    }

    fun removeManagedPackApps(packages: Set<String>) {
        if (packages.isEmpty()) return
        val installedPkgs = _state.value.installedPackStatus.packages
        if ((packages intersect installedPkgs).isEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                val appCtx = getApplication<Application>()
                CompanionIconPackBuilder.removePackStagedPackages(appCtx, packages, mode = null)
                val nextStaged = CompanionIconPackBuilder.scanPackStage(appCtx)
                val nextPending = CompanionIconPackBuilder.scanPendingPackStage(appCtx, _state.value.installedPackStatus)
                _state.update {
                    it.copy(
                        packStagedByMode = nextStaged,
                        packPendingByMode = nextPending,
                    )
                }
                postSnack("已移除 ${packages.size} 项待更新图标")
            }
        } else {
            removeInstalledPackApps(packages)
        }
    }

    fun discardPendingPackApps() {
        val snap = _state.value
        val activeMode = snap.packStyle.targetMode
        val pendingForActive = snap.packPendingByMode.forMode(activeMode)
        if (pendingForActive.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val appCtx = getApplication<Application>()
            val installedStatus = _state.value.installedPackStatus
            CompanionIconPackBuilder.discardPendingPackChanges(appCtx, installedStatus, mode = activeMode)
            val nextStaged = CompanionIconPackBuilder.scanPackStage(appCtx)
            val nextPending = CompanionIconPackBuilder.scanPendingPackStage(appCtx, installedStatus)
            _state.update {
                it.copy(
                    packStagedByMode = nextStaged,
                    packPendingByMode = nextPending,
                )
            }
            postSnack("已撤销 ${pendingForActive.size} 项尚未重装的待更新图标")
        }
    }

    fun removeInstalledPackApps(packages: Set<String>) {
        if (packages.isEmpty()) return
        runWithInstallPermission {
            viewModelScope.launch(Dispatchers.Default) {
                val appCtx = getApplication<Application>()
                val corner = _state.value.packCornerPreset
                val preferredStyle = _state.value.packStyle
                _state.update { it.copy(busyMessage = "正在移除 ${packages.size} 项适配图标并重新构建…") }
                val res = try {
                    withContext(Dispatchers.IO) {
                        val apkRes = CompanionIconPackBuilder.removeInstalledPackagesAndRebuildApk(
                            context = appCtx,
                            packagesToRemove = packages,
                            fallbackCornerPreset = corner,
                            preferredPackStyle = preferredStyle,
                        )
                        val nextStaged = CompanionIconPackBuilder.scanPackStage(appCtx)
                        val nextPending = CompanionIconPackBuilder.scanPendingPackStage(appCtx, _state.value.installedPackStatus)
                        _state.update {
                            it.copy(
                                packStagedByMode = nextStaged,
                                packPendingByMode = nextPending,
                            )
                        }
                        apkRes
                    }
                } finally {
                    _state.update { it.copy(busyMessage = null) }
                }
                res.fold(
                    onSuccess = { apkFile ->
                        AppDiagnosticLogger.info("IconPack", "移除 ${packages.size} 项后重构图标包成功")
                        triggerPackInstallOnMain(apkFile)
                    },
                    onFailure = { e ->
                        AppDiagnosticLogger.error("IconPack", "移除已生效图标重构失败 count=${packages.size}", e)
                        postSnack(e.message ?: "移除失败")
                    },
                )
            }
        }
    }

    fun resetInstalledPackToInitialState() {
        viewModelScope.launch(Dispatchers.IO) {
            val appCtx = getApplication<Application>()
            CompanionIconPackBuilder.clearPackStage(appCtx, mode = null)
            val wasInstalled = CompanionIconPackBuilder.isCompanionPackInstalled(appCtx)
            val packStatus = CompanionIconPackBuilder.queryInstalledPackStatus(appCtx)
            val nextStaged = CompanionIconPackBuilder.scanPackStage(appCtx)
            val nextPending = CompanionIconPackBuilder.scanPendingPackStage(appCtx, packStatus)
            prefs.edit()
                .putString("pack_style", IconPackStyle.DARK.name)
                .putString("pack_corner_preset", IconPackCornerPreset.ROUNDED_RECT.name)
                .apply()
            _state.update {
                it.copy(
                    installedPackStatus = packStatus,
                    packStagedByMode = nextStaged,
                    packPendingByMode = nextPending,
                    packStyle = IconPackStyle.DARK,
                    packCornerPreset = IconPackCornerPreset.ROUNDED_RECT,
                )
            }
            if (wasInstalled) {
                AppDiagnosticLogger.info("IconPack", "已清空图标包暂存，拉起卸载伴生图标包恢复初始状态")
                mainHandler.post {
                    runCatching { CompanionIconPackBuilder.launchUninstallCompanionPack(appCtx) }
                        .onFailure { e ->
                            AppDiagnosticLogger.error("IconPack", "拉起卸载伴生图标包失败", e)
                            postSnack("已清空暂存，请手动卸载伴生图标包")
                        }
                }
            } else {
                AppDiagnosticLogger.info("IconPack", "已清空图标包暂存并恢复初始设置")
                postSnack("已清空图标包数据并恢复初始状态")
            }
        }
    }

    fun removeSinglePackApp(pkg: String, label: String, mode: IconTargetMode) {
        viewModelScope.launch(Dispatchers.IO) {
            val appCtx = getApplication<Application>()
            CompanionIconPackBuilder.removePackStagedPackages(appCtx, listOf(pkg), mode)
            val nextPackStaged = CompanionIconPackBuilder.scanPackStage(appCtx)
            val nextPackPending = CompanionIconPackBuilder.scanPendingPackStage(appCtx, _state.value.installedPackStatus)
            _state.update { s ->
                s.copy(
                    packStagedByMode = nextPackStaged,
                    packPendingByMode = nextPackPending,
                    localSelectedStaged = s.localSelectedStaged.intersect(nextPackStaged.forMode(mode)),
                )
            }
            postSnack("已从${mode.shortTitle}图标包移出「$label」")
        }
    }

    fun removeSelectedPackApps(mode: IconTargetMode) {
        val sel = _state.value.localSelectedStaged
        if (sel.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val appCtx = getApplication<Application>()
            CompanionIconPackBuilder.removePackStagedPackages(appCtx, sel, mode)
            val nextPackStaged = CompanionIconPackBuilder.scanPackStage(appCtx)
            val nextPackPending = CompanionIconPackBuilder.scanPendingPackStage(appCtx, _state.value.installedPackStatus)
            exitLocalMultiSelect()
            _state.update {
                it.copy(
                    packStagedByMode = nextPackStaged,
                    packPendingByMode = nextPackPending,
                )
            }
            postSnack("已从${mode.shortTitle}图标包移出 ${sel.size} 项应用")
        }
    }

    fun clearPackApps(mode: IconTargetMode? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            val appCtx = getApplication<Application>()
            val installedStatus = _state.value.installedPackStatus
            val installedForMode = if (mode != null) {
                installedStatus.adaptedPackagesFor(mode)
            } else {
                installedStatus.packages
            }
            if (installedForMode.isNotEmpty()) {
                CompanionIconPackBuilder.discardPendingPackChanges(appCtx, installedStatus, mode)
            } else {
                CompanionIconPackBuilder.clearPackStage(appCtx, mode)
            }
            val nextPackStaged = CompanionIconPackBuilder.scanPackStage(appCtx)
            val nextPackPending = CompanionIconPackBuilder.scanPendingPackStage(appCtx, installedStatus)
            exitLocalMultiSelect()
            _state.update {
                it.copy(
                    packStagedByMode = nextPackStaged,
                    packPendingByMode = nextPackPending,
                )
            }
            postSnack(if (mode != null) "已移除${mode.shortTitle}未安装暂存项" else "已清空未安装暂存项")
        }
    }

    /**
     * Exports all staged icons (or selected staged icons when [onlySelected] is true) into a
     * ZIP module in Download/, while preserving the staged list for future incremental updates.
     */
    fun exportStagedModule(onlySelected: Boolean = false) {
        viewModelScope.launch(Dispatchers.Default) {
            val snap = _state.value
            val officialSysPkgs = snap.apps.asSequence().filter { it.isOfficialSystemApp }.mapTo(HashSet()) { it.packageName }
            val rawTargets = if (onlySelected) snap.localSelectedStaged else snap.stagedByMode.allPackages
            val targetPkgs = rawTargets - officialSysPkgs
            if (targetPkgs.isEmpty()) {
                postSnack("待打包列表为空，请先将应用加入模块")
                return@launch
            }
            _state.update { it.copy(busyMessage = "正在打包 ${targetPkgs.size} 项图标模块…") }
            val res = try {
                withContext(Dispatchers.IO) {
                    RootDeployer.exportStagedModuleZip(
                        context = getApplication(),
                        packages = targetPkgs,
                    )
                }
            } finally {
                _state.update { it.copy(busyMessage = null) }
            }
            if (onlySelected) exitLocalMultiSelect()
            res.fold(
                onSuccess = { path ->
                    AppDiagnosticLogger.info("ModuleExport", "导出待打包模块成功 count=${targetPkgs.size}")
                    postSnack("已打包导出 ${targetPkgs.size} 项图标模块至 $path")
                },
                onFailure = { e ->
                    AppDiagnosticLogger.error("ModuleExport", "导出待打包模块失败 count=${targetPkgs.size}", e)
                    postSnack("导出失败：${e.message}")
                },
            )
        }
    }

    fun exportIconModule() {
        val snap = _state.value
        val officialSysPkgs = snap.apps.asSequence().filter { it.isOfficialSystemApp }.mapTo(HashSet()) { it.packageName }
        if ((snap.stagedByMode.allPackages - officialSysPkgs).isNotEmpty()) {
            exportStagedModule(onlySelected = false)
            return
        }
        viewModelScope.launch(Dispatchers.Default) {
            val targetPkgs = snap.managedByMode.allPackages - officialSysPkgs
            if (targetPkgs.isEmpty()) {
                postSnack("暂无待打包或已生成的图标可导出")
                return@launch
            }
            _state.update { it.copy(busyMessage = "正在打包图标模块…") }
            val res = try {
                withContext(Dispatchers.IO) {
                    RootDeployer.exportIconModuleZip(
                        context = getApplication(),
                        generatedUxDir = generatedRoot,
                        packages = targetPkgs,
                    )
                }
            } finally {
                _state.update { it.copy(busyMessage = null) }
            }
            res.fold(
                onSuccess = { path ->
                    AppDiagnosticLogger.info("ModuleExport", "导出已生成图标模块成功 count=${targetPkgs.size}")
                    postSnack("图标模块已导出至 $path")
                },
                onFailure = { e ->
                    AppDiagnosticLogger.error("ModuleExport", "导出已生成图标模块失败 count=${targetPkgs.size}", e)
                    postSnack("导出失败：${e.message}")
                },
            )
        }
    }

    fun restoreByMode(mode: IconTargetMode?) {
        val snap = _state.value
        val targets = if (mode == null) snap.uxRestorableAll else snap.uxRestorableFor(mode)
        if (targets.isEmpty()) return
        val label = mode?.title ?: "全部图标"
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(busyMessage = "正在还原$label…") }
            val res = try {
                RootDeployer.restoreToOfficialDefaults(getApplication(), mode = mode, refreshLauncher = true)
            } finally {
                _state.update { it.copy(busyMessage = null) }
            }
            res.fold(
                onSuccess = { cnt ->
                    AppDiagnosticLogger.info("RootRestore", "还原默认图标成功 target=$label, count=$cnt")
                    postSnack("已还原 $cnt 项$label")
                    refreshAppList()
                },
                onFailure = { e ->
                    AppDiagnosticLogger.error("RootRestore", "还原默认图标失败 target=$label", e)
                    postSnack("还原失败：${e.message}")
                },
            )
        }
    }

    /**
     * Restores ONLY the currently selected packages in [mode] back to their default icons
     * without affecting any other style (`DARK` / `ART_PLUS` / `MONET`) or unselected packages.
     */
    fun restoreSelectedAppsForMode(mode: IconTargetMode) {
        if (batchJob?.isActive == true || _state.value.busyMessage != null) return
        val snap = _state.value
        val sel = snap.selectedForLocal(mode)
        if (sel.isEmpty()) return

        if (snap.workMode == WorkMode.NORMAL) {
            val installedInMode = snap.installedPackStatus.adaptedPackagesFor(mode)
            val stagedInMode = snap.packStagedByMode.forMode(mode)
            val targets = sel.filterTo(LinkedHashSet()) { it in installedInMode || it in stagedInMode }
            if (targets.isEmpty()) return
            exitLocalMultiSelect()

            if ((targets intersect installedInMode).isEmpty()) {
                viewModelScope.launch(Dispatchers.IO) {
                    val appCtx = getApplication<Application>()
                    CompanionIconPackBuilder.removePackStagedPackages(appCtx, targets, mode = mode)
                    val nextStaged = CompanionIconPackBuilder.scanPackStage(appCtx)
                    val nextPending = CompanionIconPackBuilder.scanPendingPackStage(appCtx, _state.value.installedPackStatus)
                    _state.update {
                        it.copy(
                            packStagedByMode = nextStaged,
                            packPendingByMode = nextPending,
                        )
                    }
                    postSnack("已恢复 ${targets.size} 项默认图标")
                }
            } else {
                runWithInstallPermission {
                    viewModelScope.launch(Dispatchers.Default) {
                        val appCtx = getApplication<Application>()
                        val corner = _state.value.packCornerPreset
                        val preferredStyle = _state.value.packStyle
                        _state.update { it.copy(busyMessage = "正在恢复 ${targets.size} 项默认图标并重新构建…") }
                        val res = try {
                            withContext(Dispatchers.IO) {
                                val apkRes = CompanionIconPackBuilder.removeInstalledPackagesAndRebuildApk(
                                    context = appCtx,
                                    packagesToRemove = targets,
                                    fallbackCornerPreset = corner,
                                    targetMode = mode,
                                    preferredPackStyle = preferredStyle,
                                )
                                val nextStaged = CompanionIconPackBuilder.scanPackStage(appCtx)
                                val nextPending = CompanionIconPackBuilder.scanPendingPackStage(appCtx, _state.value.installedPackStatus)
                                _state.update {
                                    it.copy(
                                        packStagedByMode = nextStaged,
                                        packPendingByMode = nextPending,
                                    )
                                }
                                apkRes
                            }
                        } finally {
                            _state.update { it.copy(busyMessage = null) }
                        }
                        res.fold(
                            onSuccess = { apkFile ->
                                AppDiagnosticLogger.info(
                                    "IconPack",
                                    "按风格恢复 ${targets.size} 项默认图标重构成功 mode=${mode.name}",
                                )
                                triggerPackInstallOnMain(apkFile)
                            },
                            onFailure = { e ->
                                AppDiagnosticLogger.error(
                                    "IconPack",
                                    "按风格恢复默认图标重构失败 mode=${mode.name}, count=${targets.size}",
                                    e,
                                )
                                postSnack(e.message ?: "恢复默认失败")
                            },
                        )
                    }
                }
            }
            return
        }

        val restorableInMode = snap.uxRestorableFor(mode) + snap.managedByMode.forMode(mode)
        val targets = sel.filterTo(LinkedHashSet()) { it in restorableInMode }
        if (targets.isEmpty()) return

        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(busyMessage = "正在恢复 ${targets.size} 项默认图标…") }
            val res = try {
                RootDeployer.restoreToOfficialDefaults(
                    context = getApplication(),
                    mode = mode,
                    refreshLauncher = true,
                    packages = targets,
                )
            } finally {
                _state.update { it.copy(busyMessage = null) }
            }
            exitLocalMultiSelect()
            res.fold(
                onSuccess = { cnt ->
                    AppDiagnosticLogger.info(
                        "RootRestore",
                        "批量恢复所选默认图标成功 mode=${mode.name}, selected=${targets.size}, affected=$cnt",
                    )
                    postSnack("已恢复 $cnt 项默认图标")
                    refreshAppList()
                },
                onFailure = { e ->
                    AppDiagnosticLogger.error(
                        "RootRestore",
                        "批量恢复所选默认图标失败 mode=${mode.name}, count=${targets.size}",
                        e,
                    )
                    postSnack("恢复默认失败：${e.message}")
                },
            )
        }
    }

    // -----------------------------------------------------------------------
    // Unified Dual-Mode Backup Generation & Cross-Mode Import (Normal <-> ROOT)
    // -----------------------------------------------------------------------

    fun createBackup() {
        val snap = _state.value
        val isNormal = snap.workMode == WorkMode.NORMAL
        viewModelScope.launch(Dispatchers.IO) {
            _state.update {
                it.copy(busyMessage = if (isNormal) "正在生成图标包备份…" else "正在备份图标文件夹…")
            }
            val appCtx = getApplication<Application>()
            val res = try {
                val r = if (isNormal) {
                    CompanionIconPackBuilder.backupNormalPackData(
                        context = appCtx,
                        packStyle = snap.packStyle,
                        cornerPreset = snap.packCornerPreset,
                    )
                } else {
                    RootDeployer.backupUxIconsFolder(appCtx)
                }
                val backups = RootDeployer.listFolderBackups(appCtx)
                _state.update { it.copy(folderBackups = backups) }
                r
            } finally {
                _state.update { it.copy(busyMessage = null) }
            }
            res.fold(
                onSuccess = { item ->
                    val targetDesc = if (isNormal) "图标包备份" else "系统图标备份"
                    AppDiagnosticLogger.info("Backup", "生成${targetDesc}成功 count=${item.appCount}")
                    postSnack("已生成$targetDesc（共 ${item.appCount} 款，同步保存至下载目录）")
                },
                onFailure = { e ->
                    AppDiagnosticLogger.error("Backup", "生成备份失败 isNormal=$isNormal", e)
                    postSnack(e.message ?: "备份失败")
                },
            )
        }
    }

    fun requestImportLocalBackup(item: FolderBackupItem) {
        val currentMode = _state.value.workMode
        if (item.sourceMode != currentMode) {
            _state.update { it.copy(pendingCrossModeBackupImport = PendingBackupImport.FromLocal(item)) }
        } else {
            executeLocalBackupImport(item.fileName)
        }
    }

    fun requestImportExternalBackupUri(uri: Uri) {
        val currentMode = _state.value.workMode
        viewModelScope.launch(Dispatchers.IO) {
            val appCtx = getApplication<Application>()
            val inspectRes = RootDeployer.inspectBackupUri(appCtx, uri)
            inspectRes.fold(
                onSuccess = { info ->
                    if (info.sourceMode != currentMode) {
                        _state.update {
                            it.copy(
                                pendingCrossModeBackupImport = PendingBackupImport.FromUri(
                                    uri = uri,
                                    sourceMode = info.sourceMode,
                                    appCount = info.appCount,
                                    displayTime = info.displayTime,
                                ),
                            )
                        }
                    } else {
                        executeUriBackupImport(uri)
                    }
                },
                onFailure = { e ->
                    AppDiagnosticLogger.error("Backup", "外部备份文件校验失败", e)
                    postSnack(e.message ?: "无法读取所选备份文件")
                },
            )
        }
    }

    fun dismissCrossModeBackupImport() {
        _state.update { it.copy(pendingCrossModeBackupImport = null) }
    }

    fun confirmCrossModeBackupImport() {
        val pending = _state.value.pendingCrossModeBackupImport ?: return
        _state.update { it.copy(pendingCrossModeBackupImport = null) }
        when (pending) {
            is PendingBackupImport.FromLocal -> executeLocalBackupImport(pending.item.fileName)
            is PendingBackupImport.FromUri -> executeUriBackupImport(pending.uri)
        }
    }

    private fun executeLocalBackupImport(fileName: String) {
        val isNormal = _state.value.workMode == WorkMode.NORMAL
        viewModelScope.launch(Dispatchers.IO) {
            val appCtx = getApplication<Application>()
            if (isNormal) {
                _state.update { it.copy(busyMessage = "正在导入备份至图标包…") }
                val res = try {
                    CompanionIconPackBuilder.importLocalBackupIntoPackStage(appCtx, fileName)
                } finally {
                    _state.update { it.copy(busyMessage = null) }
                }
                res.fold(
                    onSuccess = { summary ->
                        AppDiagnosticLogger.info("Backup", "导入本地备份至图标包成功 count=${summary.appCount}")
                        applyNormalPackImportSummaryAndInstall(summary)
                    },
                    onFailure = { e ->
                        AppDiagnosticLogger.error("Backup", "导入本地备份至图标包失败 file=$fileName", e)
                        postSnack("导入失败：${e.message}")
                    },
                )
            } else {
                _state.update { it.copy(busyMessage = "正在导入至系统图标目录…") }
                val res = try {
                    RootDeployer.restoreUxIconsFromLocalBackup(
                        context = appCtx,
                        fileName = fileName,
                    )
                } finally {
                    _state.update { it.copy(busyMessage = null) }
                }
                res.fold(
                    onSuccess = { cnt ->
                        AppDiagnosticLogger.info("Backup", "导入本地备份至系统目录成功 count=$cnt")
                        postSnack("已还原 $cnt 款图标至系统目录并刷新桌面")
                        refreshAppList()
                    },
                    onFailure = { e ->
                        AppDiagnosticLogger.error("Backup", "导入本地备份至系统目录失败 file=$fileName", e)
                        postSnack("还原失败：${e.message}")
                    },
                )
            }
        }
    }

    private fun executeUriBackupImport(uri: Uri) {
        val isNormal = _state.value.workMode == WorkMode.NORMAL
        viewModelScope.launch(Dispatchers.IO) {
            val appCtx = getApplication<Application>()
            if (isNormal) {
                _state.update { it.copy(busyMessage = "正在导入外部备份至图标包…") }
                val res = try {
                    CompanionIconPackBuilder.importUriBackupIntoPackStage(appCtx, uri)
                } finally {
                    _state.update { it.copy(busyMessage = null) }
                }
                res.fold(
                    onSuccess = { summary ->
                        AppDiagnosticLogger.info("Backup", "导入外部备份至图标包成功 count=${summary.appCount}")
                        applyNormalPackImportSummaryAndInstall(summary)
                    },
                    onFailure = { e ->
                        AppDiagnosticLogger.error("Backup", "导入外部备份至图标包失败", e)
                        postSnack("导入失败：${e.message}")
                    },
                )
            } else {
                _state.update { it.copy(busyMessage = "正在导入备份至系统图标目录…") }
                val res = try {
                    RootDeployer.restoreUxIconsFromUri(
                        context = appCtx,
                        uri = uri,
                    )
                } finally {
                    _state.update { it.copy(busyMessage = null) }
                }
                res.fold(
                    onSuccess = { cnt ->
                        AppDiagnosticLogger.info("Backup", "导入外部备份至系统目录成功 count=$cnt")
                        postSnack("已导入并写入 $cnt 款图标至系统目录")
                        refreshAppList()
                    },
                    onFailure = { e ->
                        AppDiagnosticLogger.error("Backup", "导入外部备份至系统目录失败", e)
                        postSnack("导入还原失败：${e.message}")
                    },
                )
            }
        }
    }

    private suspend fun applyNormalPackImportSummaryAndInstall(
        summary: io.github.zopulus.cosicons.core.NormalPackImportSummary,
    ) {
        val appCtx = getApplication<Application>()
        val nextPackStaged = CompanionIconPackBuilder.scanPackStage(appCtx)
        val nextPackPending = CompanionIconPackBuilder.scanPendingPackStage(appCtx, _state.value.installedPackStatus)
        val effectiveStyle = summary.resolveEffectivePackStyle(_state.value.packStyle)
        val effectiveCorner = summary.restoredCornerPreset ?: _state.value.packCornerPreset
        prefs.edit()
            .putString("pack_style", effectiveStyle.name)
            .putString("pack_corner_preset", effectiveCorner.name)
            .apply()
        _state.update {
            it.copy(
                packStagedByMode = nextPackStaged,
                packPendingByMode = nextPackPending,
                packStyle = effectiveStyle,
                packCornerPreset = effectiveCorner,
            )
        }
        postSnack("已导入 ${summary.appCount} 款图标至图标包")
        if (testSkipPackBuildOnImport) return
        mainHandler.post {
            runWithInstallPermission {
                viewModelScope.launch(Dispatchers.Default) {
                    buildAndInstallPackInternal(effectiveStyle)
                }
            }
        }
    }

    fun deleteLocalFolderBackup(fileName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val appCtx = getApplication<Application>()
            RootDeployer.deleteFolderBackup(appCtx, fileName)
            val backups = RootDeployer.listFolderBackups(appCtx)
            _state.update { it.copy(folderBackups = backups) }
            postSnack("已删除本地备份记录")
        }
    }

    // -----------------------------------------------------------------------
    // Instant Auto-Saved Settings
    // -----------------------------------------------------------------------

    fun updateModeSafeRatio(mode: IconTargetMode, ratio: Float) {
        val clamped = ratio.coerceIn(0.50f, 1.10f)
        val key = when (mode) {
            IconTargetMode.DARK -> "dark_safe_ratio"
            IconTargetMode.ART_PLUS -> "art_safe_ratio"
            IconTargetMode.MONET -> "monet_safe_ratio"
        }
        prefs.edit().putFloat(key, clamped).apply()
        _state.update { st ->
            val nextCfg = when (mode) {
                IconTargetMode.DARK -> st.styleConfig.copy(darkSafeRatio = clamped)
                IconTargetMode.ART_PLUS -> st.styleConfig.copy(artSafeRatio = clamped)
                IconTargetMode.MONET -> st.styleConfig.copy(monetSafeRatio = clamped)
            }
            st.copy(styleConfig = nextCfg)
        }
    }

    fun resetAllSafeRatios() {
        prefs.edit()
            .putFloat("dark_safe_ratio", 0.72f)
            .putFloat("art_safe_ratio", 0.72f)
            .putFloat("monet_safe_ratio", 0.72f)
            .apply()
        _state.update { st ->
            st.copy(
                styleConfig = st.styleConfig.copy(
                    darkSafeRatio = 0.72f,
                    artSafeRatio = 0.72f,
                    monetSafeRatio = 0.72f,
                ),
            )
        }
        postSnack("已恢复默认图标主体比例")
    }

    fun updateBrandTintWhite(enabled: Boolean) {
        prefs.edit().putBoolean("brand_tint_white", enabled).apply()
        _state.update { st ->
            st.copy(styleConfig = st.styleConfig.copy(tintPureWhiteForegroundWithBrand = enabled))
        }
    }

    // -----------------------------------------------------------------------
    // Categorized Cloud AI Providers, Models, Reasoning Effort & 3-Style Prompts
    // -----------------------------------------------------------------------

    fun saveAiProvider(
        existingId: String?,
        name: String,
        baseUrl: String,
        apiKey: String,
        suggestedModels: List<String> = emptyList(),
    ) {
        ensureAiStateHydrated()
        val trimmedUrl = baseUrl.trim()
        if (trimmedUrl.isEmpty()) {
            postSnack("请填写供应商基础 URL")
            return
        }
        val trimmedKey = apiKey.trim()
        val resolvedName = name.trim().ifEmpty { inferProviderNameFromUrl(trimmedUrl) }
        val snap = _state.value
        val curList = snap.aiProviders

        val updatedList: List<AiProviderEntry>
        val targetId: String
        var targetModel = snap.cloudAiConfig.modelName

        if (existingId != null && curList.any { it.id == existingId }) {
            targetId = existingId
            updatedList = curList.map { p ->
                if (p.id == existingId) {
                    val mergedModels = (p.models + suggestedModels).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                    if (snap.activeAiProviderId == existingId && targetModel.isBlank()) {
                        targetModel = mergedModels.firstOrNull().orEmpty()
                    }
                    p.copy(name = resolvedName, baseUrl = trimmedUrl, apiKey = trimmedKey, models = mergedModels)
                } else {
                    p
                }
            }
        } else {
            targetId = "prov_${UUID.randomUUID().toString().take(8)}"
            val cleanModels = suggestedModels.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            val entry = AiProviderEntry(
                id = targetId,
                name = resolvedName,
                baseUrl = trimmedUrl,
                apiKey = trimmedKey,
                models = cleanModels,
            )
            updatedList = curList + entry
            if (snap.activeAiProviderId.isBlank() || snap.cloudAiConfig.apiKey.isBlank()) {
                targetModel = cleanModels.firstOrNull().orEmpty()
            }
        }

        val nextActiveId = if (snap.activeAiProviderId.isBlank() || snap.cloudAiConfig.apiKey.isBlank() || existingId == snap.activeAiProviderId) {
            targetId
        } else {
            snap.activeAiProviderId
        }
        persistAiProvidersAndSyncState(
            providers = updatedList,
            preferredActiveProviderId = nextActiveId,
            preferredModelName = targetModel,
            effort = snap.cloudAiConfig.reasoningEffort,
        )
        postSnack("已保存供应商「$resolvedName」")
    }

    fun deleteAiProvider(providerId: String) {
        ensureAiStateHydrated()
        val snap = _state.value
        val removed = snap.aiProviders.firstOrNull { it.id == providerId } ?: return
        val remaining = snap.aiProviders.filterNot { it.id == providerId }
        val nextActiveId = if (snap.activeAiProviderId == providerId) {
            remaining.firstOrNull()?.id.orEmpty()
        } else {
            snap.activeAiProviderId
        }
        val nextModel = if (snap.activeAiProviderId == providerId) {
            remaining.firstOrNull()?.models?.firstOrNull().orEmpty()
        } else {
            snap.cloudAiConfig.modelName
        }
        persistAiProvidersAndSyncState(
            providers = remaining,
            preferredActiveProviderId = nextActiveId,
            preferredModelName = nextModel,
            effort = snap.cloudAiConfig.reasoningEffort,
        )
        postSnack("已删除供应商「${removed.name}」")
    }

    fun selectActiveAiProvider(providerId: String) {
        ensureAiStateHydrated()
        val snap = _state.value
        val targetProv = snap.aiProviders.firstOrNull { it.id == providerId } ?: return
        val preferredModel = targetProv.selectedModel.takeIf {
            it.isNotBlank() && (targetProv.models.isEmpty() || targetProv.models.contains(it))
        } ?: targetProv.models.firstOrNull().orEmpty()
        persistAiProvidersAndSyncState(
            providers = snap.aiProviders,
            preferredActiveProviderId = providerId,
            preferredModelName = preferredModel,
            effort = snap.cloudAiConfig.reasoningEffort,
        )
    }

    fun selectActiveAiModel(providerId: String, modelName: String) {
        ensureAiStateHydrated()
        val snap = _state.value
        val trimmedModel = modelName.trim()
        if (trimmedModel.isEmpty()) return
        val updatedProviders = snap.aiProviders.map { p ->
            if (p.id == providerId) {
                val nextModels = if (p.models.contains(trimmedModel)) p.models else p.models + trimmedModel
                p.copy(models = nextModels, selectedModel = trimmedModel)
            } else {
                p
            }
        }
        persistAiProvidersAndSyncState(
            providers = updatedProviders,
            preferredActiveProviderId = providerId,
            preferredModelName = trimmedModel,
            effort = snap.cloudAiConfig.reasoningEffort,
        )
        postSnack("已切换模型：$trimmedModel")
    }

    fun addModelToProvider(providerId: String, modelName: String, selectAsActive: Boolean = true) {
        ensureAiStateHydrated()
        val trimmed = modelName.trim()
        if (trimmed.isEmpty()) {
            postSnack("请输入模型 ID")
            return
        }
        val snap = _state.value
        val updated = snap.aiProviders.map { p ->
            if (p.id == providerId) {
                p.copy(models = (p.models + trimmed).distinct())
            } else {
                p
            }
        }
        val nextActiveId = if (selectAsActive || snap.activeAiProviderId.isBlank()) providerId else snap.activeAiProviderId
        val nextModel = if (selectAsActive || snap.cloudAiConfig.modelName.isBlank()) trimmed else snap.cloudAiConfig.modelName
        persistAiProvidersAndSyncState(
            providers = updated,
            preferredActiveProviderId = nextActiveId,
            preferredModelName = nextModel,
            effort = snap.cloudAiConfig.reasoningEffort,
        )
        postSnack("已添加模型：$trimmed")
    }

    fun removeModelFromProvider(providerId: String, modelName: String) {
        ensureAiStateHydrated()
        val snap = _state.value
        val updated = snap.aiProviders.map { p ->
            if (p.id == providerId) {
                p.copy(models = p.models.filterNot { it == modelName })
            } else {
                p
            }
        }
        val wasActive = snap.activeAiProviderId == providerId && snap.cloudAiConfig.modelName == modelName
        val nextModel = if (wasActive) {
            updated.firstOrNull { it.id == providerId }?.models?.firstOrNull().orEmpty()
        } else {
            snap.cloudAiConfig.modelName
        }
        persistAiProvidersAndSyncState(
            providers = updated,
            preferredActiveProviderId = snap.activeAiProviderId,
            preferredModelName = nextModel,
            effort = snap.cloudAiConfig.reasoningEffort,
        )
    }

    fun updateAiReasoningEffort(effort: AiReasoningEffort) {
        ensureAiStateHydrated()
        val snap = _state.value
        persistAiProvidersAndSyncState(
            providers = snap.aiProviders,
            preferredActiveProviderId = snap.activeAiProviderId,
            preferredModelName = snap.cloudAiConfig.modelName,
            effort = effort,
        )
    }

    fun openModelPickerForProvider(providerId: String) {
        ensureAiStateHydrated()
        val prov = _state.value.aiProviders.firstOrNull { it.id == providerId } ?: return
        _state.update {
            it.copy(
                fetchedAiModels = prov.models,
                modelPickerProviderId = providerId,
                showModelPickerSheet = true,
            )
        }
    }

    fun dismissModelPickerSheet() {
        _state.update { it.copy(showModelPickerSheet = false, modelPickerProviderId = "") }
    }

    fun fetchModelsForProvider(providerId: String, openPickerWhenLarge: Boolean = false) {
        ensureAiStateHydrated()
        val prov = _state.value.aiProviders.firstOrNull { it.id == providerId } ?: return
        val probeCfg = CloudAiConfig(
            baseUrl = prov.baseUrl,
            apiKey = prov.apiKey,
            modelName = prov.models.firstOrNull().orEmpty(),
        )
        viewModelScope.launch {
            _state.update { it.copy(busyMessage = "正在获取「${prov.name}」模型列表…") }
            val res = runCatching { CloudAiRedrawEngine.fetchAvailableModels(probeCfg) }
            res.fold(
                onSuccess = { models ->
                    val snap = _state.value
                    val updatedProviders = snap.aiProviders.map { p ->
                        if (p.id == providerId) p.copy(models = models) else p
                    }
                    val nextActiveId = snap.activeAiProviderId.ifBlank { providerId }
                    val nextModel = if (nextActiveId == providerId && snap.cloudAiConfig.modelName.isBlank()) {
                        models.firstOrNull().orEmpty()
                    } else {
                        snap.cloudAiConfig.modelName
                    }
                    persistAiProvidersAndSyncState(
                        providers = updatedProviders,
                        preferredActiveProviderId = nextActiveId,
                        preferredModelName = nextModel,
                        effort = snap.cloudAiConfig.reasoningEffort,
                    )
                    _state.update {
                        it.copy(
                            busyMessage = null,
                            fetchedAiModels = models,
                            modelPickerProviderId = if (openPickerWhenLarge && models.size > 8) providerId else "",
                            showModelPickerSheet = openPickerWhenLarge && models.size > 8,
                        )
                    }
                    postSnack("已为「${prov.name}」同步 ${models.size} 个模型")
                },
                onFailure = { e ->
                    AppDiagnosticLogger.warn("AIProvider", "获取模型列表失败 provider=${prov.name}: ${e.message}", e)
                    _state.update { it.copy(busyMessage = null) }
                    postSnack(e.message ?: "获取模型列表失败")
                },
            )
        }
    }

    fun fetchModelsForDraftProvider(
        baseUrl: String,
        apiKey: String,
        onLoaded: (List<String>) -> Unit,
    ) {
        val probeCfg = CloudAiConfig(baseUrl = baseUrl.trim(), apiKey = apiKey.trim(), modelName = "")
        AppDiagnosticLogger.registerSecrets(listOf(probeCfg.apiKey))
        viewModelScope.launch {
            _state.update { it.copy(busyMessage = "正在获取模型列表…") }
            val res = runCatching { CloudAiRedrawEngine.fetchAvailableModels(probeCfg) }
            _state.update { it.copy(busyMessage = null) }
            res.fold(
                onSuccess = { models ->
                    onLoaded(models)
                    postSnack("已获取 ${models.size} 个模型，点击保存即可生效")
                },
                onFailure = { e ->
                    AppDiagnosticLogger.warn("AIProvider", "草稿供应商获取模型列表失败 url=${probeCfg.baseUrl}: ${e.message}", e)
                    postSnack(e.message ?: "获取模型列表失败")
                },
            )
        }
    }

    fun testProviderConnection(
        baseUrl: String,
        apiKey: String,
        preferredModel: String,
    ) {
        val cleanUrl = baseUrl.trim()
        val cleanKey = apiKey.trim()
        AppDiagnosticLogger.registerSecrets(listOf(cleanKey))
        viewModelScope.launch {
            _state.update { it.copy(busyMessage = "正在测试接口连接…") }
            val res = runCatching {
                val testModel = preferredModel.trim().ifEmpty {
                    runCatching {
                        CloudAiRedrawEngine.fetchAvailableModels(
                            CloudAiConfig(baseUrl = cleanUrl, apiKey = cleanKey, modelName = ""),
                        ).firstOrNull().orEmpty()
                    }.getOrDefault("")
                }
                if (testModel.isNotEmpty()) {
                    CloudAiRedrawEngine.testConnection(
                        CloudAiConfig(baseUrl = cleanUrl, apiKey = cleanKey, modelName = testModel),
                    )
                } else {
                    val models = CloudAiRedrawEngine.fetchAvailableModels(
                        CloudAiConfig(baseUrl = cleanUrl, apiKey = cleanKey, modelName = ""),
                    )
                    "连接可用（检索到 ${models.size} 个模型）"
                }
            }
            _state.update { it.copy(busyMessage = null) }
            res.fold(
                onSuccess = { summary -> postSnack(summary) },
                onFailure = { e ->
                    AppDiagnosticLogger.warn("AIProvider", "测试接口连接失败 url=$cleanUrl: ${e.message}", e)
                    postSnack("连接失败：${e.message}")
                },
            )
        }
    }

    fun openPromptEntryEditor(entryId: String?, scope: PromptScope) {
        _state.update {
            it.copy(editingPromptTarget = EditingPromptTarget(entryId = entryId, scope = scope))
        }
    }

    fun savePromptEntry(
        existingId: String?,
        scope: PromptScope,
        title: String,
        content: String,
        alwaysActive: Boolean,
        showAsQuickChip: Boolean,
    ) {
        val cleanTitle = title.trim().ifEmpty { "自定义提示词" }
        val cleanContent = content.trim()
        if (cleanContent.isEmpty()) {
            postSnack("提示词内容不能为空")
            return
        }
        val appCtx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val existing = existingId?.let { id -> _state.value.promptEntries.firstOrNull { it.id == id } }
            val entry = CloudPromptEntry(
                id = existing?.id ?: "custom_${scope.name.lowercase()}_${System.currentTimeMillis()}",
                scope = existing?.scope ?: scope,
                title = cleanTitle,
                content = cleanContent,
                isBuiltIn = existing?.isBuiltIn ?: false,
                alwaysActive = alwaysActive,
                showAsQuickChip = showAsQuickChip,
            )
            val updated = CloudAiRedrawEngine.upsertPromptEntry(appCtx, entry)
            val customized = CloudAiRedrawEngine.hasAnyPromptCustomization(updated)
            _state.update {
                it.copy(
                    promptEntries = updated,
                    hasCustomizedPrompts = customized,
                )
            }
            postSnack("已保存「$cleanTitle」")
        }
    }

    fun deleteCustomPromptEntry(entryId: String) {
        val appCtx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val updated = CloudAiRedrawEngine.deleteCustomPromptEntry(appCtx, entryId)
            val customized = CloudAiRedrawEngine.hasAnyPromptCustomization(updated)
            _state.update {
                it.copy(
                    promptEntries = updated,
                    hasCustomizedPrompts = customized,
                )
            }
            postSnack("已删除自定义提示词")
        }
    }

    fun resetBuiltInPromptEntry(entryId: String) {
        val appCtx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val updated = CloudAiRedrawEngine.resetBuiltInPromptEntry(appCtx, entryId)
            val customized = CloudAiRedrawEngine.hasAnyPromptCustomization(updated)
            _state.update {
                it.copy(
                    promptEntries = updated,
                    hasCustomizedPrompts = customized,
                )
            }
            postSnack("已恢复默认提示词")
        }
    }

    fun resetAllStylePrompts() {
        val appCtx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val defaults = CloudAiRedrawEngine.resetAllStylePrompts(appCtx)
            _state.update {
                it.copy(
                    promptEntries = defaults,
                    hasCustomizedPrompts = false,
                )
            }
            postSnack("已将全部提示词恢复默认")
        }
    }

    fun updateAutoCheckUpdate(enabled: Boolean) {
        prefs.edit().putBoolean("auto_check_update", enabled).apply()
        _state.update { it.copy(autoCheckUpdate = enabled) }
    }

    fun dismissUpdateDialog() {
        _state.update { it.copy(availableUpdate = null) }
    }

    fun checkForAppUpdate(manual: Boolean) {
        if (updateCheckJob?.isActive == true) return
        updateCheckJob = viewModelScope.launch {
            if (manual) {
                _state.update { it.copy(isCheckingUpdate = true) }
            }
            val result = AppUpdateChecker.checkLatestRelease(AppUpdateChecker.APP_VERSION_DISPLAY)
            _state.update { it.copy(isCheckingUpdate = false) }
            when (result) {
                is UpdateCheckResult.UpdateAvailable -> {
                    _state.update { it.copy(availableUpdate = result.info) }
                }
                UpdateCheckResult.UpToDate -> {
                    if (manual) postSnack("当前已是最新版本")
                }
                UpdateCheckResult.NoReleaseYet -> {
                    if (manual) postSnack("暂未检测到已发布的正式版本")
                }
                is UpdateCheckResult.Failed -> {
                    if (manual) {
                        AppDiagnosticLogger.warn("UpdateCheck", "手动检查更新失败: ${result.message}")
                        postSnack("检查更新失败：${result.message}")
                    }
                }
            }
        }
    }

    override fun onCleared() {
        runCatching { getApplication<Application>().unregisterReceiver(companionPackPackageReceiver) }
        activeSystemToast?.cancel()
        activeSystemToast = null
        previewLoadJob?.cancel()
        cloudPreviewLoadJob?.cancel()
        batchJob?.cancel()
        localAiDownloadJob?.cancel()
        updateCheckJob?.cancel()
        for (job in runningCloudChatJobs.values) {
            job.cancel()
        }
        runningCloudChatJobs.clear()
        AiRedrawKeepAliveService.syncActiveCount(getApplication(), 0)
        iconCache.evictAll()

        studioParamTicks.value = null
        cancelCloudRatioJobsForPackage(null)
        _state.update { it.copy(studioSession = null, cloudChatSession = null, inFlightChatSessions = emptyMap()) }
        synchronized(warmChatSessions) { warmChatSessions.clear() }
        segmenter.close()
        LocalAiRedrawEngine.releaseRuntime()
        super.onCleared()
    }

    companion object {
        fun isAppAdaptedInUx(
            app: AppIconEntry,
            mode: IconTargetMode,
            managed: ManagedByMode,
            hasRoot: Boolean = false,
        ): Boolean = if (hasRoot) {
            app.hasUxFor(mode)
        } else {
            val modeSet = managed.forMode(mode)
            app.hasUxFor(mode) ||
                modeSet.contains(app.packageName) ||
                (app.packageName == PureIconScanner.PKG_PHONE_MANAGER_SHELL &&
                    modeSet.contains(PureIconScanner.PKG_PHONE_MANAGER_TARGET))
        }

        fun isAppAdaptedInPack(
            app: AppIconEntry,
            mode: IconTargetMode,
            packStatus: InstalledPackStatus,
        ): Boolean = packStatus.adaptedPackagesFor(mode).contains(app.packageName)

        fun isAppNativelyAdapted(app: AppIconEntry, mode: IconTargetMode): Boolean = when (mode) {
            IconTargetMode.DARK -> app.hasBuiltInDark
            IconTargetMode.MONET -> app.hasNativeMonochrome
            IconTargetMode.ART_PLUS -> false
        }

        fun filterAppsForWorkMode(
            apps: List<AppIconEntry>,
            workMode: WorkMode,
        ): List<AppIconEntry> =
            if (workMode == WorkMode.ROOT) apps.filterNot { it.isOfficialSystemApp } else apps

        fun filterLocalApps(
            apps: List<AppIconEntry>,
            workMode: WorkMode,
            managed: ManagedByMode,
            staged: StagedByMode,
            packStaged: StagedByMode,
            packStatus: InstalledPackStatus,
            targetMode: IconTargetMode,
            adaptedTab: AdaptedFilterTab,
            query: String,
            hasRoot: Boolean = false,
        ): List<AppIconEntry> {
            val baseApps = filterAppsForWorkMode(apps, workMode)
            val q = query.trim()
            if (adaptedTab == AdaptedFilterTab.STAGED) {
                val stagedSet = if (workMode == WorkMode.NORMAL) {
                    packStaged.forMode(targetMode)
                } else {
                    staged.allPackages
                }
                return baseApps.filter { app ->
                    stagedSet.contains(app.packageName) && (
                        q.isEmpty() ||
                            app.label.contains(q, ignoreCase = true) ||
                            app.packageName.contains(q, ignoreCase = true)
                        )
                }
            }
            return baseApps.filter { app ->
                val isAdaptedForMode = if (workMode == WorkMode.NORMAL) {
                    // When a third-party icon pack is active on ColorOS Launcher, native `uxicons` /
                    // APK `<monochrome>` / `-night` icons do NOT take effect unless included in the pack.
                    isAppAdaptedInPack(app, targetMode, packStatus)
                } else {
                    isAppAdaptedInUx(app, targetMode, managed, hasRoot) ||
                        isAppNativelyAdapted(app, targetMode)
                }
                val matchTab = when (adaptedTab) {
                    AdaptedFilterTab.UNADAPTED -> !isAdaptedForMode
                    AdaptedFilterTab.ADAPTED -> isAdaptedForMode
                    AdaptedFilterTab.STAGED -> false
                }
                matchTab && (
                    q.isEmpty() ||
                        app.label.contains(q, ignoreCase = true) ||
                        app.packageName.contains(q, ignoreCase = true)
                    )
            }
        }

        fun filterCloudApps(
            apps: List<AppIconEntry>,
            query: String,
            workMode: WorkMode = WorkMode.NORMAL,
        ): List<AppIconEntry> {
            val baseApps = filterAppsForWorkMode(apps, workMode)
            val q = query.trim()
            if (q.isEmpty()) return baseApps
            return baseApps.filter { app ->
                app.label.contains(q, ignoreCase = true) || app.packageName.contains(q, ignoreCase = true)
            }
        }
    }
}
