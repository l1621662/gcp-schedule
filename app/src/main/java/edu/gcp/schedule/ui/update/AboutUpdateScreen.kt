package edu.gcp.schedule.ui.update

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import edu.gcp.schedule.BuildConfig
import edu.gcp.schedule.data.update.AppUpdates
import edu.gcp.schedule.ui.common.*
import kotlinx.coroutines.launch
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutUpdateScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val enabled by remember { AppUpdates.autoCheck(context) }.collectAsStateWithLifecycle(true)
    val state by AppUpdates.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var licenseOpen by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    AppUpdateHost()
    Scaffold(topBar = {
        TopAppBar(title = { Text("关于与更新") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
        })
    }, snackbarHost = { AppSnackbarHost(snackbar) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            SettingsSection(title = "应用") {
                SettingItem(title = "关于 城职课表", subtitle = "非学校官方应用 · 数据以教务系统为准",
                    icon = HugeIcons.InformationCircle, value = "v${BuildConfig.VERSION_NAME}", showArrow = false)
                SettingItem(title = if (state.checking) "正在检查更新…" else "检查更新",
                    subtitle = "从 GitHub 发布仓库检查最新版本", icon = HugeIcons.Refresh01,
                    onClick = { if (!state.checking) scope.launch { AppUpdates.checkForUpdate(context, manual = true) } })
                SettingSwitchRow(title = "自动检查更新", subtitle = "启动时静默检查；发现新版时提醒，可忽略此版本",
                    checked = enabled, icon = HugeIcons.Settings01,
                    onCheckedChange = { scope.launch { AppUpdates.setAutoCheck(context, it) } })
            }
            SettingsSection(title = "开源") {
                SettingItem(title = "开源仓库", subtitle = "github.com/l1621662/gcp-schedule", icon = HugeIcons.Github,
                    onClick = {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/l1621662/gcp-schedule"))) }
                            .onFailure { scope.launch { snackbar.showSnackbar("无法打开浏览器") } }
                    })
                SettingItem(title = "开源许可", subtitle = "MIT License · 原作者及本项目版权声明", icon = HugeIcons.License,
                    onClick = { licenseOpen = true })
                SettingItem(title = "项目来源", subtitle = "基于 Inonvation/JUWP-Schedule（MIT）修改", icon = HugeIcons.Github, showArrow = false)
            }
        }
    }
    if (licenseOpen) AlertDialog(onDismissRequest = { licenseOpen = false }, title = { Text("开源许可") },
        text = { Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
            Text("MIT License\n\nCopyright (c) 2026 Inonvation (original project: JUWP-Schedule)\nCopyright (c) 2026 l1621662 (GCP Schedule / 城职课表, modifications only)\n\n保留原作者版权声明。本项目以 MIT 许可证开源，允许使用、修改和再分发；软件按原样提供，不作担保。完整许可见仓库 LICENSE 文件。")
        } }, confirmButton = { TextButton(onClick = { licenseOpen = false }) { Text("关闭") } })
}

@Composable
fun AppUpdateHost(checkOnStart: Boolean = false) {
    val context = LocalContext.current
    val state by AppUpdates.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val owner = LocalLifecycleOwner.current
    var resumed by remember { mutableStateOf(owner.lifecycle.currentState == Lifecycle.State.RESUMED) }
    LaunchedEffect(checkOnStart) { if (checkOnStart) AppUpdates.checkForUpdate(context, manual = false) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            resumed = owner.lifecycle.currentState == Lifecycle.State.RESUMED
            if (event == Lifecycle.Event.ON_RESUME && AppUpdates.state.value.awaitingPermission && context.packageManager.canRequestPackageInstalls()) {
                scope.launch { AppUpdates.install(context) }
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    if (!resumed) return
    val release = state.release
    if (release != null) {
        AlertDialog(onDismissRequest = { AppUpdates.dismiss() }, title = { Text("发现新版本 ${release.tag}") },
            text = { Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(release.notes.ifBlank { "此版本未提供更新说明。" })
                if (release.asset == null) Text("该版本尚未提供当前通道的 APK，请等待发布者上传。")
                if (state.downloading) {
                    LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth())
                    Text("正在下载 ${(state.progress * 100).toInt()}%")
                }
                if (state.ready != null) Text(if (state.awaitingPermission) "请允许此应用安装更新，返回后继续。" else "下载完成，点击安装后由系统确认。")
                state.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            } },
            confirmButton = { TextButton(enabled = !state.downloading && release.asset != null, onClick = {
                if (state.ready != null) scope.launch { AppUpdates.install(context) } else AppUpdates.download(context)
            }) { Text(if (state.ready != null) "安装更新" else "下载更新") } },
            dismissButton = { Row {
                TextButton(enabled = !state.downloading, onClick = { scope.launch { AppUpdates.ignore(context) } }) { Text("忽略此版本") }
                TextButton(enabled = !state.downloading, onClick = { AppUpdates.dismiss() }) { Text("稍后") }
            } })
    } else state.message?.let { message ->
        AlertDialog(onDismissRequest = { AppUpdates.consumeMessage() }, title = { Text("检查更新") },
            text = { Text(message) }, confirmButton = { TextButton(onClick = { AppUpdates.consumeMessage() }) { Text("确定") } })
    }
}
