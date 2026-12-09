package io.github.zopulus.cosicons.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject

data class AppUpdateInfo(
    val versionTag: String,
    val changelog: String,
    val downloadUrl: String,
)

sealed interface UpdateCheckResult {
    data class UpdateAvailable(val info: AppUpdateInfo) : UpdateCheckResult
    data object UpToDate : UpdateCheckResult
    data object NoReleaseYet : UpdateCheckResult
    data class Failed(val message: String) : UpdateCheckResult
}

object AppUpdateChecker {
    const val APP_VERSION_DISPLAY = "v1.2"
    const val GITHUB_REPO_URL = "https://github.com/zopulus/colorosicons"
    const val AFDIAN_SPONSOR_URL = "https://afdian.com/a/zopulus/plan"
    private const val LATEST_RELEASE_API = "https://api.github.com/repos/zopulus/colorosicons/releases/latest"
    private val SEMVER_REGEX = Regex("""(\d+)(?:\.(\d+))?(?:\.(\d+))?""")

    private val client by lazy { CloudAiRedrawEngine.newShortTimeoutClient() }

    suspend fun checkLatestRelease(currentVersion: String = APP_VERSION_DISPLAY): UpdateCheckResult =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url(LATEST_RELEASE_API)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "CosIcons-Android")
                    .get()
                    .build()

                client.newCall(req).execute().use { resp ->
                    val code = resp.code
                    if (code == 404) {
                        return@withContext UpdateCheckResult.NoReleaseYet
                    }
                    if (code !in 200..299) {
                        return@withContext UpdateCheckResult.Failed("HTTP $code")
                    }
                    val body = resp.body?.string().orEmpty()

                    val json = JSONObject(body)
                    if (json.optBoolean("draft", false)) {
                        return@withContext UpdateCheckResult.NoReleaseYet
                    }

                    fun JSONObject.optCleanStr(key: String, fallback: String = ""): String =
                        if (isNull(key)) fallback else optString(key, fallback)

                    val tagName = json.optCleanStr("tag_name").trim()
                    if (tagName.isEmpty()) {
                        return@withContext UpdateCheckResult.NoReleaseYet
                    }

                    val isPrerelease = json.optBoolean("prerelease", false)
                    if (!isRemoteVersionNewer(currentVersion, tagName, isPrerelease)) {
                        return@withContext UpdateCheckResult.UpToDate
                    }

                    val htmlUrl = json.optCleanStr("html_url", GITHUB_REPO_URL).ifBlank { GITHUB_REPO_URL }
                    var apkUrl: String? = null
                    val assets = json.optJSONArray("assets")
                    if (assets != null) {
                        for (i in 0 until assets.length()) {
                            val asset = assets.optJSONObject(i) ?: continue
                            val name = asset.optCleanStr("name").lowercase()
                            val dl = asset.optCleanStr("browser_download_url").trim()
                            if (dl.isNotEmpty() && name.endsWith(".apk")) {
                                apkUrl = dl
                                if (name.contains("arm64") || name.contains("release")) break
                            }
                        }
                    }

                    val notes = json.optCleanStr("body").trim()
                    UpdateCheckResult.UpdateAvailable(
                        AppUpdateInfo(
                            versionTag = tagName,
                            changelog = notes,
                            downloadUrl = apkUrl ?: htmlUrl,
                        ),
                    )
                }
            }.getOrElse { e ->
                UpdateCheckResult.Failed(e.message ?: "网络请求异常")
            }
        }

    private fun isRemoteVersionNewer(
        currentVersion: String,
        remoteTag: String,
        remoteIsPrerelease: Boolean,
    ): Boolean {
        val curClean = currentVersion.trim()
        val remClean = remoteTag.trim()
        if (remClean.equals(curClean, ignoreCase = true)) return false

        val curIsPreview = curClean.contains("预览") ||
            curClean.contains("preview", ignoreCase = true) ||
            curClean.contains("alpha", ignoreCase = true) ||
            curClean.contains("beta", ignoreCase = true) ||
            curClean.contains("rc", ignoreCase = true)

        val curSemver = parseSemver(curClean)
        val remSemver = parseSemver(remClean)

        if (curIsPreview && curSemver == null) {
            val remIsPreviewOnly = remClean.contains("预览") ||
                (remoteIsPrerelease && remSemver == null)
            return !remIsPreviewOnly
        }

        if (curSemver != null && remSemver != null) {
            val cmp = compareSemver(remSemver, curSemver)
            if (cmp != 0) return cmp > 0
            return curIsPreview && !remoteIsPrerelease
        }

        return remSemver != null && curSemver == null
    }

    private fun parseSemver(raw: String): IntArray? {
        val m = SEMVER_REGEX.find(raw) ?: return null
        val major = m.groupValues[1].toIntOrNull() ?: return null
        val minor = m.groupValues[2].toIntOrNull() ?: 0
        val patch = m.groupValues[3].toIntOrNull() ?: 0
        return intArrayOf(major, minor, patch)
    }

    private fun compareSemver(a: IntArray, b: IntArray): Int {
        for (i in 0..2) {
            if (a[i] != b[i]) return a[i].compareTo(b[i])
        }
        return 0
    }
}
