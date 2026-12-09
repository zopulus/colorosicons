package io.github.zopulus.cosicons

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import io.github.zopulus.cosicons.core.AiRedrawBackend
import io.github.zopulus.cosicons.core.AppDiagnosticLogger
import io.github.zopulus.cosicons.core.AppIconEntry
import io.github.zopulus.cosicons.core.CloudAiRedrawEngine
import io.github.zopulus.cosicons.core.CloudChatAttachment
import io.github.zopulus.cosicons.core.CloudMultiRatioSlots
import io.github.zopulus.cosicons.core.CustomTileSlot
import io.github.zopulus.cosicons.core.IconTargetMode
import io.github.zopulus.cosicons.core.SafeBitmaps
import io.github.zopulus.cosicons.core.StudioStyleConfig
import io.github.zopulus.cosicons.core.UnifiedIconComposer
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlin.math.abs

internal data class LoadedChatHistory(
    val session: CloudChatSession,
    val maxMsgId: Long,
)

internal object AiChatHistoryStore {

    private const val DIR_NAME = "ai_chat_history"
    private const val SESSION_FILE = "session.json"
    private const val MAX_SAVED_MESSAGES = 30
    private val SVG_BLOCK_STRIP_REGEX = Regex("""<svg\b[^>]*>[\s\S]*?</svg>""", RegexOption.IGNORE_CASE)
    private val ioLock = Any()

    @Volatile
    internal var testForceWriteFailure: Boolean = false

    private fun JSONObject.optSafeString(key: String, fallback: String = ""): String =
        if (isNull(key)) fallback else optString(key, fallback)

    private fun rootDir(context: Context): File =
        File(context.filesDir, DIR_NAME).apply { mkdirs() }

    private fun packageDir(context: Context, packageName: String): File =
        File(rootDir(context), packageName)

    fun hasSavedSessionOnDisk(context: Context, packageName: String): Boolean {
        synchronized(ioLock) {
            return File(packageDir(context, packageName), SESSION_FILE).isFile
        }
    }

    fun rebindSavedPayloadFiles(context: Context, session: CloudChatSession): CloudChatSession {
        val pkgDir = File(File(context.filesDir, DIR_NAME), session.app.packageName)
        if (!pkgDir.isDirectory) return session
        var changed = false
        val updatedMessages = session.messages.map { msg ->
            if (msg.attachments.isEmpty()) {
                msg
            } else {
                var msgChanged = false
                val nextAtts = msg.attachments.map { att ->
                    val savedPayload = File(pkgDir, "att_${att.id}_payload.bin")
                    if (savedPayload.isFile && savedPayload.length() > 0L &&
                        att.payloadFile?.absolutePath != savedPayload.absolutePath
                    ) {
                        msgChanged = true
                        changed = true
                        att.copy(payloadFile = savedPayload)
                    } else {
                        att
                    }
                }
                if (msgChanged) msg.copy(attachments = nextAtts) else msg
            }
        }
        return if (changed) session.copy(messages = updatedMessages) else session
    }

    fun scanPackagesWithHistory(context: Context): Set<String> {
        synchronized(ioLock) {
            val root = File(context.filesDir, DIR_NAME)
            if (!root.isDirectory) return emptySet()
            val dirs = root.listFiles() ?: return emptySet()
            val out = HashSet<String>(dirs.size)
            for (d in dirs) {
                if (d.isDirectory && File(d, SESSION_FILE).isFile) {
                    out.add(d.name)
                }
            }
            return out
        }
    }

