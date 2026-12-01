package com.videox.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.widget.Toast

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

import coil.imageLoader

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import java.io.File

// 设置页面（所有选项都会持久化保存，并被实际功能读取）
@Composable
fun SettingsPage() {

    val context = LocalContext.current

    var videoDest by remember {
        mutableStateOf(SettingsStore.destCode(context, "video"))
    }

    var imageDest by remember {
        mutableStateOf(SettingsStore.destCode(context, "image"))
    }

    var musicDest by remember {
        mutableStateOf(SettingsStore.destCode(context, "music"))
    }

    // 手动“检查更新”命中的新版本（非空时弹更新窗）
    var manualUpdate by remember {
        mutableStateOf<UpdateInfo?>(null)
    }

    // 设置二级页：""=主页，"storage"=储存，"about"=关于
    var subPage by remember {
        mutableStateOf("")
    }

    var autoClipboard by remember {
        mutableStateOf(SettingsStore.autoClipboard(context))
    }

    var wifiOnly by remember {
        mutableStateOf(SettingsStore.wifiOnly(context))
    }

    val scope = rememberCoroutineScope()

    var cacheSizeText by remember {
        mutableStateOf("计算中…")
    }

    var downloadsSizeText by remember {
        mutableStateOf("计算中…")
    }

    // 统计图片缓存和已下载文件的占用（IO 线程执行）
    suspend fun computeSizes(): Pair<Long, Long> {

        return withContext(Dispatchers.IO) {

            val loader = context.imageLoader

            val cache = (loader.memoryCache?.size?.toLong() ?: 0L) +
                    (loader.diskCache?.size ?: 0L)

            var downloads = 0L

            listOf(
                Environment.DIRECTORY_MOVIES,
                Environment.DIRECTORY_PICTURES,
                Environment.DIRECTORY_MUSIC
            ).forEach { type ->

                downloads += folderSize(
                    File(
                        Environment.getExternalStoragePublicDirectory(type),
                        "VideoX"
                    )
                )
            }

            val downloadsRoot = Environment
                .getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DOWNLOADS
                )

            downloadsRoot.listFiles()?.forEach { file ->

                if (file.isFile && file.name.startsWith("VideoX_")) {
                    downloads += file.length()
                }
            }

            cache to downloads
        }
    }

    LaunchedEffect(Unit) {

        val (cache, downloads) = computeSizes()

        cacheSizeText = formatFileSize(cache)
        downloadsSizeText = formatFileSize(downloads)
    }

    val versionName = remember {

        try {
            context.packageManager
                .getPackageInfo(context.packageName, 0)
                .versionName
        } catch (e: Exception) {
            null
        }
    } ?: "未知"

    fun copyToClipboard(text: String) {

        val clipboard = context.getSystemService(
            Context.CLIPBOARD_SERVICE
        ) as ClipboardManager

        clipboard.setPrimaryClip(
            ClipData.newPlainText("VideoX 路径", text)
        )

        Toast.makeText(
            context,
            "路径已复制",
            Toast.LENGTH_SHORT
        ).show()
    }

    val themeColors = listOf(
        Color(0xFF62E6A2),
        Color(0xFF64B5FF),
        Color(0xFFB388FF),
        Color(0xFFFF80AB),
        Color(0xFFFFB74D)
    )

    val themeNames = listOf(
        "绿色",
        "蓝色",
        "紫色",
        "粉色",
        "橙色"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {

        Text(
            "设置",
            color = TextMain,
            fontSize = 28.sp
        )

        Text(
            "自定义 VideoX 使用体验",
            color = TextMuted,
            fontSize = 14.sp
        )

        Spacer(Modifier.height(20.dp))

        if (subPage != "") {

            SubPageHeader(
                title = if (subPage == "storage") {
                    "储存"
                } else {
                    "关于"
                },
                onBack = {
                    subPage = ""
                }
            )

            Spacer(Modifier.height(16.dp))
        }

        if (subPage == "") {

        RoundedPanel {

            Text(
                "主题颜色",
                color = AccentColorState.value,
                fontSize = 16.sp
            )

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {

                themeColors.forEachIndexed { index, color ->

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {

                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .background(
                                    color,
                                    RoundedCornerShape(50.dp)
                                )
                                .border(
                                    if (AccentColorState.value == color) {
                                        3.dp
                                    } else {
                                        1.dp
                                    },
                                    if (AccentColorState.value == color) {
                                        Color.White
                                    } else {
                                        Color.White.copy(alpha = 0.25f)
                                    },
                                    RoundedCornerShape(50.dp)
                                )
                                .clickable {
                                    AccentColorState.value = color
                                    SettingsStore.setAccentColor(
                                        context,
                                        color
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {

                            if (AccentColorState.value == color) {

                                Text(
                                    "✓",
                                    color = Color.Black,
                                    fontSize = 18.sp
                                )
                            }
                        }

                        Spacer(Modifier.height(5.dp))

                        Text(
                            themeNames[index],
                            color = TextMuted,
                            fontSize = 10.sp
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            Divider(
                color = Color.White.copy(alpha = 0.10f)
            )

            Spacer(Modifier.height(12.dp))

            Text(
                "保存设置",
                color = AccentColorState.value,
                fontSize = 16.sp
            )

            Spacer(Modifier.height(8.dp))

            SettingSwitch(
                title = "自动识别剪贴板",
                subtitle = "检测到分享链接时提示识别",
                checked = autoClipboard,
                onCheckedChange = {
                    autoClipboard = it
                    SettingsStore.setAutoClipboard(context, it)
                }
            )

            Divider(color = Color(0xFF39443C))

            SettingSwitch(
                title = "仅 Wi-Fi 下载",
                subtitle = "避免使用移动网络消耗流量",
                checked = wifiOnly,
                onCheckedChange = {
                    wifiOnly = it
                    SettingsStore.setWifiOnly(context, it)
                }
            )
        }

        Spacer(Modifier.height(16.dp))

        RoundedPanel {

            Text(
                "底栏外观",
                color = AccentColorState.value,
                fontSize = 16.sp
            )

            Spacer(Modifier.height(12.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {

                TabPill(
                    text = "有底板",
                    selected = NavStyleState.value ==
                            SettingsStore.NAV_STYLE_BOARD,
                    modifier = Modifier.weight(1f)
                ) {
                    NavStyleState.value =
                        SettingsStore.NAV_STYLE_BOARD
                    SettingsStore.setNavStyle(
                        context,
                        SettingsStore.NAV_STYLE_BOARD
                    )
                }

                TabPill(
                    text = "无底板悬浮",
                    selected = NavStyleState.value ==
                            SettingsStore.NAV_STYLE_FLOATING,
                    modifier = Modifier.weight(1f)
                ) {
                    NavStyleState.value =
                        SettingsStore.NAV_STYLE_FLOATING
                    SettingsStore.setNavStyle(
                        context,
                        SettingsStore.NAV_STYLE_FLOATING
                    )
                }

                TabPill(
                    text = "跟随系统",
                    selected = NavStyleState.value ==
                            SettingsStore.NAV_STYLE_SYSTEM,
                    modifier = Modifier.weight(1f)
                ) {
                    NavStyleState.value =
                        SettingsStore.NAV_STYLE_SYSTEM
                    SettingsStore.setNavStyle(
                        context,
                        SettingsStore.NAV_STYLE_SYSTEM
                    )
                }

                TabPill(
                    text = "FlClash",
                    selected = NavStyleState.value ==
                            SettingsStore.NAV_STYLE_DOCK,
                    modifier = Modifier.weight(1f)
                ) {
                    NavStyleState.value =
                        SettingsStore.NAV_STYLE_DOCK
                    SettingsStore.setNavStyle(
                        context,
                        SettingsStore.NAV_STYLE_DOCK
                    )
                }
            }

            if (NavStyleState.value ==
                SettingsStore.NAV_STYLE_BOARD
            ) {

                Spacer(Modifier.height(14.dp))

                Text(
                    "底板颜色",
                    color = TextMuted,
                    fontSize = 12.sp
                )

                Spacer(Modifier.height(8.dp))

                Row(
                    horizontalArrangement =
                        Arrangement.spacedBy(12.dp)
                ) {

                    listOf(
                        Color(0xFF202820),
                        Color(0xFF000000),
                        Color(0xFF2B2B2B),
                        Color(0xFF14532D),
                        Color(0xFF1E3A5F),
                        Color(0xFFF5F5F5)
                    ).forEach { color ->

                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .background(
                                    color,
                                    RoundedCornerShape(50.dp)
                                )
                                .border(
                                    if (NavBoardColorState.value == color) {
                                        3.dp
                                    } else {
                                        1.dp
                                    },
                                    if (NavBoardColorState.value == color) {
                                        AccentColorState.value
                                    } else {
                                        Color.White.copy(alpha = 0.25f)
                                    },
                                    RoundedCornerShape(50.dp)
                                )
                                .clickable {
                                    NavBoardColorState.value = color
                                    SettingsStore.setNavBoardColor(
                                        context,
                                        color
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {

                            if (NavBoardColorState.value == color) {

                                Text(
                                    "✓",
                                    color = AccentColorState.value,
                                    fontSize = 16.sp
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            Text(
                "“跟随系统”时底板随系统深/浅模式变色；界面整体外观也会跟随系统。",
                color = TextMuted,
                fontSize = 12.sp
            )
        }

        Spacer(Modifier.height(16.dp))

        // 接口测速状态：apiId -> 耗时毫秒（null = 无响应），测完才有值
        var apiSpeedResults by remember {
            mutableStateOf<Map<Int, Long?>>(emptyMap())
        }

        var apiSpeedTesting by remember {
            mutableStateOf(false)
        }

        RoundedPanel {

            Text(
                "解析接口",
                color = AccentColorState.value,
                fontSize = 16.sp
            )

            Spacer(Modifier.height(6.dp))

            Text(
                "某个接口失效或变慢时，可以切换到其他接口",
                color = TextMuted,
                fontSize = 12.sp
            )

            Spacer(Modifier.height(8.dp))

            val parseApiOptions = listOf(
                Triple(
                    SettingsStore.PARSE_API_1,
                    "接口一（推荐）",
                    "抖音、B站、动图全支持"
                ),
                Triple(
                    SettingsStore.PARSE_API_2,
                    "接口二",
                    "抖音、B站、动图全支持，备用线路"
                ),
                Triple(
                    SettingsStore.PARSE_API_3,
                    "接口三",
                    "仅抖音，速度快；动图只给静态图，B站自动切接口一"
                )
            )

            parseApiOptions.forEachIndexed { index, option ->

                if (index > 0) {
                    Divider(color = Color(0xFF39443C))
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            ParseApiState.value = option.first
                            SettingsStore.setParseApi(
                                context,
                                option.first
                            )
                        }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {

                    Column(Modifier.weight(1f)) {

                        Text(
                            option.second,
                            color = TextMain,
                            fontSize = 15.sp
                        )

                        Spacer(Modifier.height(2.dp))

                        Text(
                            option.third,
                            color = TextMuted,
                            fontSize = 12.sp
                        )

                        val speedText = apiSpeedLabel(
                            option.first,
                            apiSpeedResults
                        )

                        if (speedText != null) {

                            Spacer(Modifier.height(2.dp))

                            Text(
                                speedText,
                                color = AccentColorState.value,
                                fontSize = 12.sp
                            )
                        }
                    }

                    if (ParseApiState.value == option.first) {

                        Text(
                            "✓",
                            color = AccentColorState.value,
                            fontSize = 18.sp
                        )
                    }
                }
            }

            Divider(color = Color(0xFF39443C))

            Spacer(Modifier.height(10.dp))

            OutlinedButton(
                modifier = Modifier.fillMaxWidth(),
                onClick = {

                    if (!apiSpeedTesting) {

                        apiSpeedTesting = true
                        apiSpeedResults = emptyMap()

                        scope.launch {

                            val results =
                                mutableMapOf<Int, Long?>()

                            listOf(
                                SettingsStore.PARSE_API_1,
                                SettingsStore.PARSE_API_2,
                                SettingsStore.PARSE_API_3
                            ).forEach { api ->

                                results[api] =
                                    measureParseApiLatencyMs(api)

                                apiSpeedResults =
                                    results.toMap()
                            }

                            apiSpeedTesting = false
                        }
                    }
                }
            ) {
                Text(
                    if (apiSpeedTesting) {
                        "测速中..."
                    } else {
                        "接口测速"
                    }
                )
            }

            Spacer(Modifier.height(6.dp))

            Text(
                "依次实测三个接口解析同一条样例链接的耗时，结果显示在各接口下方",
                color = TextMuted,
                fontSize = 12.sp
            )
        }

        Spacer(Modifier.height(16.dp))

        // 二级页入口（储存 / 关于）
        RoundedPanel {

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        subPage = "storage"
                    }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {

                Column(Modifier.weight(1f)) {

                    Text(
                        "储存",
                        color = TextMain,
                        fontSize = 15.sp
                    )

                    Spacer(Modifier.height(2.dp))

                    Text(
                        "下载位置、文件夹路径、缓存与占用",
                        color = TextMuted,
                        fontSize = 12.sp
                    )
                }

                Text(
                    "\u203a",
                    color = TextMuted,
                    fontSize = 20.sp
                )
            }

            Divider(color = Color(0xFF39443C))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        subPage = "about"
                    }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {

                Column(Modifier.weight(1f)) {

                    Text(
                        "关于",
                        color = TextMain,
                        fontSize = 15.sp
                    )

                    Spacer(Modifier.height(2.dp))

                    Text(
                        "版本、检查更新、免责声明、仓库地址",
                        color = TextMuted,
                        fontSize = 12.sp
                    )
                }

                Text(
                    "\u203a",
                    color = TextMuted,
                    fontSize = 20.sp
                )
            }
        }

        } // 主页内容（主题/底栏/入口）结束

        if (subPage == "storage") {

        RoundedPanel {

            Text(
                "文件夹",
                color = AccentColorState.value,
                fontSize = 16.sp
            )

            Spacer(Modifier.height(8.dp))

            Text(
                "下载位置（点右侧按钮更改，立即生效）",
                color = TextMain,
                fontSize = 14.sp
            )

            DestChooserRow(
                label = "视频",
                code = videoDest,
                options = listOf(
                    SettingsStore.DEST_MEDIA,
                    SettingsStore.DEST_DOWNLOADS,
                    SettingsStore.DEST_DOWNLOADS_VIDEOX,
                    SettingsStore.DEST_DCIM
                )
            ) { selected ->
                videoDest = selected
                SettingsStore.setDestCode(
                    context,
                    "video",
                    selected
                )
            }

            DestChooserRow(
                label = "图片",
                code = imageDest,
                options = listOf(
                    SettingsStore.DEST_MEDIA,
                    SettingsStore.DEST_DOWNLOADS,
                    SettingsStore.DEST_DOWNLOADS_VIDEOX,
                    SettingsStore.DEST_DCIM
                )
            ) { selected ->
                imageDest = selected
                SettingsStore.setDestCode(
                    context,
                    "image",
                    selected
                )
            }

            DestChooserRow(
                label = "音乐",
                code = musicDest,
                options = listOf(
                    SettingsStore.DEST_MEDIA,
                    SettingsStore.DEST_DOWNLOADS,
                    SettingsStore.DEST_DOWNLOADS_VIDEOX
                )
            ) { selected ->
                musicDest = selected
                SettingsStore.setDestCode(
                    context,
                    "music",
                    selected
                )
            }

            Divider(color = Color(0xFF39443C))

            val dataDirPath = SettingsStore.dataDirPath(context)

            val videoDirPath =
                SettingsStore.destDisplayPath(context, "video")

            val imageDirPath =
                SettingsStore.destDisplayPath(context, "image")

            val musicDirPath =
                SettingsStore.destDisplayPath(context, "music")

            FolderRow(
                label = "App 数据文件夹",
                path = dataDirPath,
                onCopy = {
                    copyToClipboard(dataDirPath)
                }
            )

            Divider(color = Color(0xFF39443C))

            FolderRow(
                label = "视频保存文件夹",
                path = videoDirPath,
                onCopy = {
                    copyToClipboard(videoDirPath)
                }
            )

            Divider(color = Color(0xFF39443C))

            FolderRow(
                label = "图片保存文件夹",
                path = imageDirPath,
                onCopy = {
                    copyToClipboard(imageDirPath)
                }
            )

            Divider(color = Color(0xFF39443C))

            FolderRow(
                label = "音乐保存文件夹",
                path = musicDirPath,
                onCopy = {
                    copyToClipboard(musicDirPath)
                }
            )

            Spacer(Modifier.height(4.dp))

            Text(
                "上面选的位置就是实际下载位置；原来的“保存到相册”开关已升级为这里的逐类选择，旧设置会自动沿用。",
                color = TextMuted,
                fontSize = 12.sp
            )
        }

        Spacer(Modifier.height(16.dp))

        RoundedPanel {

            Text(
                "存储空间",
                color = AccentColorState.value,
                fontSize = 16.sp
            )

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {

                Column(Modifier.weight(1f)) {

                    Text(
                        "图片缓存",
                        color = TextMain,
                        fontSize = 14.sp
                    )

                    Text(
                        cacheSizeText,
                        color = TextMuted,
                        fontSize = 12.sp
                    )
                }

                OutlinedButton(
                    onClick = {

                        scope.launch {

                            withContext(Dispatchers.IO) {

                                context.imageLoader
                                    .memoryCache?.clear()

                                context.imageLoader
                                    .diskCache?.clear()
                            }

                            val (cache, downloads) = computeSizes()

                            cacheSizeText = formatFileSize(cache)
                            downloadsSizeText = formatFileSize(downloads)

                            Toast.makeText(
                                context,
                                "图片缓存已清除",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                ) {
                    Text("清除")
                }
            }

            Divider(color = Color(0xFF39443C))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {

                Column(Modifier.weight(1f)) {

                    Text(
                        "下载文件占用",
                        color = TextMain,
                        fontSize = 14.sp
                    )

                    Text(
                        downloadsSizeText,
                        color = TextMuted,
                        fontSize = 12.sp
                    )
                }
            }
        }

        } // 储存二级页结束

        Spacer(Modifier.height(16.dp))

        if (subPage == "about") {

        RoundedPanel {

            Text(
                "关于",
                color = AccentColorState.value,
                fontSize = 16.sp
            )

            Spacer(Modifier.height(12.dp))

            Text(
                "VideoX Android",
                color = TextMain
            )

            Text(
                "版本 $versionName",
                color = TextMuted,
                fontSize = 13.sp
            )

            Spacer(Modifier.height(12.dp))

            OutlinedButton(
                onClick = {

                    scope.launch {

                        Toast.makeText(
                            context,
                            "正在检查更新…",
                            Toast.LENGTH_SHORT
                        ).show()

                        when (val result =
                            checkForUpdate(context)) {

                            is UpdateCheckResult.HasUpdate ->
                                manualUpdate = result.info

                            UpdateCheckResult.UpToDate ->

                                Toast.makeText(
                                    context,
                                    "已是最新版本",
                                    Toast.LENGTH_SHORT
                                ).show()

                            is UpdateCheckResult.Failed ->

                                Toast.makeText(
                                    context,
                                    "检查失败，请检查网络后重试",
                                    Toast.LENGTH_SHORT
                                ).show()
                        }
                    }
                }
            ) {
                Text("检查更新")
            }

            Spacer(Modifier.height(16.dp))

            Divider(color = Color(0xFF39443C))

            Spacer(Modifier.height(12.dp))

            Text(
                "免责声明",
                color = TextMain,
                fontSize = 14.sp
            )

            Spacer(Modifier.height(6.dp))

            Text(
                "本应用仅供学习交流与技术研究使用。应用所解析、下载的内容，版权归原作者及所属平台所有；下载的内容请在 24 小时内删除，不得用于任何商业用途。因使用本应用产生的任何问题，由使用者自行承担。",
                color = TextMuted,
                fontSize = 12.sp
            )

            Spacer(Modifier.height(16.dp))

            Divider(color = Color(0xFF39443C))

            Spacer(Modifier.height(12.dp))

            Text(
                "GitHub 仓库",
                color = TextMain,
                fontSize = 14.sp
            )

            Spacer(Modifier.height(6.dp))

            Text(
                "github.com/h1son5633/VideoX-Android",
                color = AccentColorState.value,
                fontSize = 13.sp,
                modifier = Modifier.clickable {
                    context.startActivity(
                        Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse(
                                "https://github.com/h1son5633/VideoX-Android"
                            )
                        )
                    )
                }
            )
        }

        } // 关于二级页结束

        // 手动检查更新命中的弹窗
        manualUpdate?.let { info ->

            UpdateDialog(
                info = info,
                onDismiss = {
                    manualUpdate = null
                }
            )
        }

        Spacer(Modifier.height(16.dp))
    }
}

// 二级页顶部返回行（“‹ 标题”，整行可点返回设置主页）
@Composable
fun SubPageHeader(
    title: String,
    onBack: () -> Unit
) {

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                onBack()
            }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {

        Text(
            "\u2039",
            color = AccentColorState.value,
            fontSize = 24.sp
        )

        Spacer(Modifier.width(6.dp))

        Text(
            title,
            color = TextMain,
            fontSize = 20.sp
        )
    }
}

// 设置开关
@Composable
fun SettingSwitch(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {

        Column(Modifier.weight(1f)) {

            Text(
                title,
                color = TextMain,
                fontSize = 15.sp
            )

            Spacer(Modifier.height(4.dp))

            Text(
                subtitle,
                color = TextMuted,
                fontSize = 12.sp
            )
        }

        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = AccentColorState.value,
                checkedTrackColor = Color(0xFF385B46)
            )
        )
    }
}

// 下载位置编码的显示名
fun destCodeLabel(code: Int): String {

    return when (code) {

        SettingsStore.DEST_DOWNLOADS ->
            "下载目录"

        SettingsStore.DEST_DOWNLOADS_VIDEOX ->
            "下载目录 / VideoX"

        SettingsStore.DEST_DCIM ->
            "DCIM / VideoX"

        else ->
            "媒体库 / VideoX"
    }
}

// 下载位置选择行（名称 + 当前选项按钮 + 下拉菜单）
@Composable
fun DestChooserRow(
    label: String,
    code: Int,
    options: List<Int>,
    onSelect: (Int) -> Unit
) {

    var expanded by remember {
        mutableStateOf(false)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {

        Text(
            label,
            color = TextMain,
            fontSize = 14.sp,
            modifier = Modifier.weight(1f)
        )

        Box {

            OutlinedButton(
                onClick = {
                    expanded = true
                }
            ) {
                Text(destCodeLabel(code) + " ▾")
            }

            DropdownMenu(
                expanded = expanded,
                onDismissRequest = {
                    expanded = false
                }
            ) {

                options.forEach { option ->

                    DropdownMenuItem(
                        text = {
                            Text(destCodeLabel(option))
                        },
                        onClick = {
                            expanded = false
                            onSelect(option)
                        }
                    )
                }
            }
        }
    }
}

// 文件夹路径行（名称 + 路径 + 复制按钮）
@Composable
fun FolderRow(
    label: String,
    path: String,
    onCopy: () -> Unit
) {

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {

        Column(Modifier.weight(1f)) {

            Text(
                label,
                color = TextMain,
                fontSize = 14.sp
            )

            Spacer(Modifier.height(2.dp))

            Text(
                path,
                color = TextMuted,
                fontSize = 11.sp
            )
        }

        TextButton(onClick = onCopy) {
            Text("复制")
        }
    }
}

// 耗时毫秒格式化：1 秒内显示 ms，超过显示一位小数秒
fun formatLatencyMs(ms: Long): String {

    return if (ms < 1000) {
        "${ms}ms"
    } else {
        String.format("%.1fs", ms / 1000.0)
    }
}

// 测速结果转成接口选项下方的标注；还没测过返回 null 不显示，
// 无响应显示“无响应”，最快的那个带“· 最快”
fun apiSpeedLabel(
    apiId: Int,
    results: Map<Int, Long?>
): String? {

    if (!results.containsKey(apiId)) {
        return null
    }

    val ms = results[apiId] ?: return "测速：无响应"

    val fastest = results.values
        .filterNotNull()
        .minOrNull()

    return if (fastest != null && ms == fastest &&
        results.values.filterNotNull().size > 1
    ) {
        "测速：${formatLatencyMs(ms)} · 最快"
    } else {
        "测速：${formatLatencyMs(ms)}"
    }
}

// 递归统计一个文件夹的总大小（不存在时返回 0）
fun folderSize(file: File): Long {

    if (!file.exists()) {
        return 0L
    }

    if (file.isFile) {
        return file.length()
    }

    return file.listFiles()?.sumOf { folderSize(it) } ?: 0L
}
