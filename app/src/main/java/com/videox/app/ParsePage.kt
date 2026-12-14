package com.videox.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.widget.Toast
import android.widget.VideoView


import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog

import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import org.json.JSONArray
import org.json.JSONObject

import java.net.URL
import java.net.URLEncoder
import java.net.HttpURLConnection
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// 带请求头的图片加载：抖音图片 CDN 对缺 Referer 的请求更容易失败，统一带上
// 与下载时用的请求头保持一致；加载中显示骨架屏微光占位；
// 加载失败会回调 onError 供界面提示重试
@Composable
fun AuthedAsyncImage(
    url: String,
    contentDescription: String?,
    contentScale: ContentScale,
    modifier: Modifier = Modifier,
    onError: () -> Unit = {}
) {

    val ctx = LocalContext.current

    val request = remember(url) {

        ImageRequest.Builder(ctx)
            .data(url)
            .addHeader(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120.0.0.0 Mobile Safari/537.36"
            )
            .addHeader("Referer", "https://www.douyin.com/")
            .crossfade(true)
            .build()
    }

    val skeletonTransition = rememberInfiniteTransition(
        label = "image_skeleton"
    )

    val skeletonAlpha by skeletonTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.75f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 800),
            repeatMode = RepeatMode.Reverse
        ),
        label = "image_skeleton_alpha"
    )

    SubcomposeAsyncImage(
        model = request,
        contentDescription = contentDescription,
        contentScale = contentScale,
        modifier = modifier,
        loading = {

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        SurfaceInner.copy(alpha = skeletonAlpha)
                    )
            )
        },
        error = {

            SideEffect {
                onError()
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF2A332C))
            )
        }
    )
}

