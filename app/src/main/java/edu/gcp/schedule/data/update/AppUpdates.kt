package edu.gcp.schedule.data.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import edu.gcp.schedule.BuildConfig
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

private val Context.updatePrefs by preferencesDataStore("app_update_settings")

data class UpdateState(
    val checking: Boolean = false, val release: AppRelease? = null,
    val downloading: Boolean = false, val progress: Float = 0f,
    val ready: File? = null, val message: String? = null, val awaitingPermission: Boolean = false,
)

object AppUpdates {
    private val autoKey = booleanPreferencesKey("auto_check")
    private val skipKey = stringPreferencesKey("skip_tag")
    private val lastKey = longPreferencesKey("last_check")
    private val lock = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutable = MutableStateFlow(UpdateState())
    val state = mutable.asStateFlow()
    private val client = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS).callTimeout(5, TimeUnit.MINUTES).build()

    fun autoCheck(context: Context) = context.applicationContext.updatePrefs.data.map { it[autoKey] ?: true }
    suspend fun setAutoCheck(context: Context, enabled: Boolean) {
        context.applicationContext.updatePrefs.edit { it[autoKey] = enabled }
    }
    fun dismiss() { if (!mutable.value.downloading) mutable.update { it.copy(release = null, ready = null, awaitingPermission = false, message = null) } }
    fun consumeMessage() { mutable.update { it.copy(message = null) } }
    suspend fun ignore(context: Context) {
        mutable.value.release?.let { release -> context.applicationContext.updatePrefs.edit { it[skipKey] = release.tag } }
        dismiss()
    }

    suspend fun checkForUpdate(context: Context, manual: Boolean) = withContext(Dispatchers.IO) {
        if (!lock.tryLock()) return@withContext
        try {
            if (mutable.value.downloading) return@withContext
            val data = context.applicationContext.updatePrefs
            val prefs = data.data.first()
            val now = System.currentTimeMillis()
            if (!manual && (!(prefs[autoKey] ?: true) || now - (prefs[lastKey] ?: 0) in 0 until 6 * 60 * 60 * 1000L)) return@withContext
            data.edit { it[lastKey] = now }
            mutable.update { it.copy(checking = true, message = null) }
            val request = Request.Builder().url("https://api.github.com/repos/${ReleasePolicy.REPO}/releases/latest")
                .header("Accept", "application/vnd.github+json").header("User-Agent", "GCP-Schedule/${BuildConfig.VERSION_NAME}").build()
            val call = client.newCall(request)
            call.timeout().timeout(30, TimeUnit.SECONDS)
            val release = call.execute().use { response ->
                if (response.code == 404) { if (manual) notice("仓库暂未发布可用的正式版本"); return@withContext }
                if (response.code == 403 || response.code == 429) error("GitHub 请求受限，请稍后再试")
                check(response.isSuccessful) { "检查更新失败（HTTP ${response.code}）" }
                val body = response.body ?: error("更新信息为空")
                val bytes = body.byteStream().use { input ->
                    val output = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        check(output.size() + count <= 1_000_000) { "更新信息过大" }
                        output.write(buffer, 0, count)
                    }
                    output.toByteArray()
                }
                ReleasePolicy.parse(bytes.toString(Charsets.UTF_8), BuildConfig.APPLICATION_ID.endsWith(".debug"))
            }
            if (release == null || !ReleasePolicy.isNewer(release.tag, BuildConfig.VERSION_NAME)) {
                if (manual) notice("已是最新版本 v${BuildConfig.VERSION_NAME}")
                return@withContext
            }
            val latestPrefs = data.data.first()
            if (!manual && (!(latestPrefs[autoKey] ?: true) || latestPrefs[skipKey] == release.tag)) return@withContext
            mutable.update { it.copy(release = release, ready = null) }
        } catch (e: CancellationException) { throw e
        } catch (e: Exception) { if (manual) notice(e.message ?: "检查失败，请检查网络后重试")
        } finally { mutable.update { it.copy(checking = false) }; lock.unlock() }
    }

    fun download(context: Context) {
        val release = mutable.value.release ?: return
        val asset = release.asset ?: return
        if (mutable.value.downloading) return
        mutable.update { it.copy(downloading = true, progress = 0f, message = null) }
        scope.launch {
            val folder = File(context.applicationContext.cacheDir, "app_updates")
            val partial = File(folder, "update.part")
            val output = File(folder, "update.apk")
            try {
                check(folder.isDirectory || folder.mkdirs()) { "无法创建更新缓存" }
                val hash = MessageDigest.getInstance("SHA-256")
                client.newCall(Request.Builder().url(asset.url).build()).execute().use { response ->
                    val host = response.request.url.host
                    check(response.request.url.isHttps && (host == "github.com" || host.endsWith(".githubusercontent.com"))) { "下载地址不是 GitHub" }
                    check(response.isSuccessful) { "下载失败（HTTP ${response.code}）" }
                    val body = response.body ?: error("下载内容为空")
                    body.byteStream().use { input -> partial.outputStream().use { stream ->
                        val buffer = ByteArray(64 * 1024)
                        var total = 0L
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            check(total <= asset.size && total <= 100_000_000) { "安装包大小异常" }
                            stream.write(buffer, 0, count); hash.update(buffer, 0, count)
                            mutable.update { it.copy(progress = total.toFloat() / asset.size) }
                        }
                        check(total == asset.size) { "安装包下载不完整，请重试" }
                    } }
                }
                val digest = hash.digest().joinToString("") { "%02x".format(it) }
                asset.digest?.takeIf { it.startsWith("sha256:") }?.let { check(it.substringAfter(':').equals(digest, true)) { "安装包校验失败" } }
                validate(context, partial)
                check(!output.exists() || output.delete()) { "无法替换旧更新包" }
                check(partial.renameTo(output)) { "无法保存更新包" }
                mutable.update { it.copy(ready = output) }
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) { notice(e.message ?: "下载失败，请重试")
            } finally { partial.delete(); mutable.update { it.copy(downloading = false) } }
        }
    }

    @Suppress("DEPRECATION")
    private fun validate(context: Context, file: File) {
        val manager = context.packageManager
        val flag = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val archive = manager.getPackageArchiveInfo(file.absolutePath, flag) ?: error("下载的文件不是有效 APK")
        val current = manager.getPackageInfo(context.packageName, flag)
        check(archive.packageName == context.packageName) { "安装包不属于当前应用，请选择正确的正式版或测试版" }
        val targetCode = if (Build.VERSION.SDK_INT >= 28) archive.longVersionCode else archive.versionCode.toLong()
        val currentCode = if (Build.VERSION.SDK_INT >= 28) current.longVersionCode else current.versionCode.toLong()
        check(targetCode > currentCode) { "安装包版本号未递增，请等待发布者修正" }
        val installed = if (Build.VERSION.SDK_INT >= 28) current.signingInfo?.apkContentsSigners else current.signatures
        val signatures = if (Build.VERSION.SDK_INT >= 28) archive.signingInfo?.apkContentsSigners else archive.signatures
        check(!installed.isNullOrEmpty() && !signatures.isNullOrEmpty() && installed.toSet() == signatures.toSet()) { "安装包签名与当前应用不同，无法覆盖升级" }
    }

    suspend fun install(context: Context) {
        val file = mutable.value.ready ?: return
        try {
            withContext(Dispatchers.IO) { validate(context, file) }
            if (!context.packageManager.canRequestPackageInstalls()) {
                mutable.update { it.copy(awaitingPermission = true) }
                context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
                return
            }
            mutable.update { it.copy(awaitingPermission = false) }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
            context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (e: CancellationException) { throw e
        } catch (e: Exception) { mutable.update { it.copy(awaitingPermission = false) }; notice(e.message ?: "无法打开安装程序") }
    }
    private fun notice(text: String) { mutable.update { it.copy(message = text) } }
}