    fun saveSession(context: Context, session: CloudChatSession): Boolean {
        val pkg = session.app.packageName
        if (session.messages.isEmpty() && session.slotDrafts.isEmpty() && session.slotErrors.isEmpty()) {
            clearPackageHistory(context, pkg)
            return false
        }

        synchronized(ioLock) {
            return runCatching {
                val pkgDir = packageDir(context, pkg).apply { mkdirs() }
                val recent = session.messages.takeLast(MAX_SAVED_MESSAGES)
                // A slot can still use a snapshot older than the visible conversation window.
                val activeIds = session.slotDrafts.values.mapNotNull { draft ->
                    session.messages.lastOrNull { it.snapshotDraft?.rawBitmap === draft.rawBitmap }?.id
                }.toSet()
                val keptMessages = session.messages.dropLast(recent.size).filter { it.id in activeIds } + recent
                val referencedFiles = HashSet<String>()
                for (pendingAtt in session.pendingAttachments) {
                    val pf = pendingAtt.payloadFile
                    if (pf != null && pf.parentFile?.absolutePath == pkgDir.absolutePath) {
                        referencedFiles.add(pf.name)
                    }
                }

                val messagesJson = JSONArray()
                for (msg in keptMessages) {
                    val mObj = JSONObject().apply {
                        put("id", msg.id)
                        put("isUser", msg.isUser)
                        put("mode", msg.mode.name)
                        put("backend", msg.backend.name)
                        put("text", msg.text)
                        put("rawModelOutput", msg.rawModelOutput)
                    }

                    if (msg.attachments.isNotEmpty()) {
                        val attArr = JSONArray()
                        for (att in msg.attachments) {
                            var thumbFileName = ""
                            val bmp = att.previewBitmap
                            if (bmp != null && !bmp.isRecycled) {
                                thumbFileName = "att_${att.id}.png"
                                val thumbFile = File(pkgDir, thumbFileName)
                                if (!thumbFile.isFile) {
                                    writeBitmapPng(bmp, thumbFile)
                                }
                                if (thumbFile.isFile) {
                                    referencedFiles.add(thumbFileName)
                                } else {
                                    thumbFileName = ""
                                }
                            }
                            var payloadFileName = ""
                            val candidateName = "att_${att.id}_payload.bin"
                            val payloadFile = File(pkgDir, candidateName)
                            val srcPayloadFile = att.payloadFile?.takeIf { it.isFile && it.length() > 0L }
                            if (!payloadFile.isFile || payloadFile.length() <= 0L) {
                                if (srcPayloadFile != null || att.base64Data.isNotEmpty()) {
                                    runCatching {
                                        if (srcPayloadFile != null) {
                                            if (srcPayloadFile.absolutePath != payloadFile.absolutePath) {
                                                copyFileAtomic(srcPayloadFile, payloadFile)
                                            }
                                        } else {
                                            val rawBytes = Base64.decode(att.base64Data, Base64.DEFAULT)
                                            if (rawBytes.isNotEmpty()) {
                                                writeBytesAtomic(rawBytes, payloadFile)
                                            }
                                        }
                                    }
                                }
                            }
                            if (payloadFile.isFile && payloadFile.length() > 0L) {
                                payloadFileName = candidateName
                                referencedFiles.add(candidateName)
                            }
                            attArr.put(
                                JSONObject().apply {
                                    put("id", att.id)
                                    put("name", att.name)
                                    put("mimeType", att.mimeType)
                                    put("isImage", att.isImage)
                                    if (thumbFileName.isNotEmpty()) put("thumbFile", thumbFileName)
                                    if (payloadFileName.isNotEmpty()) put("payloadFile", payloadFileName)
                                    att.textContent?.takeIf { it.isNotEmpty() }?.let { txt ->
                                        put("textContent", txt.take(32_000))
                                    }
                                },
                            )
                        }
                        mObj.put("attachments", attArr)
                    }

                    val snap = msg.snapshotDraft
                    if (snap != null && !snap.rawBitmap.isRecycled) {
                        val rawName = "snap_${msg.id}_raw.png"
                        val rawFile = File(pkgDir, rawName)
                        if (!rawFile.isFile) {
                            writeBitmapPng(snap.rawBitmap, rawFile)
                        }
                        if (rawFile.isFile) {
                            referencedFiles.add(rawName)
                            fun saveOptionalSlotPng(bmp: Bitmap?, suffix: String): String {
                                if (bmp == null || bmp.isRecycled) return ""
                                val fn = "snap_${msg.id}_$suffix.png"
                                val f = File(pkgDir, fn)
                                if (!f.isFile) writeBitmapPng(bmp, f)
                                return if (f.isFile) {
                                    referencedFiles.add(fn)
                                    fn
                                } else {
                                    ""
                                }
                            }
                            val artBgName = saveOptionalSlotPng(snap.artBgBitmap, "artbg")
                            val slots = snap.multiRatioSlots
                            val fg2x1Name = saveOptionalSlotPng(slots?.fg2x1, "fg2x1")
                            val bg2x1Name = saveOptionalSlotPng(slots?.bg2x1, "bg2x1")
                            val fg1x2Name = saveOptionalSlotPng(slots?.fg1x2, "fg1x2")
                            val bg1x2Name = saveOptionalSlotPng(slots?.bg1x2, "bg1x2")
                            val fg2x2Name = saveOptionalSlotPng(slots?.fg2x2, "fg2x2")
                            val bg2x2Name = saveOptionalSlotPng(slots?.bg2x2, "bg2x2")
                            mObj.put(
                                "snapshot",
                                JSONObject().apply {
                                    put("rawFile", rawName)
                                    if (artBgName.isNotEmpty()) put("artBgFile", artBgName)
                                    if (fg2x1Name.isNotEmpty()) put("fg2x1File", fg2x1Name)
                                    if (bg2x1Name.isNotEmpty()) put("bg2x1File", bg2x1Name)
                                    if (fg1x2Name.isNotEmpty()) put("fg1x2File", fg1x2Name)
                                    if (bg1x2Name.isNotEmpty()) put("bg1x2File", bg1x2Name)
                                    if (fg2x2Name.isNotEmpty()) put("fg2x2File", fg2x2Name)
                                    if (bg2x2Name.isNotEmpty()) put("bg2x2File", bg2x2Name)
                                    put("transparentFg", snap.transparentForeground)
                                    put("safeRatio", snap.safeRatio.toDouble())
                                },
                            )
                        }
                    }

                    messagesJson.put(mObj)
                }

                val slotRatiosJson = JSONObject()
                for ((slot, ratio) in session.slotSafeRatios) {
                    slotRatiosJson.put(slot.storageKey, ratio.toDouble())
                }

                val slotDraftsJson = JSONObject()
                for ((slot, draft) in session.slotDrafts) {
                    val matchedMsg = keptMessages.lastOrNull { m ->
                        val s = m.snapshotDraft
                        m.backend == slot.backend && m.mode == slot.mode &&
                            s != null && (s === draft || s.rawBitmap === draft.rawBitmap)
                    } ?: keptMessages.lastOrNull { m ->
                        val s = m.snapshotDraft
                        s != null && (s === draft || s.rawBitmap === draft.rawBitmap)
                    }
                    if (matchedMsg != null) {
                        slotDraftsJson.put(
                            slot.storageKey,
                            JSONObject().apply {
                                put("msgId", matchedMsg.id)
                                put("safeRatio", draft.safeRatio.toDouble())
                            },
                        )
                    }
                }

                val slotErrorsJson = JSONObject()
                for ((slot, err) in session.slotErrors) {
                    if (err.isNotBlank()) {
                        slotErrorsJson.put(slot.storageKey, err.take(300))
                    }
                }

                val selectedSlotsJson = JSONObject()
                for ((slot, tiles) in session.selectedSlots) {
                    if (tiles.isNotEmpty()) {
                        val arr = JSONArray()
                        for (t in tiles) arr.put(t.name)
                        selectedSlotsJson.put(slot.storageKey, arr)
                    }
                }

                val rootJson = JSONObject().apply {
                    put("version", 2)
                    put("updatedAt", System.currentTimeMillis())
                    put("targetMode", session.targetMode.name)
                    put("slotSafeRatios", slotRatiosJson)
                    put("slotActiveDrafts", slotDraftsJson)
                    put("slotSelectedTiles", selectedSlotsJson)
                    put("slotErrors", slotErrorsJson)
                    put("messages", messagesJson)
                }

                val tmpFile = File(pkgDir, "$SESSION_FILE.tmp")
                val dstFile = File(pkgDir, SESSION_FILE)
                try {
                    if (testForceWriteFailure) {
                        throw java.io.IOException("Simulated disk write failure")
                    }
                    tmpFile.writeText(rootJson.toString(), Charsets.UTF_8)
                    moveReplaceAtomic(tmpFile, dstFile)
                } finally {
                    tmpFile.delete()
                }

                pkgDir.listFiles()?.forEach { f ->
                    if (f.isFile &&
                        (f.name.endsWith(".png") || f.name.endsWith(".bin") || f.name.endsWith(".tmp")) &&
                        !referencedFiles.contains(f.name)
                    ) {
                        f.delete()
                    }
                }
                true
            }.onFailure { e ->
                AppDiagnosticLogger.warn("ChatHistory", "保存 AI 会话历史失败: $pkg", e)
            }.getOrDefault(false)
        }
    }

