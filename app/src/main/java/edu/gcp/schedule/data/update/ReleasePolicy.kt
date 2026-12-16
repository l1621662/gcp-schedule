package edu.gcp.schedule.data.update

import kotlinx.serialization.json.*
import java.net.URI

data class ReleaseAsset(val url: String, val size: Long, val digest: String?)
data class AppRelease(val tag: String, val notes: String, val asset: ReleaseAsset?)

/** 版本与下载通道规则：纯逻辑，便于回归测试。 */
object ReleasePolicy {
    const val REPO = "l1621662/gcp-schedule"
    const val PAGE = "https://github.com/$REPO/releases/latest"
    private val version = Regex("^[vV]?(\\d+)\\.(\\d+)\\.(\\d+)(?:-(?:debug|compact))?$")
    fun isNewer(remote: String, local: String): Boolean {
        fun parts(value: String): List<Long>? {
            val match = version.matchEntire(value) ?: return null
            return match.groupValues.drop(1).take(3).map { it.toLongOrNull() ?: return null }
        }
        val a = parts(remote) ?: return false
        val b = parts(local) ?: return false
        return a.zip(b).firstOrNull { it.first != it.second }?.let { it.first > it.second } ?: false
    }

    fun trustedAssetUrl(url: String): Boolean = runCatching {
        val uri = URI(url)
        uri.scheme == "https" && uri.host == "github.com" && uri.userInfo == null && uri.port in listOf(-1, 443) &&
            uri.path.startsWith("/$REPO/releases/download/") && uri.path.endsWith(".apk", true)
    }.getOrDefault(false)

    fun parse(body: String, debug: Boolean): AppRelease? {
        val root = Json.parseToJsonElement(body).jsonObject
        if (root["draft"]?.jsonPrimitive?.booleanOrNull == true || root["prerelease"]?.jsonPrimitive?.booleanOrNull == true) return null
        val tag = root["tag_name"]?.jsonPrimitive?.contentOrNull ?: return null
        if (!version.matches(tag)) return null
        val assets = root["assets"]?.jsonArray.orEmpty().mapNotNull { it as? JsonObject }
        val candidates = assets.filter {
            val name = it["name"]?.jsonPrimitive?.contentOrNull.orEmpty().lowercase()
            name.endsWith(".apk") && if (debug) ("compact" in name || "debug" in name) else ("compact" !in name && "debug" !in name)
        }.sortedBy { if ("compact" in it["name"]?.jsonPrimitive?.content.orEmpty()) 0 else 1 }
        val asset = candidates.firstNotNullOfOrNull {
            val url = it["browser_download_url"]?.jsonPrimitive?.contentOrNull ?: return@firstNotNullOfOrNull null
            val size = it["size"]?.jsonPrimitive?.longOrNull ?: return@firstNotNullOfOrNull null
            if (!trustedAssetUrl(url) || size !in 1..100_000_000) return@firstNotNullOfOrNull null
            ReleaseAsset(url, size, it["digest"]?.jsonPrimitive?.contentOrNull)
        }
        return AppRelease(tag, root["body"]?.jsonPrimitive?.contentOrNull.orEmpty().take(20000), asset)
    }
}