@Composable
fun ParsePage(sharedText: String) {

    var url by remember {
        mutableStateOf(sharedText)
    }

    var message by remember {
        mutableStateOf("粘贴分享链接后开始识别")
    }

    var recognized by remember {
        mutableStateOf(false)
    }

    var loading by remember {
        mutableStateOf(false)
    }

    var videoTitle by remember {
        mutableStateOf("")
    }

    var fullText by remember {
        mutableStateOf("")
    }

    var author by remember {
        mutableStateOf("")
    }

    var coverUrl by remember {
        mutableStateOf("")
    }

    var videoUrl by remember {
        mutableStateOf("")
    }

    var contentType by remember {
        mutableStateOf("video")
    }

    var imageUrls by remember {
        mutableStateOf<List<String>>(emptyList())
    }

    // 与 imageUrls 一一对应：该图是动图时为它的视频直链，否则为空串
    var liveVideoUrls by remember {
        mutableStateOf<List<String>>(emptyList())
    }

    var musicTitle by remember {
        mutableStateOf("")
    }

    var musicAuthor by remember {
        mutableStateOf("")
    }

    var musicUrl by remember {
        mutableStateOf("")
    }

    var selectedImages by remember {
        mutableStateOf<Set<Int>>(emptySet())
    }

    var failedImages by remember {
        mutableStateOf<Set<Int>>(emptySet())
    }

    var retryMap by remember {
        mutableStateOf<Map<Int, Int>>(emptyMap())
    }

    var viewerIndex by remember {
        mutableStateOf(-1)
    }

    var showPlayer by remember {
        mutableStateOf(false)
    }

    var videoViewRef by remember {
        mutableStateOf<VideoView?>(null)
    }

    var showResult by remember {
        mutableStateOf(false)
    }

    var resultTab by remember {
        mutableStateOf(0)
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    var historyEntries by remember {
        mutableStateOf<List<ParseHistoryEntry>>(emptyList())
    }

    // 从历史记录恢复一条解析结果（不重新请求接口，直接进结果页）
    fun restoreFromHistory(entry: ParseHistoryEntry) {

        url = entry.sourceUrl
        videoTitle = entry.title
        fullText = entry.desc.ifBlank { entry.title }
        author = entry.author
        coverUrl = entry.cover
        contentType = entry.type
        videoUrl = entry.videoUrl
        imageUrls = entry.images
        liveVideoUrls =
            (entry.liveVideos +
                    List(entry.images.size) { "" })
                .take(entry.images.size)
        musicTitle = entry.musicTitle
        musicAuthor = entry.musicAuthor
        musicUrl = entry.musicUrl
        selectedImages = entry.images.indices.toSet()
        failedImages = emptySet()
        retryMap = emptyMap()
        showPlayer = false
        resultTab = 0
        recognized =
            entry.videoUrl.startsWith("http://") ||
            entry.videoUrl.startsWith("https://") ||
            entry.images.isNotEmpty()
        message = "已从历史记录恢复"
        showResult = true
    }

    // 发起一次解析（解析按钮和结果页的“重新解析”共用）
    fun startParse() {

        if (loading) {
            return
        }

        val shareLink = extractShareLink(url)

        when {

            url.isBlank() -> {
                message = "请先粘贴链接"
            }

            shareLink == null -> {
                recognized = false
                message = "没有识别到有效的抖音/B站分享链接"
            }

            else -> {

                val (linkUrl, platform) = shareLink

                loading = true
                recognized = false
                videoUrl = ""
                contentType = "video"
                imageUrls = emptyList()
                liveVideoUrls = emptyList()
                fullText = ""
                musicTitle = ""
                musicAuthor = ""
                musicUrl = ""
                selectedImages = emptySet()
                failedImages = emptySet()
                retryMap = emptyMap()
                videoViewRef?.stopPlayback()
                showPlayer = false
                message = "正在请求解析接口..."

                scope.launch {

                    try {

                        val outcome = parseShare(
                            linkUrl,
                            platform,
                            ParseApiState.value
                        )

                        val result = outcome.json

                        val code = result.optInt("code")
                        val data = result.optJSONObject("data")

                        if (code == 200 && data != null) {

                            val defaultTitle =
                                when (platform) {

                                    "bilibili" -> "B站视频"

                                    "instagram" -> "Instagram 作品"

                                    else -> "抖音视频"
                                }

                            videoTitle = cleanJsonString(
                                data.optString(
                                    "title",
                                    defaultTitle
                                )
                            ).ifBlank {
                                defaultTitle
                            }

                            // 抖音用 desc，B站用 description，两边都兜住
                            fullText = data.optString(
                                "desc",
                                ""
                            ).ifBlank {
                                data.optString(
                                    "description",
                                    ""
                                )
                            }.ifBlank {
                                videoTitle
                            }

                            // 抖音：author 对象/字符串；B站：user.name
                            val authorObject =
                                data.optJSONObject("author")

                            val userObject =
                                data.optJSONObject("user")

                            author = when {

                                authorObject != null ->
                                    authorObject.optString(
                                        "name",
                                        "未知作者"
                                    ).ifBlank {
                                        "未知作者"
                                    }

                                data.optString("author", "")
                                    .isNotBlank() ->
                                    data.optString("author", "")

                                userObject != null ->
                                    userObject.optString(
                                        "name",
                                        "未知作者"
                                    ).ifBlank {
                                        "未知作者"
                                    }

                                else -> "未知作者"
                            }

                            coverUrl = cleanJsonString(
                                data.optString(
                                    "cover",
                                    ""
                                )
                            )

                            videoUrl = cleanJsonString(
                                data.optString(
                                    "url",
                                    ""
                                )
                            )

                            contentType = data.optString(
                                "type",
                                "video"
                            )

                            val imagesArray =
                                data.optJSONArray("images")

                            val parsedImages =
                                mutableListOf<String>()

                            if (imagesArray != null) {

                                for (i in 0 until imagesArray.length()) {

                                    val img = imagesArray
                                        .optString(i, "")

                                    if (img.startsWith("http://") ||
                                        img.startsWith("https://")
                                    ) {
                                        parsedImages.add(img)
                                    }
                                }
                            }

                            imageUrls = parsedImages

                            // 动图（实况照片）：live_photo 每项是
                            // 静态图 + 一小段视频，按静态图地址配对
                            val liveArray =
                                data.optJSONArray("live_photo")

                            val liveMap =
                                mutableMapOf<String, String>()

                            if (liveArray != null) {

                                for (i in 0 until liveArray.length()) {

                                    val item = liveArray
                                        .optJSONObject(i)
                                        ?: continue

                                    val img = item.optString(
                                        "image",
                                        ""
                                    )

                                    val vid = item.optString(
                                        "video",
                                        ""
                                    )

                                    if (img.isNotBlank() &&
                                        vid.startsWith("http")
                                    ) {
                                        liveMap[img] = vid
                                    }
                                }
                            }

                            if (liveMap.isNotEmpty()) {

                                // 动图里有、图片列表里没有的补进来
                                liveMap.keys.forEach { img ->

                                    if (img !in parsedImages) {
                                        parsedImages.add(img)
                                    }
                                }

                                imageUrls = parsedImages

                                liveVideoUrls = parsedImages.map {
                                    liveMap[it] ?: ""
                                }
                            }

                            val musicObject =
                                data.optJSONObject("music")

                            musicTitle = cleanJsonString(
                                musicObject?.optString(
                                    "title",
                                    ""
                                ) ?: ""
                            )

                            musicAuthor = cleanJsonString(
                                musicObject?.optString(
                                    "author",
                                    ""
                                ) ?: ""
                            )

                            musicUrl = cleanJsonString(
                                musicObject?.optString(
                                    "url",
                                    ""
                                ) ?: ""
                            )

                            val hasVideo =
                                videoUrl.startsWith("http://") ||
                                videoUrl.startsWith("https://")

                            val hasImages =
                                parsedImages.isNotEmpty()

                            recognized = hasVideo || hasImages

                            val liveCount = liveVideoUrls.count {
                                it.isNotBlank()
                            }

                            message = when {

                                hasVideo ->
                                    "解析成功，可以下载视频"

                                liveCount > 0 ->
                                    "解析成功，动图作品：共 ${parsedImages.size} 张，其中 $liveCount 张是动图"

                                contentType == "image" && hasImages ->
                                    "解析成功，这是图文图集，共 ${parsedImages.size} 张图片"

                                hasImages ->
                                    "解析成功，共 ${parsedImages.size} 张图片可下载"

                                else ->
                                    "解析成功，但没有获取到可下载的内容"
                            }

                            if (outcome.notice.isNotBlank()) {
                                message +=
                                    "（${outcome.notice}）"
                            }

                            if (recognized) {

                                haptic.performHapticFeedback(
                                    HapticFeedbackType.LongPress
                                )

                                HistoryStore.add(
                                    context,
                                    ParseHistoryEntry(
                                        sourceUrl = linkUrl,
                                        type = contentType,
                                        title = videoTitle,
                                        desc = fullText,
                                        author = author,
                                        cover = coverUrl,
                                        videoUrl = videoUrl,
                                        images = parsedImages,
                                        liveVideos = liveVideoUrls,
                                        musicTitle = musicTitle,
                                        musicAuthor = musicAuthor,
                                        musicUrl = musicUrl,
                                        time = System.currentTimeMillis(),
                                        platform = platform
                                    )
                                )

                                historyEntries =
                                    HistoryStore.load(context)

                                // 解析成功：图片默认全选，自动进入结果页
                                selectedImages =
                                    parsedImages.indices.toSet()
                                resultTab = 0
                                showResult = true
                            }

                        } else {

                            message =
                                "接口返回错误：${result.optString("msg", "未知错误")}（code=$code）"
                        }

                    } catch (e: Exception) {

                        message =
                            "解析失败：${e.message ?: "未知错误"}"

                    } finally {

                        loading = false
                    }
                }
            }
        }
    }

// 接收其他应用分享的内容
LaunchedEffect(sharedText) {

if (sharedText.isNotBlank()) {

url = sharedText
recognized = false
videoUrl = ""
message = "已接收分享内容，请点击解析"
}
}

// 进入页面时加载解析历史
LaunchedEffect(Unit) {

historyEntries = HistoryStore.load(context)
}

// 离开解析页时停掉预览播放，避免后台继续出声
DisposableEffect(Unit) {

onDispose {
videoViewRef?.stopPlayback()
}
}

// 自动识别剪贴板（设置中开启后，进入解析页时检测一次）
LaunchedEffect(Unit) {

if (sharedText.isBlank() &&
SettingsStore.autoClipboard(context)
) {

val clipboard =
context.getSystemService(
Context.CLIPBOARD_SERVICE
) as? ClipboardManager

val clipText = clipboard?.primaryClip
?.getItemAt(0)
?.coerceToText(context)
?.toString()
.orEmpty()

if (clipText.isNotBlank() &&
clipText!= url &&
extractShareLink(clipText)!= null
) {

url = clipText
recognized = false
videoUrl = ""
message = "已自动识别剪贴板中的抖音/B站链接，点击解析即可"
}
}
}

// 输入页与结果页之间横向平移切换
AnimatedContent(
targetState = showResult,
transitionSpec = {

if (targetState) {

slideIntoContainer(
AnimatedContentTransitionScope.SlideDirection.Left,
tween(durationMillis = 300)
) togetherWith slideOutOfContainer(
AnimatedContentTransitionScope.SlideDirection.Left,
tween(durationMillis = 300)
)

} else {

slideIntoContainer(
AnimatedContentTransitionScope.SlideDirection.Right,
tween(durationMillis = 300)
) togetherWith slideOutOfContainer(
AnimatedContentTransitionScope.SlideDirection.Right,
tween(durationMillis = 300)
)
}
},
label = "result_slide"
) { resultShown ->

if (resultShown) {

// ================= 解析结果页 =================
Column(
modifier = Modifier.fillMaxSize()
) {

Row(
verticalAlignment = Alignment.CenterVertically
) {

TextButton(
onClick = {
videoViewRef?.stopPlayback()
showPlayer = false
showResult = false
}
) {
Text("‹ 返回")
}

Text(
"解析结果",
color = TextMain,
fontSize = 20.sp,
modifier = Modifier.weight(1f)
)

TextButton(
onClick = {
startParse()
},
enabled =!loading
) {
Text(
if (loading) {
"解析中…"
} else {
"重新解析"
}
)
}
}

Text(
videoTitle,
color = TextMain,
fontSize = 16.sp,
maxLines = 2,
overflow = TextOverflow.Ellipsis
)

Spacer(Modifier.height(4.dp))

Text(
"作者：$author",
color = TextMuted,
fontSize = 13.sp
)

Text(
message,
color = if (recognized) {
AccentColorState.value
} else {
TextMuted
},
fontSize = 12.sp
)

Spacer(Modifier.height(10.dp))

val tabTitles = mutableListOf<String>()

if (videoUrl.startsWith("http://") ||
videoUrl.startsWith("https://")
) {
tabTitles.add("视频下载")
}

if (imageUrls.isNotEmpty()) {
tabTitles.add("图片下载")
}

if (musicUrl.startsWith("http://") ||
musicUrl.startsWith("https://")
) {
tabTitles.add("音乐下载")
}

tabTitles.add("复制文案")

val currentTab = resultTab.coerceIn(
0,
tabTitles.size - 1
)

val currentTitle = tabTitles[currentTab]

TabRow(
selectedTabIndex = currentTab,
containerColor = Color.Transparent,
contentColor = AccentColorState.value
) {

tabTitles.forEachIndexed { index, title ->

Tab(
selected = index == currentTab,
onClick = {
resultTab = index
},
text = {
Text(
title,
fontSize = 13.sp
)
}
)
}
}

Column(
modifier = Modifier
.weight(1f)
.verticalScroll(rememberScrollState())
) {

when (currentTitle) {

"视频下载" -> {

Spacer(Modifier.height(14.dp))

if (showPlayer) {

AndroidView(
factory = { ctx ->

VideoView(ctx).apply {

val uri = Uri.parse(videoUrl)

if (Build.VERSION.SDK_INT >= 26) {

setVideoURI(
uri,
mapOf(
"User-Agent" to "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120.0.0.0 Mobile Safari/537.36",
"Referer" to "https://www.douyin.com/"
)
)

} else {

setVideoURI(uri)
}

setOnPreparedListener { player ->
player.start()
}

setOnClickListener { view ->

val vv = view as VideoView

if (vv.isPlaying) {
vv.pause()
} else {
vv.start()
}
}

videoViewRef = this
}
},
modifier = Modifier
.fillMaxWidth()
.aspectRatio(16f / 9f)
.background(Color.Black)
)

Spacer(Modifier.height(8.dp))

OutlinedButton(
modifier = Modifier.fillMaxWidth(),
onClick = {
videoViewRef?.stopPlayback()
showPlayer = false
}
) {
Text("关闭预览（点画面可暂停/继续）")
}

} else if (coverUrl.isNotBlank()) {

AuthedAsyncImage(
url = coverUrl,
contentDescription = "视频封面",
contentScale = ContentScale.Crop,
modifier = Modifier
.fillMaxWidth()
.aspectRatio(16f / 9f)
.clip(RoundedCornerShape(12.dp))
.background(Color(0xFF2A332C))
.clickable {
showPlayer = true
}
)

Spacer(Modifier.height(6.dp))

Text(
"点封面播放预览",
color = TextMuted,
fontSize = 12.sp
)

} else {

Text(
"未获取到封面",
color = TextMuted,
fontSize = 12.sp
)
}

Spacer(Modifier.height(12.dp))

GreenButton(
text = "下载视频",
onClick = {

downloadVideo(
context = context,
videoUrl = videoUrl,
title = videoTitle
)
}
)

if (coverUrl.isNotBlank()) {

Spacer(Modifier.height(8.dp))

OutlinedButton(
modifier = Modifier.fillMaxWidth(),
onClick = {

downloadCover(
context = context,
coverUrl = coverUrl,
title = videoTitle
)
}
) {
Text("保存封面")
}
}
}

"图片下载" -> {

Spacer(Modifier.height(14.dp))

Text(
if (liveVideoUrls.any { it.isNotBlank() }) {
"共 ${imageUrls.size} 张（${liveVideoUrls.count { it.isNotBlank() }} 张动图）· 点图看大图，点右上角圆圈勾选"
} else {
"共 ${imageUrls.size} 张 · 点图看大图，点右上角圆圈勾选"
},
color = TextMuted,
fontSize = 12.sp
)

// 正方形预览、每行两张的网格
imageUrls.indices.chunked(2).forEach { rowIndices ->

Spacer(Modifier.height(8.dp))

Row(
horizontalArrangement =
Arrangement.spacedBy(8.dp)
) {

rowIndices.forEach { index ->

Box(
modifier = Modifier
.weight(1f)
.aspectRatio(1f)
.clip(RoundedCornerShape(12.dp))
.background(Color(0xFF2A332C))
.clickable {

if (index in failedImages) {

failedImages =
failedImages - index

retryMap = retryMap +
(index to ((retryMap[index]?: 0) + 1))

} else {

viewerIndex = index
}
}
) {

key(index, retryMap[index]?: 0) {

AuthedAsyncImage(
url = imageUrls[index],
contentDescription = "第 ${index + 1} 张图片",
contentScale = ContentScale.Crop,
modifier = Modifier.fillMaxSize(),
onError = {
failedImages =
failedImages + index
}
)
}

if (index in failedImages) {

Text(
"加载失败\n点图重试",
color = Color.White,
fontSize = 12.sp,
modifier = Modifier
.align(Alignment.Center)
)
}

// 动图标记（左上角小角标）
if (liveVideoUrls.getOrNull(index)
?.isNotBlank() == true
) {

Box(
modifier = Modifier
.align(Alignment.TopStart)
.padding(6.dp)
.background(
Color.Black.copy(alpha = 0.55f),
RoundedCornerShape(6.dp)
)
.padding(
horizontal = 6.dp,
vertical = 2.dp
)
) {

Text(
"动图",
color = Color.White,
fontSize = 10.sp
)
}
}

// 右上角勾选圈（常显）
Box(
modifier = Modifier
.align(Alignment.TopEnd)
.padding(6.dp)
.size(24.dp)
.background(
if (index in selectedImages) {
AccentColorState.value
} else {
Color.White.copy(alpha = 0.85f)
},
CircleShape
)
.clickable {

selectedImages =
if (index in selectedImages) {
selectedImages - index
} else {
selectedImages + index
}
},
contentAlignment = Alignment.Center
) {

if (index in selectedImages) {

Text(
"✓",
color = Color.Black,
fontSize = 14.sp
)
}
}

// 底部保存条：普通图是“保存本图”；动图左右各半，
// 左存静态图、右存动图（视频部分）
if (liveVideoUrls.getOrNull(index)
?.isNotBlank() == true
) {

Row(
modifier = Modifier
.align(Alignment.BottomCenter)
.fillMaxWidth()
) {

Box(
modifier = Modifier
.weight(1f)
.background(
Color.Black.copy(alpha = 0.45f)
)
.clickable {

downloadImages(
context = context,
imageUrls = imageUrls,
title = videoTitle,
onlyIndices = setOf(index)
)
}
.padding(vertical = 6.dp),
contentAlignment = Alignment.Center
) {

Text(
"静态图",
color = Color.White,
fontSize = 12.sp
)
}

Box(
modifier = Modifier
.weight(1f)
.background(
AccentColorState.value.copy(
alpha = 0.75f
)
)
.clickable {

downloadLiveVideos(
context = context,
items = listOf(
index to
liveVideoUrls[index]
),
title = videoTitle,
total = imageUrls.size
)
}
.padding(vertical = 6.dp),
contentAlignment = Alignment.Center
) {

Text(
"保存动图",
color = Color.White,
fontSize = 12.sp
)
}
}

} else {

Box(
modifier = Modifier
.align(Alignment.BottomCenter)
.fillMaxWidth()
.background(
Color.Black.copy(alpha = 0.45f)
)
.clickable {

downloadImages(
context = context,
imageUrls = imageUrls,
title = videoTitle,
onlyIndices = setOf(index)
)
}
.padding(vertical = 6.dp),
contentAlignment = Alignment.Center
) {

Text(
"保存本图",
color = Color.White,
fontSize = 12.sp
)
}
}
}
}

if (rowIndices.size == 1) {

Spacer(Modifier.weight(1f))
}
}
}
}

"音乐下载" -> {

Spacer(Modifier.height(14.dp))

Text(
"歌曲：${musicTitle.ifBlank { "未知音乐"}}",
color = TextMain,
fontSize = 15.sp
)

Spacer(Modifier.height(6.dp))

Text(
"歌手：${musicAuthor.ifBlank { "未知"}}",
color = TextMuted,
fontSize = 13.sp
)

Spacer(Modifier.height(14.dp))

GreenButton(
text = "下载音乐",
onClick = {

downloadMusic(
context = context,
musicUrl = musicUrl,
musicTitle = musicTitle,
workTitle = videoTitle
)
}
)
}

else -> {

// 复制文案：全文只在这里看和复制
Spacer(Modifier.height(14.dp))

SelectionContainer {

Text(
fullText.ifBlank { videoTitle},
color = TextMain,
fontSize = 14.sp
)
}

Spacer(Modifier.height(14.dp))

GreenButton(
text = "复制全文",
onClick = {

val clipboard =
context.getSystemService(
Context.CLIPBOARD_SERVICE
) as ClipboardManager

clipboard.setPrimaryClip(
ClipData.newPlainText(
"VideoX 文案",
fullText.ifBlank { videoTitle}
)
)

Toast.makeText(
context,
"文案已复制",
Toast.LENGTH_SHORT
).show()
}
)
}
}

Spacer(Modifier.height(16.dp))
}

// 图片标签页的底部固定栏
if (currentTitle == "图片下载") {

Row(
modifier = Modifier
.fillMaxWidth()
.padding(vertical = 8.dp),
verticalAlignment = Alignment.CenterVertically
) {

OutlinedButton(
onClick = {

selectedImages =
if (selectedImages.size == imageUrls.size) {
emptySet()
} else {
imageUrls.indices.toSet()
}
}
) {
Text(
if (selectedImages.size == imageUrls.size) {
"取消全选"
} else {
"全选"
}
)
}

Spacer(Modifier.width(8.dp))

Button(
onClick = {

if (selectedImages.isEmpty()) {

// 复用 downloadImages 的未勾选提示
downloadImages(
context = context,
imageUrls = imageUrls,
title = videoTitle,
onlyIndices = emptySet()
)

} else {

// 勾选里分开处理：普通图批量下图片，
// 动图下它们的视频部分
val stillSelected = selectedImages
.filter {
liveVideoUrls.getOrNull(it)
.isNullOrBlank()
}
.toSet()

val liveSelected = selectedImages
.filter {
!liveVideoUrls.getOrNull(it)
.isNullOrBlank()
}

if (stillSelected.isNotEmpty()) {

downloadImages(
context = context,
imageUrls = imageUrls,
title = videoTitle,
onlyIndices = stillSelected
)
}

if (liveSelected.isNotEmpty()) {

downloadLiveVideos(
context = context,
items = liveSelected.map {
it to liveVideoUrls[it]
},
title = videoTitle,
total = imageUrls.size
)
}
}
},
modifier = Modifier
.weight(1f)
.height(52.dp),
shape = RoundedCornerShape(18.dp),
colors = ButtonDefaults.buttonColors(
containerColor = AccentColorState.value
)
) {

Text(
"保存全部图片（${selectedImages.size}/${imageUrls.size}）",
color = Color(0xFF102017),
fontSize = 16.sp
)
}
}
}
}

} else {

// ================= 输入页 =================
Column(
modifier = Modifier
.fillMaxSize()
.verticalScroll(rememberScrollState())
) {

Text(
"VideoX",
color = AccentColorState.value,
fontSize = 32.sp
)

Text(
"媒体下载助手",
color = TextMuted,
fontSize = 14.sp
)

Spacer(Modifier.height(24.dp))

RoundedPanel {

Text(
"链接",
color = TextMain,
fontSize = 20.sp
)

Spacer(Modifier.height(12.dp))

OutlinedTextField(
value = url,
onValueChange = {
url = it
message = "等待解析"
recognized = false
videoTitle = ""
fullText = ""
author = ""
coverUrl = ""
videoUrl = ""
contentType = "video"
imageUrls = emptyList()
liveVideoUrls = emptyList()
musicTitle = ""
musicAuthor = ""
musicUrl = ""
selectedImages = emptySet()
failedImages = emptySet()
retryMap = emptyMap()
videoViewRef?.stopPlayback()
showPlayer = false
},
modifier = Modifier.fillMaxWidth(),
textStyle = TextStyle(fontSize = 15.sp),
placeholder = {
Text(
"粘贴抖音/B站/Instagram 分享文案或链接",
fontSize = 14.sp
)
},
trailingIcon = {

// 输入非空时在尾部显示清除按钮，只清输入框，不动结果页
if (url.isNotEmpty()) {

IconButton(
onClick = {
url = ""
}
) {
Icon(
imageVector = Icons.Filled.Clear,
contentDescription = "清空输入"
)
}
}
},
minLines = 3,
shape = RoundedCornerShape(20.dp),
colors = OutlinedTextFieldDefaults.colors(
focusedTextColor = TextMain,
unfocusedTextColor = TextMain,
focusedBorderColor = AccentColorState.value,
unfocusedBorderColor = Color(0xFF46534A),
focusedPlaceholderColor = TextMuted,
unfocusedPlaceholderColor = TextMuted,
cursorColor = AccentColorState.value
)
)

// 解析前验链接：输入非空但识别不到支持的链接时，即时红字提醒（空输入不提醒）
if (url.isNotBlank() && extractShareLink(url) == null) {

Spacer(Modifier.height(6.dp))

Text(
"没识别到支持的链接（抖音/B站/Instagram）",
color = Color(0xFFD32F2F),
fontSize = 12.sp
)
}

Spacer(Modifier.height(12.dp))

// 粘贴与开始解析并排一行
Row(
horizontalArrangement = Arrangement.spacedBy(8.dp)
) {

Button(
modifier = Modifier
.weight(1f)
.height(52.dp),
shape = RoundedCornerShape(18.dp),
onClick = {

val clipboard =
context.getSystemService(
Context.CLIPBOARD_SERVICE
) as ClipboardManager

url = clipboard.primaryClip
?.getItemAt(0)
?.coerceToText(context)
?.toString()
.orEmpty()

recognized = false
videoUrl = ""

message = if (url.isBlank()) {
"剪贴板没有文字"
} else {
"已读取剪贴板"
}
}
) {
Text("粘贴")
}

Box(
modifier = Modifier.weight(1f)
) {

GreenButton(
text = if (loading) {
"正在解析..."
} else {
"开始解析"
},
onClick = {
startParse()
}
)
}
}

Spacer(Modifier.height(12.dp))

Text(
message,
color = if (recognized) {
AccentColorState.value
} else {
TextMuted
},
fontSize = 14.sp
)
}

Spacer(Modifier.height(18.dp))

// 解析历史（没有记录时显示空状态）
RoundedPanel {

if (historyEntries.isEmpty()) {

Text(
"解析历史",
color = TextMain,
fontSize = 18.sp
)

Spacer(Modifier.height(8.dp))

Text(
"暂无解析历史",
color = TextMuted,
fontSize = 13.sp
)

Text(
"解析成功的内容会自动存到这里，点一条就能恢复，不用重新解析",
color = TextMuted,
fontSize = 12.sp
)

} else {

Row(
verticalAlignment = Alignment.CenterVertically
) {

Text(
"解析历史",
color = TextMain,
fontSize = 18.sp,
modifier = Modifier.weight(1f)
)

TextButton(
onClick = {

HistoryStore.clear(context)
historyEntries = emptyList()
}
) {
Text("清空")
}
}

Spacer(Modifier.height(8.dp))

historyEntries.forEach { entry ->

Row(
modifier = Modifier.fillMaxWidth(),
verticalAlignment = Alignment.CenterVertically
) {

Column(
modifier = Modifier
.weight(1f)
.clickable {
restoreFromHistory(entry)
}
) {

Row(
verticalAlignment = Alignment.CenterVertically
) {

// 平台小标签（抖音 / B站）
Box(
modifier = Modifier
.background(
AccentColorState.value.copy(alpha = 0.16f),
RoundedCornerShape(6.dp)
)
.padding(
horizontal = 6.dp,
vertical = 2.dp
)
) {

Text(
if (entry.platform == "bilibili") {
"B站"
} else if (entry.platform == "instagram") {
"Instagram"
} else {
"抖音"
},
color = AccentColorState.value,
fontSize = 10.sp
)
}

Spacer(Modifier.width(8.dp))

Text(
(if (entry.type == "image") {
""
} else {
""
}) + entry.title.ifBlank { "无标题"},
color = TextMain,
fontSize = 14.sp,
maxLines = 2,
modifier = Modifier.weight(1f)
)
}

Text(
SimpleDateFormat(
"MM-dd HH:mm",
Locale.getDefault()
).format(Date(entry.time)) +
" · " + entry.author.ifBlank { "未知作者"} +
if (entry.type == "image") {
" · ${entry.images.size} 张图"
} else {
""
},
color = TextMuted,
fontSize = 12.sp
)
}

// 单条删除（只删这一条，不影响其他记录）
IconButton(
onClick = {
HistoryStore.remove(context, entry)
historyEntries = HistoryStore.load(context)
}
) {
Icon(
imageVector = Icons.Filled.Clear,
contentDescription = "删除这条历史",
modifier = Modifier.size(18.dp),
tint = TextMuted
)
}
}

Spacer(Modifier.height(10.dp))
}

Text(
"点任意一条即可恢复当时的解析结果，不用重新解析",
color = TextMuted,
fontSize = 12.sp
)
}
}

Spacer(Modifier.height(18.dp))

Text(
"VideoX · Android",
color = TextMuted,
fontSize = 12.sp,
modifier = Modifier.align(
Alignment.CenterHorizontally
)
)

Spacer(Modifier.height(16.dp))
}
}
}

// 图集大图查看（点任意一张图打开，点画面关闭；动图会循环播放它的视频部分）
if (viewerIndex in imageUrls.indices) {

val viewerLiveUrl = liveVideoUrls
.getOrNull(viewerIndex)
.orEmpty()

Dialog(
onDismissRequest = {
viewerIndex = -1
}
) {

Box(
modifier = Modifier
.fillMaxSize()
.background(Color.Black)
.clickable {
viewerIndex = -1
}
) {

if (viewerLiveUrl.isNotBlank()) {

AndroidView(
factory = { ctx ->

VideoView(ctx).apply {

if (Build.VERSION.SDK_INT >= 26) {

setVideoURI(
Uri.parse(viewerLiveUrl),
mapOf(
"User-Agent" to "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120.0.0.0 Mobile Safari/537.36",
"Referer" to "https://www.douyin.com/"
)
)

} else {

setVideoURI(Uri.parse(viewerLiveUrl))
}

setOnPreparedListener { player ->
player.isLooping = true
player.start()
}
}
},
onRelease = { view ->
view.stopPlayback()
},
modifier = Modifier.fillMaxSize()
)

Text(
"动图 ${viewerIndex + 1} / 共 ${imageUrls.size} 张",
color = Color.White,
fontSize = 13.sp,
modifier = Modifier
.align(Alignment.TopCenter)
.padding(16.dp)
)

Row(
modifier = Modifier
.align(Alignment.BottomCenter)
.padding(16.dp),
horizontalArrangement =
Arrangement.spacedBy(8.dp)
) {

Button(
onClick = {

downloadImages(
context = context,
imageUrls = imageUrls,
title = videoTitle,
onlyIndices = setOf(viewerIndex)
)
}
) {
Text("保存静态图")
}

Button(
onClick = {

val stillUrl = imageUrls[viewerIndex]

scope.launch {

Toast.makeText(
context,
"正在合成动态照片...",
Toast.LENGTH_SHORT
).show()

val resultMessage = saveMotionPhoto(
context = context,
imageUrl = stillUrl,
videoUrl = viewerLiveUrl,
title = videoTitle
)

Toast.makeText(
context,
resultMessage,
Toast.LENGTH_LONG
).show()
}
}
) {
Text("存为动态照片")
}
}

} else {

AuthedAsyncImage(
url = imageUrls[viewerIndex],
contentDescription = "第 ${viewerIndex + 1} 张图片大图",
contentScale = ContentScale.Fit,
modifier = Modifier.fillMaxSize()
)

Text(
"第 ${viewerIndex + 1} 张 / 共 ${imageUrls.size} 张 · 点任意处关闭",
color = Color.White,
fontSize = 13.sp,
modifier = Modifier
.align(Alignment.BottomCenter)
.padding(16.dp)
)
}
}
}
}
}

// 提取受支持平台的分享链接并判定平台：返回 (链接, 平台标识)
// 平台标识：douyin = 抖音，bilibili = B站，instagram = Instagram
fun extractShareLink(input: String): Pair<String, String>? {

    val douyinRegex = Regex(
        """https?://(?:v\.douyin\.com|www\.douyin\.com|douyin\.com|www\.iesdouyin\.com|iesdouyin\.com)/[^\s，。]+""",
        RegexOption.IGNORE_CASE
    )

    val douyinUrl = douyinRegex.find(input)
        ?.value
        ?.trimEnd('.', ',', '，', '。', ')', '）')

    if (douyinUrl != null) {
        return douyinUrl to "douyin"
    }

    val bilibiliRegex = Regex(
        """https?://(?:b23\.tv|www\.bilibili\.com/video|m\.bilibili\.com/video|bilibili\.com/video)/[^\s，。]+""",
        RegexOption.IGNORE_CASE
    )

    val bilibiliUrl = bilibiliRegex.find(input)
        ?.value
        ?.trimEnd('.', ',', '，', '。', ')', '）')

    if (bilibiliUrl != null) {
        return bilibiliUrl to "bilibili"
    }

    val instagramRegex = Regex(
        """https?://(?:www\.)?instagram\.com/(?:p|reel|reels|tv)/[^\s，。]+""",
        RegexOption.IGNORE_CASE
    )

    val instagramUrl = instagramRegex.find(input)
        ?.value
        ?.trimEnd('.', ',', '，', '。', ')', '）')

    if (instagramUrl != null) {
        return instagramUrl to "instagram"
    }

    return null
}

// 一次解析的结果：统一格式的 JSON + 实际用上的接口编号
// + 给界面的附加提示（自动换了接口时说明换到了哪一家）
data class ParseOutcome(
    val json: JSONObject,
    val apiUsed: Int,
    val notice: String = ""
)

// 请求解析接口（2026-11-06 逐家实测，2026-11-09 改为自动换接口）：
// 接口二 bugpk：抖音/B站/动图/图文笔记全支持；2026-12-15 实测最快（约 3s），
// 提为首选兼默认
// 接口三 wind-video：仅抖音，动图全支持；同日实测普通视频约 2s、
// 动图帖约 7s，作次选（个人演示站有限流，不放首选高频打）
// 接口一 odysphere：抖音/B站/动图全支持，不支持抖音图文笔记（note）；
// 同日实测明显变慢（5.6-17.9s），降为兜底
// 接口四 dytool：仅抖音，动图只给静态图；同日实测最慢约 19s，放最后兜底
// 原接口三 xingzhige 已失效（源异常），v1.3.4 下线，编号 3 改指 wind-video
// 形态（用户 2026-11-09 定）：每条链接自动选接口——用户选定的接口第一顺位，
// 失败（报错、网络异常、或返回空壳）自动顺延到下一个接口重试，不再手动切换。
suspend fun parseShare(
    inputUrl: String,
    platform: String,
    apiId: Int
): ParseOutcome {

    // Instagram 走独立接口（见 parseInstagram），不参与四个接口的轮换
    if (platform == "instagram") {

        return parseInstagram(inputUrl, apiId)
    }

    val encodedUrl = URLEncoder.encode(
        inputUrl.trim(),
        "UTF-8"
    )

    val endpoint = if (platform == "bilibili") {
        "bilibili"
    } else {
        "douyin"
    }

    // 候选顺序：选定接口第一顺位，其余按二→三→一→四补齐；
    // 接口三、四仅抖音，B 站候选只有二、一
    val allApis =
        if (platform == "bilibili") {
            listOf(
                SettingsStore.PARSE_API_2,
                SettingsStore.PARSE_API_1
            )
        } else {
            listOf(
                SettingsStore.PARSE_API_2,
                SettingsStore.PARSE_API_3,
                SettingsStore.PARSE_API_1,
                SettingsStore.PARSE_API_4
            )
        }

    val candidates =
        listOf(apiId).filter { it in allApis } +
                allApis.filter { it != apiId }

    var lastJson: JSONObject? = null
    var lastError: Exception? = null

    for (candidate in candidates) {

        try {

            val json = fetchParseForApi(
                candidate,
                endpoint,
                encodedUrl,
                inputUrl.trim()
            )

            if (isParseSuccess(json)) {

                val notice = when {

                    candidate != candidates.first() ->
                        "接口${apiName(candidates.first())}解析失败，已自动切换接口${apiName(candidate)}"

                    apiId !in allApis ->
                        "接口${apiName(apiId)}不支持 B 站，已自动用接口${apiName(candidate)}解析"

                    else -> ""
                }

                return ParseOutcome(json, candidate, notice)
            }

            lastJson = json

        } catch (e: Exception) {

            lastError = e
        }
    }

    // 全部接口都失败：有错误 JSON 就透传最后一个（界面显示其 msg/code），
    // 否则把最后一个网络异常抛出去由界面提示
    if (lastJson != null) {

        return ParseOutcome(lastJson, candidates.last())
    }

    throw lastError ?: Exception("所有解析接口都请求失败")
}

// Instagram 解析（2026-11-25 实测）：现有四个接口都不支持 IG，
// 官方网页接口未登录已被封；可用的是 anon-tweet 的公开只读接口
// GET https://anon-tweet.chilfish.top/api/ig/get/{shortcode}
// 返回 JSON 数组：帖子对象含 username/fullname/description/avatar_url，
// media[] 每项含 type（video/photo）、video_url、display_url；
// 帖子不存在/私密/被删时返回空数组 []。
// 这里适配成与接口一相同的统一结构再交给界面。
private suspend fun parseInstagram(
    inputUrl: String,
    apiId: Int
): ParseOutcome {

    val shortcode = Regex(
        """(?:p|reel|reels|tv)/([A-Za-z0-9_-]+)"""
    ).find(inputUrl)?.groupValues?.get(1)

    if (shortcode == null) {

        return ParseOutcome(
            JSONObject()
                .put("code", 400)
                .put("msg", "链接里没找到 Instagram 帖子编号"),
            apiId
        )
    }

    val posts = fetchInstagramPosts(shortcode)

    val post = posts.optJSONObject(0)

    if (post == null) {

        return ParseOutcome(
            JSONObject()
                .put("code", 404)
                .put("msg", "解析失败：帖子不存在、已删除，或是私密账号的帖子"),
            apiId
        )
    }

    val media = post.optJSONArray("media")

    var firstVideoUrl = ""

    var firstVideoCover = ""

    val images = JSONArray()

    if (media != null) {

        for (i in 0 until media.length()) {

            val item = media.optJSONObject(i) ?: continue

            val displayUrl = item.optString("display_url", "")

            val videoUrl = item.optString("video_url", "")

            if (item.optString("type", "") == "video" &&
                videoUrl.startsWith("http")
            ) {

                if (firstVideoUrl.isEmpty()) {

                    firstVideoUrl = videoUrl

                    firstVideoCover = displayUrl
                }
                // 轮播里第二个起的视频暂不收（结果页只有一个视频位）

            } else if (displayUrl.startsWith("http")) {

                images.put(displayUrl)
            }
        }
    }

    if (firstVideoUrl.isEmpty() && images.length() == 0) {

        return ParseOutcome(
            JSONObject()
                .put("code", 404)
                .put("msg", "解析失败：没有拿到可下载的图片或视频"),
            apiId
        )
    }

    val caption = post.optString("description", "")

    val data = JSONObject()

    data.put(
        "type",
        if (firstVideoUrl.isNotEmpty()) { "video" } else { "image" }
    )

    data.put("url", firstVideoUrl)

    data.put(
        "cover",
        firstVideoCover.ifEmpty {
            if (images.length() > 0) { images.optString(0, "") } else { "" }
        }
    )

    data.put("images", images)

    data.put(
        "title",
        caption.lineSequence().firstOrNull()?.take(60) ?: ""
    )

    data.put("desc", caption)

    data.put(
        "author",
        JSONObject()
            .put(
                "name",
                post.optString("fullname", "")
                    .ifBlank { post.optString("username", "") }
            )
            .put("avatar", post.optString("avatar_url", ""))
    )

    return ParseOutcome(
        JSONObject()
            .put("code", 200)
            .put("data", data),
        apiId
    )
}

// 请求 anon-tweet 的 IG 接口，返回帖子数组（网络失败抛异常，由界面统一提示）
private suspend fun fetchInstagramPosts(
    shortcode: String
): JSONArray {

    return withContext(Dispatchers.IO) {

        val connection = URL(
            "https://anon-tweet.chilfish.top/api/ig/get/$shortcode"
        ).openConnection() as HttpURLConnection

        try {

            connection.requestMethod = "GET"
            connection.connectTimeout = 20000
            connection.readTimeout = 30000

            connection.setRequestProperty(
                "User-Agent",
                "Mozilla/5.0"
            )

            connection.setRequestProperty(
                "Accept",
                "application/json"
            )

            val status = connection.responseCode

            val stream = if (status in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val response = stream
                ?.bufferedReader()
                ?.use { it.readText() }
                ?: throw Exception(
                    "服务器没有返回内容，HTTP $status"
                )

            if (status !in 200..299) {

                throw Exception(
                    "接口 HTTP $status：${response.take(300)}"
                )
            }

            val cleanResponse = response
                .removePrefix("﻿")
                .trim()

            if (!cleanResponse.startsWith("[")) {

                throw Exception(
                    "接口返回的不是 JSON 数组：${cleanResponse.take(200)}"
                )
            }

            JSONArray(cleanResponse)

        } finally {

            connection.disconnect()
        }
    }
}

// 单个接口的请求分发（原 parseShare 的分发逻辑）
// 接口一、二是 GET 带 url 参数（用 encodedUrl）；接口三、四是 POST，
// 请求体里放原始链接（用 rawUrl）
private suspend fun fetchParseForApi(
    apiId: Int,
    endpoint: String,
    encodedUrl: String,
    rawUrl: String
): JSONObject {

    return when (apiId) {

        SettingsStore.PARSE_API_2 -> fetchParseJson(
            "https://api.bugpk.com/api/$endpoint?url=$encodedUrl"
        )

        // 接口三 wind-video：POST form，须带 Origin 头（无 Origin 曾被断）
        SettingsStore.PARSE_API_3 -> adaptWind(
            fetchParseJsonPost(
                apiUrl = "https://api.wind-video.ccwu.cc/api/parse",
                body = "url=$encodedUrl",
                contentType = "application/x-www-form-urlencoded",
                origin = "https://wind-video.ccwu.cc"
            )
        )

        // 接口四 dytool：POST JSON，链接放 text 字段
        SettingsStore.PARSE_API_4 -> adaptDytool(
            fetchParseJsonPost(
                apiUrl = "https://dytool.cc.cd/api/parse?full=1",
                body = JSONObject()
                    .put("text", rawUrl)
                    .toString(),
                contentType = "application/json"
            )
        )

        else -> fetchParseJson(
            "https://api.odysphere.tech/jiexi/$endpoint?url=$encodedUrl"
        )
    }
}

// 接口三 wind-video（2026-12-15 实测）：仅抖音，动图全支持，返回结构不同需适配
// 成功：{success:true, data:{mediaType:"video"/"image", videoUrl, title,
// author（字符串）, cover, musicUrl, musicTitle,
// images:[{url, livePhotoUrl}]}}
private fun adaptWind(raw: JSONObject): JSONObject {

    if (!raw.optBoolean("success", false)) {

        return JSONObject()
            .put("code", -1)
            .put(
                "msg",
                raw.optString("message", "")
                    .ifBlank { raw.optString("msg", "") }
                    .ifBlank { "接口三解析失败" }
            )
    }

    val data = raw.optJSONObject("data")
        ?: return JSONObject()
            .put("code", -1)
            .put("msg", "接口三返回数据为空")

    val images = JSONArray()

    val livePhoto = JSONArray()

    val rawImages = data.optJSONArray("images")

    if (rawImages != null) {

        for (i in 0 until rawImages.length()) {

            val item = rawImages.optJSONObject(i) ?: continue

            val img = cleanJsonString(item.optString("url", ""))

            if (!img.startsWith("http")) {
                continue
            }

            images.put(img)

            val live = cleanJsonString(
                item.optString("livePhotoUrl", "")
            )

            if (live.startsWith("http")) {

                livePhoto.put(
                    JSONObject()
                        .put("image", img)
                        .put("video", live)
                )
            }
        }
    }

    var videoUrl = cleanJsonString(data.optString("videoUrl", ""))

    if (!videoUrl.startsWith("http")) {

        // 主直链缺失时用备选直链的第一条
        val alternatives = data.optJSONArray("videoUrlAlternatives")

        if (alternatives != null && alternatives.length() > 0) {

            videoUrl = cleanJsonString(alternatives.optString(0, ""))
        }
    }

    val adapted = JSONObject()

    adapted.put("title", data.optString("title", ""))

    adapted.put("desc", data.optString("title", ""))

    adapted.put(
        "author",
        JSONObject().put("name", data.optString("author", ""))
    )

    adapted.put("cover", data.optString("cover", ""))

    adapted.put("url", videoUrl)

    adapted.put(
        "type",
        when {

            videoUrl.startsWith("http") -> "video"

            livePhoto.length() > 0 -> "live"

            else -> "image"
        }
    )

    adapted.put("images", images)

    adapted.put("live_photo", livePhoto)

    val musicUrl = cleanJsonString(data.optString("musicUrl", ""))

    if (musicUrl.isNotBlank()) {

        adapted.put(
            "music",
            JSONObject()
                .put("title", data.optString("musicTitle", ""))
                .put("author", "")
                .put("url", musicUrl)
        )
    }

    return JSONObject()
        .put("code", 200)
        .put("data", adapted)
}

// 接口四 dytool（2026-12-15 实测）：仅抖音，动图只给静态图，返回结构不同需适配
// 成功：{data:{type:"video"/"images", desc, author:{nickname, avatar},
// cover:{url}, music:{title, author, url},
// video:{default_url, qualities:[{url, watermark}]}, images:[{url}]}}
// 注意图文/动图帖的 video.default_url 装的是音乐直链，不能当视频用，
// 只有 type=video 时才取视频地址
private fun adaptDytool(raw: JSONObject): JSONObject {

    val data = raw.optJSONObject("data")
        ?: return JSONObject()
            .put(
                "code",
                raw.optInt("code", -1).let { if (it == 200) -1 else it }
            )
            .put(
                "msg",
                raw.optString("msg", "")
                    .ifBlank { raw.optString("message", "") }
                    .ifBlank { "接口四返回数据为空" }
            )

    val isVideo = data.optString("type", "") == "video"

    var videoUrl = ""

    if (isVideo) {

        val video = data.optJSONObject("video")

        // 优先取无水印档（qualities 按清晰度降序，第一条无水印即最高清；
        // watermark 实测是字符串 "False"，也兼容布尔值）
        val qualities = video?.optJSONArray("qualities")

        if (qualities != null) {

            for (i in 0 until qualities.length()) {

                val item = qualities.optJSONObject(i) ?: continue

                val watermark = item.opt("watermark")
                    ?.toString()
                    ?: ""

                val url = cleanJsonString(item.optString("url", ""))

                if (watermark.equals("false", ignoreCase = true) &&
                    url.startsWith("http")
                ) {

                    videoUrl = url

                    break
                }
            }
        }

        if (videoUrl.isEmpty()) {

            videoUrl = cleanJsonString(
                video?.optString("default_url", "") ?: ""
            )
        }
    }

    val images = JSONArray()

    val rawImages = data.optJSONArray("images")

    if (rawImages != null) {

        for (i in 0 until rawImages.length()) {

            val img = cleanJsonString(
                rawImages.optJSONObject(i)?.optString("url", "") ?: ""
            )

            if (img.startsWith("http")) {
                images.put(img)
            }
        }
    }

    val desc = data.optString("desc", "")

    val adapted = JSONObject()

    adapted.put(
        "title",
        desc.lineSequence().firstOrNull()?.take(60) ?: ""
    )

    adapted.put("desc", desc)

    adapted.put(
        "author",
        JSONObject()
            .put(
                "name",
                data.optJSONObject("author")
                    ?.optString("nickname", "")
                    ?: ""
            )
            .put(
                "avatar",
                data.optJSONObject("author")
                    ?.optString("avatar", "")
                    ?: ""
            )
    )

    adapted.put(
        "cover",
        data.optJSONObject("cover")?.optString("url", "") ?: ""
    )

    adapted.put("url", videoUrl)

    adapted.put(
        "type",
        if (isVideo) { "video" } else { "image" }
    )

    adapted.put("images", images)

    // dytool 不给动图视频，live_photo 置空（界面按静态图集处理）
    adapted.put("live_photo", JSONArray())

    val music = data.optJSONObject("music")

    val musicUrl = cleanJsonString(music?.optString("url", "") ?: "")

    if (musicUrl.isNotBlank()) {

        adapted.put(
            "music",
            JSONObject()
                .put("title", music?.optString("title", "") ?: "")
                .put("author", music?.optString("author", "") ?: "")
                .put("url", musicUrl)
        )
    }

    return JSONObject()
        .put("code", 200)
        .put("data", adapted)
}

// 判定一次解析是否真的拿到了可下载内容：code=200 且 data 里有视频直链、
// 或非空的图片/动图列表；只有空壳的 200 也算失败，继续换下一个接口
private fun isParseSuccess(json: JSONObject): Boolean {

    if (json.optInt("code") != 200) {
        return false
    }

    val data = json.optJSONObject("data") ?: return false

    if (data.optString("url", "").startsWith("http")) {
        return true
    }

    val images = data.optJSONArray("images")

    if (images != null && images.length() > 0) {
        return true
    }

    val livePhoto = data.optJSONArray("live_photo")

    if (livePhoto != null && livePhoto.length() > 0) {
        return true
    }

    return false
}

// 接口编号转中文序号（提示文案用）
private fun apiName(apiId: Int): String {

    return when (apiId) {

        SettingsStore.PARSE_API_2 -> "二"

        SettingsStore.PARSE_API_3 -> "三"

        SettingsStore.PARSE_API_4 -> "四"

        else -> "一"
    }
}

// 测速用的样例链接（一条已验证长期有效的抖音动图帖）
private const val SPEED_TEST_SAMPLE_URL =
    "https://v.douyin.com/sZKU3W_RKrU/"

// 测某个接口解析样例链接的完整响应耗时（毫秒），供设置页“接口测速”用；
// 网络异常返回 null。只测耗时不判成败：接口有响应就算测到（哪怕回错误码）。
suspend fun measureParseApiLatencyMs(apiId: Int): Long? {

    val encodedUrl = URLEncoder.encode(
        SPEED_TEST_SAMPLE_URL,
        "UTF-8"
    )

    val start = System.nanoTime()

    return try {

        fetchParseForApi(
            apiId,
            "douyin",
            encodedUrl,
            SPEED_TEST_SAMPLE_URL
        )

        (System.nanoTime() - start) / 1_000_000

    } catch (e: Exception) {

        null
    }
}

// 接口 JSON 里的 null 会被 Android 的 optString 读成字符串 "null"，
// 不是空串（接口二对纯图文帖就是这样：url=null 却读出 "null"，
// 曾导致结果页误建“视频下载”页签、点预览报无法播放）。
// 凡是从接口 JSON 读出来的字符串都过一遍这里，把 "null" 清成空串。
fun cleanJsonString(raw: String): String {

    val value = raw.trim()

    return if (value.equals("null", ignoreCase = true)) {
        ""
    } else {
        value
    }
}

// GET 一个解析接口并把响应解析为 JSON（各接口共用的请求与校验逻辑）
private suspend fun fetchParseJson(
    apiUrl: String
): JSONObject {

    return withContext(Dispatchers.IO) {

        val connection = URL(apiUrl)
            .openConnection() as HttpURLConnection

        try {

            connection.requestMethod = "GET"
            connection.connectTimeout = 20000
            connection.readTimeout = 30000

            connection.setRequestProperty(
                "User-Agent",
                "Mozilla/5.0"
            )

            connection.setRequestProperty(
                "Accept",
                "application/json"
            )

            val status = connection.responseCode

            val stream = if (status in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val response = stream
                ?.bufferedReader()
                ?.use { it.readText() }
                ?: throw Exception(
                    "服务器没有返回内容，HTTP $status"
                )

            if (status !in 200..299) {

                throw Exception(
                    "接口 HTTP $status：${response.take(300)}"
                )
            }

            val cleanResponse = response
                .removePrefix("\uFEFF")
                .trim()

            if (!cleanResponse.startsWith("{")) {

                throw Exception(
                    "接口返回的不是 JSON：${cleanResponse.take(200)}"
                )
            }

            JSONObject(cleanResponse)

        } finally {

            connection.disconnect()
        }
    }
}

// POST 一个解析接口并把响应解析为 JSON（接口三、四用，超时与 GET 版一致：
// dytool 实测最慢约 19s，在 30s 读超时内，不会拖死轮换）
private suspend fun fetchParseJsonPost(
    apiUrl: String,
    body: String,
    contentType: String,
    origin: String? = null
): JSONObject {

    return withContext(Dispatchers.IO) {

        val connection = URL(apiUrl)
            .openConnection() as HttpURLConnection

        try {

            connection.requestMethod = "POST"
            connection.connectTimeout = 20000
            connection.readTimeout = 30000
            connection.doOutput = true

            connection.setRequestProperty(
                "User-Agent",
                "Mozilla/5.0"
            )

            connection.setRequestProperty(
                "Accept",
                "application/json"
            )

            connection.setRequestProperty(
                "Content-Type",
                contentType
            )

            if (origin != null) {

                connection.setRequestProperty("Origin", origin)
            }

            connection.outputStream.use { output ->
                output.write(body.toByteArray(Charsets.UTF_8))
            }

            val status = connection.responseCode

            val stream = if (status in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val response = stream
                ?.bufferedReader()
                ?.use { it.readText() }
                ?: throw Exception(
                    "服务器没有返回内容，HTTP $status"
                )

            if (status !in 200..299) {

                throw Exception(
                    "接口 HTTP $status：${response.take(300)}"
                )
            }

            val cleanResponse = response
                .removePrefix("\uFEFF")
                .trim()

            if (!cleanResponse.startsWith("{")) {

                throw Exception(
                    "接口返回的不是 JSON：${cleanResponse.take(200)}"
                )
            }

            JSONObject(cleanResponse)

        } finally {

            connection.disconnect()
        }
    }
}

// 平台识别
fun detectPlatform(input: String): String {

    val text = input.lowercase()

    return when {

        "douyin.com" in text ||
                "iesdouyin.com" in text -> "抖音"

        "kuaishou.com" in text ||
                "gifshow.com" in text -> "快手"

        "xiaohongshu.com" in text ||
                "xhslink.com" in text -> "小红书"

        "bilibili.com" in text ||
                "b23.tv" in text -> "哔哩哔哩"

        "weibo.com" in text ||
                "weibo.cn" in text -> "微博"

        "ixigua.com" in text -> "西瓜视频"

        "pipix.com" in text -> "皮皮虾"

        "toutiao.com" in text -> "今日头条"

        "instagram.com" in text -> "Instagram"

        else -> "未知平台"
    }
}