    fun loadSession(
        context: Context,
        app: AppIconEntry,
        originalPreview: Bitmap?,
        composer: UnifiedIconComposer,
        baseStyleConfig: StudioStyleConfig,
        includeLargeTiles: Boolean = true,
    ): LoadedChatHistory? = synchronized(ioLock) {
        val pkgDir = packageDir(context, app.packageName)
        val jsonFile = File(pkgDir, SESSION_FILE)
        if (!jsonFile.isFile) return null
        runCatching {
            val rootJson = JSONObject(jsonFile.readText(Charsets.UTF_8))
            val savedTargetMode = runCatching {
                IconTargetMode.valueOf(rootJson.optString("targetMode", IconTargetMode.ART_PLUS.name))
            }.getOrDefault(IconTargetMode.ART_PLUS)

            val legacyRatiosObj = rootJson.optJSONObject("modeSafeRatios")
            val slotRatiosObj = rootJson.optJSONObject("slotSafeRatios")
            val slotSafeRatios = HashMap<ChatSlotKey, Float>(6)
            for (backend in AiRedrawBackend.entries) {
                for (mode in IconTargetMode.entries) {
                    val slot = ChatSlotKey(backend, mode)
                    val defRatio = when (mode) {
                        IconTargetMode.DARK -> baseStyleConfig.darkSafeRatio
                        IconTargetMode.ART_PLUS -> baseStyleConfig.artSafeRatio
                        IconTargetMode.MONET -> baseStyleConfig.monetSafeRatio
                    }
                    val stored = when {
                        slotRatiosObj != null && slotRatiosObj.has(slot.storageKey) ->
                            slotRatiosObj.optDouble(slot.storageKey, defRatio.toDouble()).toFloat()
                        legacyRatiosObj != null && legacyRatiosObj.has(mode.name) ->
                            legacyRatiosObj.optDouble(mode.name, defRatio.toDouble()).toFloat()
                        else -> defRatio
                    }.coerceIn(0.50f, 1.10f)
                    slotSafeRatios[slot] = stored
                }
            }

            var maxId = 0L
            val messagesArr = rootJson.optJSONArray("messages") ?: JSONArray()
            val slotActiveObj = rootJson.optJSONObject("slotActiveDrafts")
            val legacyActiveObj = rootJson.optJSONObject("activeDrafts")

            // Pre-identify active message ratio overrides so active slot snapshots are composed once
            // at their exact active safeRatio without allocating and leaking an unused default-ratio bundle.
            val activeRatioOverrideByMsgId = HashMap<Long, Float>(6)
            for (backend in AiRedrawBackend.entries) {
                for (mode in IconTargetMode.entries) {
                    val slot = ChatSlotKey(backend, mode)
                    val entryObj = slotActiveObj?.optJSONObject(slot.storageKey)
                        ?: if (slotActiveObj == null) legacyActiveObj?.optJSONObject(mode.name) else null
                    if (entryObj != null && entryObj.has("msgId") && entryObj.has("safeRatio")) {
                        val mid = entryObj.optLong("msgId", -1L)
                        if (mid > 0L) {
                            activeRatioOverrideByMsgId[mid] = entryObj.optDouble("safeRatio", 0.72).toFloat().coerceIn(0.50f, 1.10f)
                        }
                    }
                }
            }

            val restoredMessages = ArrayList<CloudChatMessage>(messagesArr.length())

            for (i in 0 until messagesArr.length()) {
                val mObj = messagesArr.optJSONObject(i) ?: continue
                val msgId = mObj.optLong("id", (i + 1).toLong())
                if (msgId > maxId) maxId = msgId
                val isUser = mObj.optBoolean("isUser", false)
                val msgMode = runCatching {
                    IconTargetMode.valueOf(mObj.optSafeString("mode", IconTargetMode.ART_PLUS.name))
                }.getOrDefault(IconTargetMode.ART_PLUS)
                val backend = runCatching {
                    AiRedrawBackend.valueOf(mObj.optSafeString("backend", AiRedrawBackend.CLOUD.name))
                }.getOrDefault(AiRedrawBackend.CLOUD)
                val rawStoredText = mObj.optSafeString("text")
                val rawModelOutput = mObj.optSafeString("rawModelOutput").replace(CloudAiRedrawEngine.LEADING_JSON_NULLS_REGEX, "")
                val text = if (!isUser && rawStoredText.startsWith("nullnull")) {
                    val strippedSvg = rawModelOutput.replace(SVG_BLOCK_STRIP_REGEX, "")
                    CloudAiRedrawEngine.cleanModelReplyNote(strippedSvg, "已按要求重绘${msgMode.title}")
                } else {
                    rawStoredText.replace(CloudAiRedrawEngine.LEADING_JSON_NULLS_REGEX, "")
                }

                val attachments = ArrayList<CloudChatAttachment>()
                val attArr = mObj.optJSONArray("attachments")
                if (attArr != null) {
                    for (j in 0 until attArr.length()) {
                        val aObj = attArr.optJSONObject(j) ?: continue
                        val attId = aObj.optLong("id", msgId * 10 + j)
                        if (attId > maxId) maxId = attId
                        val thumbName = aObj.optString("thumbFile", "")
                        val thumbFile = if (thumbName.isNotEmpty()) File(pkgDir, thumbName).takeIf { it.isFile } else null
                        val thumbBmp = thumbFile?.let { SafeBitmaps.decodeFile(it, maxEdge = 256) }
                        val payloadName = aObj.optString("payloadFile", "")
                        val isImage = aObj.optBoolean("isImage", false)
                        val lazyPayloadFile = when {
                            payloadName.isNotEmpty() -> File(pkgDir, payloadName).takeIf { it.isFile && it.length() > 0L }
                            isImage && thumbFile != null -> thumbFile
                            else -> null
                        }
                        attachments.add(
                            CloudChatAttachment(
                                id = attId,
                                name = aObj.optSafeString("name", "attachment"),
                                mimeType = aObj.optSafeString("mimeType", "image/png"),
                                isImage = isImage,
                                previewBitmap = thumbBmp,
                                base64Data = "",
                                payloadFile = lazyPayloadFile,
                                textContent = aObj.optSafeString("textContent").takeIf { it.isNotEmpty() },
                            ),
                        )
                    }
                }

                var snapshotDraft: CloudModeDraft? = null
                val snapObj = mObj.optJSONObject("snapshot")
                if (snapObj != null) {
                    val rawName = snapObj.optString("rawFile", "")
                    val rawFile = if (rawName.isNotEmpty()) File(pkgDir, rawName) else null
                    val rawBmp = rawFile?.takeIf { it.isFile }?.let { SafeBitmaps.decodeFile(it, maxEdge = 1536) }
                    if (rawBmp != null) {
                        fun loadOptBmp(key: String): Bitmap? {
                            val fn = snapObj.optString(key, "")
                            if (fn.isEmpty()) return null
                            val f = File(pkgDir, fn)
                            return if (f.isFile) SafeBitmaps.decodeFile(f, maxEdge = 1536) else null
                        }
                        val artBgBmp = loadOptBmp("artBgFile")
                        val loadedSlots = CloudMultiRatioSlots(
                            fg2x1 = loadOptBmp("fg2x1File"),
                            bg2x1 = loadOptBmp("bg2x1File"),
                            fg1x2 = loadOptBmp("fg1x2File"),
                            bg1x2 = loadOptBmp("bg1x2File"),
                            fg2x2 = loadOptBmp("fg2x2File"),
                            bg2x2 = loadOptBmp("bg2x2File"),
                        ).takeIf { it.hasAny }
                        val transparentFg = snapObj.optBoolean("transparentFg", msgMode != IconTargetMode.ART_PLUS || artBgBmp != null)
                        val snapRatio = activeRatioOverrideByMsgId[msgId]
                            ?: snapObj.optDouble("safeRatio", 0.72).toFloat().coerceIn(0.50f, 1.10f)
                        val cfg = styleConfigWithModeRatio(baseStyleConfig, msgMode, snapRatio)
                        val bundle = runCatching {
                            composer.composeFromCloudRedraw(
                                aiBitmap = rawBmp,
                                alreadyTransparentForeground = transparentFg,
                                targetMode = msgMode,
                                baseBundle = null,
                                config = cfg,
                                artBgBitmap = artBgBmp,
                                multiRatioSlots = loadedSlots,
                                includeLargeTiles = includeLargeTiles,
                            )
                        }.getOrElse {
                            rawBmp.recycle()
                            artBgBmp?.recycle()
                            loadedSlots?.recycleUnkept()
                            null
                        }
                        if (bundle != null) {
                            snapshotDraft = CloudModeDraft(
                                bundle = bundle,
                                rawBitmap = rawBmp,
                                transparentForeground = transparentFg,
                                safeRatio = snapRatio,
                                artBgBitmap = artBgBmp,
                                multiRatioSlots = loadedSlots,
                            )
                        }
                    }
                }

                restoredMessages.add(
                    CloudChatMessage(
                        id = msgId,
                        isUser = isUser,
                        mode = msgMode,
                        text = text,
                        backend = backend,
                        attachments = attachments,
                        rawModelOutput = rawModelOutput,
                        snapshotDraft = snapshotDraft,
                    ),
                )
            }

            val restoredDrafts = HashMap<ChatSlotKey, CloudModeDraft>(6)

            for (backend in AiRedrawBackend.entries) {
                for (mode in IconTargetMode.entries) {
                    val slot = ChatSlotKey(backend, mode)
                    val slotEntryObj = slotActiveObj?.optJSONObject(slot.storageKey)
                    val legacyEntryObj = if (slotActiveObj == null) legacyActiveObj?.optJSONObject(mode.name) else null

                    val targetIdx = when {
                        slotEntryObj != null -> {
                            val targetId = slotEntryObj.optLong("msgId", -1L)
                            restoredMessages.indexOfFirst { it.id == targetId && it.snapshotDraft != null }
                        }
                        legacyEntryObj != null -> {
                            val targetId = legacyEntryObj.optLong("msgId", -1L)
                            restoredMessages.indexOfFirst { it.id == targetId && it.backend == backend && it.snapshotDraft != null }
                        }
                        else -> {
                            restoredMessages.indexOfLast { it.backend == backend && it.mode == mode && it.snapshotDraft != null }
                        }
                    }
                    if (targetIdx < 0) continue
                    val targetMsg = restoredMessages[targetIdx]
                    val baseSnap = targetMsg.snapshotDraft ?: continue
                    val activeRatio = (slotEntryObj ?: legacyEntryObj)
                        ?.optDouble("safeRatio", baseSnap.safeRatio.toDouble())
                        ?.toFloat()
                        ?.coerceIn(0.50f, 1.10f)
                        ?: baseSnap.safeRatio
                    slotSafeRatios[slot] = activeRatio
                    if (abs(activeRatio - baseSnap.safeRatio) < 0.002f) {
                        restoredDrafts[slot] = baseSnap
                    } else {
                        val cfg = styleConfigWithModeRatio(baseStyleConfig, mode, activeRatio)
                        val customBundle = runCatching {
                            composer.composeFromCloudRedraw(
                                aiBitmap = baseSnap.rawBitmap,
                                alreadyTransparentForeground = baseSnap.transparentForeground,
                                targetMode = mode,
                                baseBundle = null,
                                config = cfg,
                                artBgBitmap = baseSnap.artBgBitmap,
                                multiRatioSlots = baseSnap.multiRatioSlots,
                                includeLargeTiles = includeLargeTiles,
                            )
                        }.getOrNull()
                        if (customBundle != null) {
                            baseSnap.bundle.recycleOwnedBitmaps()
                            val updatedDraft = baseSnap.copy(bundle = customBundle, safeRatio = activeRatio)
                            restoredMessages[targetIdx] = targetMsg.copy(snapshotDraft = updatedDraft)
                            restoredDrafts[slot] = updatedDraft
                        } else {
                            restoredDrafts[slot] = baseSnap
                        }
                    }
                }
            }

            val restoredSelectedSlots = HashMap<ChatSlotKey, Set<CustomTileSlot>>(6)
            val selObj = rootJson.optJSONObject("slotSelectedTiles")
            for ((slot, _) in restoredDrafts) {
                val savedArr = selObj?.optJSONArray(slot.storageKey) ?: continue
                val parsedSet = LinkedHashSet<CustomTileSlot>(4)
                for (k in 0 until savedArr.length()) {
                    val name = if (savedArr.isNull(k)) "" else savedArr.optString(k, "")
                    runCatching { CustomTileSlot.valueOf(name) }.getOrNull()?.let { parsedSet.add(it) }
                }
                if (parsedSet.isNotEmpty() && parsedSet.size < CustomTileSlot.entries.size) {
                    restoredSelectedSlots[slot] = parsedSet
                }
            }

            val restoredErrors = HashMap<ChatSlotKey, String>(4)
            val errorsObj = rootJson.optJSONObject("slotErrors")
            if (errorsObj != null) {
                for (backend in AiRedrawBackend.entries) {
                    for (mode in IconTargetMode.entries) {
                        val slot = ChatSlotKey(backend, mode)
                        val err = errorsObj.optSafeString(slot.storageKey).trim()
                        if (err.isNotEmpty()) {
                            restoredErrors[slot] = err
                        }
                    }
                }
            }

            if (restoredMessages.isEmpty() && restoredDrafts.isEmpty() && restoredErrors.isEmpty()) {
                return null
            }

            LoadedChatHistory(
                session = CloudChatSession(
                    app = app,
                    targetMode = savedTargetMode,
                    originalPreview = originalPreview,
                    slotDrafts = restoredDrafts,
                    slotSafeRatios = slotSafeRatios,
                    selectedSlots = restoredSelectedSlots,
                    slotErrors = restoredErrors,
                    messages = restoredMessages,
                ),
                maxMsgId = maxId,
            )
        }.getOrNull()
    }

    fun clearPackageHistory(context: Context, packageName: String) {
        synchronized(ioLock) {
            val dir = packageDir(context, packageName)
            if (dir.exists()) {
                dir.deleteRecursively()
            }
        }
    }

    fun clearAllHistory(context: Context) {
        synchronized(ioLock) {
            val root = File(context.filesDir, DIR_NAME)
            if (root.exists()) {
                root.deleteRecursively()
                root.mkdirs()
            }
        }
    }

    private fun styleConfigWithModeRatio(base: StudioStyleConfig, mode: IconTargetMode, ratio: Float): StudioStyleConfig =
        when (mode) {
            IconTargetMode.DARK -> base.copy(darkSafeRatio = ratio)
            IconTargetMode.ART_PLUS -> base.copy(artSafeRatio = ratio)
            IconTargetMode.MONET -> base.copy(monetSafeRatio = ratio)
        }

    private fun moveReplaceAtomic(tmp: File, dst: File) {
        try {
            Files.move(tmp.toPath(), dst.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(tmp.toPath(), dst.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private fun copyFileAtomic(src: File, dst: File) {
        val tmp = File(dst.parentFile, "${dst.name}.tmp")
        try {
            src.inputStream().use { input ->
                FileOutputStream(tmp).use { out ->
                    input.copyTo(out)
                }
            }
            moveReplaceAtomic(tmp, dst)
        } finally {
            tmp.delete()
        }
    }

    private fun writeBytesAtomic(bytes: ByteArray, dst: File) {
        val tmp = File(dst.parentFile, "${dst.name}.tmp")
        try {
            FileOutputStream(tmp).use { out ->
                out.write(bytes)
            }
            moveReplaceAtomic(tmp, dst)
        } finally {
            tmp.delete()
        }
    }

    private fun writeBitmapPng(bmp: Bitmap, dst: File) {
        val tmp = File(dst.parentFile, "${dst.name}.tmp")
        try {
            FileOutputStream(tmp).use { out ->
                check(bmp.compress(Bitmap.CompressFormat.PNG, 100, out)) { "无法写入历史记录图片" }
            }
            moveReplaceAtomic(tmp, dst)
        } finally {
            tmp.delete()
        }
    }
}
