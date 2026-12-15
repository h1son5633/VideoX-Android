package com.videox.app

import android.app.DownloadManager
import android.content.Context
import android.widget.Toast

import androidx.activity.compose.BackHandler

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import org.json.JSONArray
import org.json.JSONObject

import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlin.random.Random

// 头像库统一 UA：nekos.best 对浏览器式 UA 直接 403，必须用自定义 UA，
// 其余源也统一用它，方便对方识别来源
internal const val AVATAR_USER_AGENT =
    "VideoX/1.3.6 (https://github.com/h1son5633/VideoX-Android)"

// 一张头像：网格图、原图、保存扩展名、署名
data class AvatarItem(
    val id: String,
    val thumbUrl: String,
    val fullUrl: String,
    val ext: String,
    val credit: String
)

// 头像库分类（数据源能力实测后定的，见各 fetch 函数注释）
private val AVATAR_CATEGORIES = listOf(
    "情侣",
    "动漫女",
    "动漫男",
    "真人女",
    "真人男",
    "真人高清",
    "抽象"
)

// DiceBear 抽象/生成风格（api.dicebear.com/9.x/{style}，PNG 上限 256px）
private val DICEBEAR_STYLES = listOf(
    "shapes" to "几何",
    "rings" to "圆环",
    "identicon" to "标识",
    "bottts-neutral" to "机器人",
    "pixel-art" to "像素",
    "thumbs" to "拇指"
)

// NekosAPI 的 rating=safe 里仍混有露骨 tag（实测出现过），客户端再滤一遍
private val NEKOSAPI_BLOCKED_TAGS = setOf(
    "pussy", "nude", "sex", "nipples", "uncensored",
    "panties", "underwear", "swimsuit", "bikini"
)

// 右下角悬浮按钮 + 头像库页面（展开/缩回动画）。
// 放在 Scaffold 内容区里，dock 在内容区之外，全程不碰 dock。
@Composable
fun AvatarLibraryHost() {

    var open by remember {
        mutableStateOf(false)
    }

    // 展开进度 0→1，弹簧参数参考 dock 的 travel spring 手感
    val progress = remember {
        Animatable(0f)
    }

    LaunchedEffect(open) {

        progress.animateTo(
            targetValue = if (open) 1f else 0f,
            animationSpec = spring(
                dampingRatio = 0.85f,
                stiffness = 300f
            )
        )
    }

    BackHandler(enabled = open) {
        open = false
    }

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize()
    ) {

        // 悬浮按钮：右下角，浮在导航栏（dock）上方
        val fabSize = 56.dp
        val fabEndPadding = 20.dp
        val fabBottomPadding = 16.dp

        // 展开动画的缩放原点对准按钮中心
        val originX = if (maxWidth > 0.dp) {
            (maxWidth - fabEndPadding - fabSize / 2) / maxWidth
        } else {
            0.9f
        }

        val originY = if (maxHeight > 0.dp) {
            (maxHeight - fabBottomPadding - fabSize / 2) / maxHeight
        } else {
            0.9f
        }

        val p = progress.value

        if (p < 0.99f) {

            val haptics = LocalHapticFeedback.current

            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(
                        end = fabEndPadding,
                        bottom = fabBottomPadding
                    )
                    .size(fabSize)
                    .graphicsLayer {
                        // 页面展开时按钮同步缩小淡出，缩回时反过来
                        val s = 1f - p
                        scaleX = s
                        scaleY = s
                        alpha = s.coerceIn(0f, 1f)
                    }
                    .background(
                        AccentColorState.value,
                        CircleShape
                    )
                    .clickable(enabled = !open) {
                        haptics.performHapticFeedback(
                            HapticFeedbackType.LongPress
                        )
                        open = true
                    },
                contentAlignment = Alignment.Center
            ) {

                Icon(
                    imageVector = Icons.Filled.Face,
                    contentDescription = "头像库",
                    tint = Color(0xFF102017),
                    modifier = Modifier.size(28.dp)
                )
            }
        }

        // 头像库页面：从按钮位置展开变形，退出缩回按钮
        if (open || p > 0.01f) {

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val s = 0.08f + 0.92f * p
                        scaleX = s
                        scaleY = s
                        alpha = (p * 1.6f).coerceIn(0f, 1f)
                        transformOrigin = TransformOrigin(
                            originX,
                            originY
                        )
                    }
                    .clip(
                        RoundedCornerShape(
                            (28f * (1f - p)).coerceAtLeast(0f).dp
                        )
                    )
                    .background(Bg)
                    // 吃掉触摸，别穿透到下面的分页
                    .clickable(
                        interactionSource = remember {
                            MutableInteractionSource()
                        },
                        indication = null
                    ) {}
            ) {

                AvatarLibraryPage(
                    onClose = {
                        open = false
                    }
                )
            }
        }
    }
}

@Composable
private fun AvatarLibraryPage(
    onClose: () -> Unit
) {

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var category by remember {
        mutableStateOf(AVATAR_CATEGORIES[1])
    }

    var diceStyle by remember {
        mutableStateOf(DICEBEAR_STYLES[0].first)
    }

    var items by remember {
        mutableStateOf<List<AvatarItem>>(emptyList())
    }

    // 正在加载的分类 key（按分类上锁，切分类不会被上一类的加载挡住）
    var loadingKey by remember {
        mutableStateOf<String?>(null)
    }

    var errorText by remember {
        mutableStateOf("")
    }

    var selected by remember {
        mutableStateOf<AvatarItem?>(null)
    }

    // 关闭预览时保留最后一张，让退出动画有内容可缩
    var lastSelected by remember {
        mutableStateOf<AvatarItem?>(null)
    }

    LaunchedEffect(selected) {

        if (selected != null) {
            lastSelected = selected
        }
    }

    // 预览打开时返回键先关预览，不关整个头像库
    BackHandler(enabled = selected != null) {
        selected = null
    }

    // 各分类已加载列表缓存，切回来不重新请求
    val cache = remember {
        mutableMapOf<String, List<AvatarItem>>()
    }

    // 各分类已加载页数（动漫线靠它交替主库/补量，真人男女靠它切片）
    val pageCounts = remember {
        mutableMapOf<String, Int>()
    }

    // 真人男/女的编号洗牌表（randomuser 每性别 0..99）
    val shuffledIndices = remember {
        mutableMapOf<String, List<Int>>()
    }

    fun cacheKey(): String {
        return if (category == "抽象") {
            "抽象:$diceStyle"
        } else {
            category
        }
    }

    val loading = loadingKey == cacheKey()

    fun loadMore(reset: Boolean = false) {

        val cat = category
        val style = diceStyle
        val key = cacheKey()

        if (loadingKey == key) {
            return
        }

        if (reset) {
            cache.remove(key)
            pageCounts[key] = 0
            items = emptyList()
        }

        val page = pageCounts[key] ?: 0

        loadingKey = key
        errorText = ""

        scope.launch {

            try {

                val fresh = fetchAvatarPage(
                    category = cat,
                    diceStyle = style,
                    page = page,
                    shuffledIndices = shuffledIndices
                )

                // 加载期间用户切了分类就丢弃这次结果
                if (category == cat && diceStyle == style) {

                    val merged = (items + fresh)
                        .distinctBy { it.id }

                    items = merged
                    cache[key] = merged
                    pageCounts[key] = page + 1

                    if (fresh.isEmpty()) {
                        errorText = "没有更多了"
                    }
                }

            } catch (e: Exception) {

                if (category == cat && diceStyle == style) {

                    errorText = if (items.isEmpty()) {
                        "加载失败：${e.message ?: "网络错误"}，点右上角刷新重试"
                    } else {
                        "加载更多失败，点右上角刷新重试"
                    }
                }

            } finally {

                if (loadingKey == key) {
                    loadingKey = null
                }
            }
        }
    }

    // 切分类/风格：有缓存直接用，没有就加载第一页
    LaunchedEffect(category, diceStyle) {

        selected = null

        val cached = cache[cacheKey()]

        if (cached != null) {
            items = cached
            errorText = ""
        } else {
            items = emptyList()
            loadMore()
        }
    }

    val gridState = rememberLazyGridState()

    // 滑到接近底部自动加载更多
    LaunchedEffect(gridState, items.size, category, diceStyle) {

        snapshotFlow {
            gridState.layoutInfo.visibleItemsInfo
                .lastOrNull()?.index ?: 0
        }.collect { lastVisible ->

            if (
                items.isNotEmpty() &&
                lastVisible >= items.size - 6 &&
                !loading
            ) {
                loadMore()
            }
        }
    }

    Box(
        modifier = Modifier.fillMaxSize()
    ) {

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
        ) {

            // 顶栏：关闭 + 标题 + 刷新
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {

                IconButton(onClick = onClose) {

                    Icon(
                        imageVector = Icons.Filled.Clear,
                        contentDescription = "关闭头像库",
                        tint = TextMain
                    )
                }

                Text(
                    "头像库",
                    color = TextMain,
                    fontSize = 20.sp,
                    modifier = Modifier.weight(1f)
                )

                IconButton(
                    onClick = {
                        loadMore(reset = true)
                    }
                ) {

                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "换一批",
                        tint = TextMain
                    )
                }
            }

            // 分类横滑条
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {

                AVATAR_CATEGORIES.forEach { cat ->

                    AvatarChip(
                        text = cat,
                        selected = category == cat,
                        onClick = {
                            category = cat
                        }
                    )
                }
            }

            // 抽象分类的风格子条
            if (category == "抽象") {

                Spacer(Modifier.height(8.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {

                    DICEBEAR_STYLES.forEach { (style, label) ->

                        AvatarChip(
                            text = label,
                            selected = diceStyle == style,
                            onClick = {
                                diceStyle = style
                            }
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            if (items.isEmpty() && loading) {

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {

                    CircularProgressIndicator(
                        color = AccentColorState.value
                    )
                }

            } else if (items.isEmpty() && errorText.isNotBlank()) {

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center
                ) {

                    Text(
                        errorText,
                        color = TextMuted,
                        fontSize = 15.sp
                    )
                }

            } else {

                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    state = gridState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 20.dp)
                ) {

                    items(
                        items = items,
                        key = { it.id }
                    ) { item ->

                        Box(
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(SurfaceInner)
                                .clickable {
                                    selected = item
                                }
                        ) {

                            AvatarImage(
                                url = item.thumbUrl,
                                contentDescription = "头像",
                                modifier = Modifier.fillMaxSize(),
                                gridThumb = true
                            )
                        }
                    }

                    if (loading) {

                        item {

                            Box(
                                modifier = Modifier
                                    .aspectRatio(1f),
                                contentAlignment = Alignment.Center
                            ) {

                                CircularProgressIndicator(
                                    color = AccentColorState.value,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                    }
                }

                if (errorText.isNotBlank() && items.isNotEmpty()) {

                    Text(
                        errorText,
                        color = TextMuted,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                }
            }
        }

        // 大图预览：点开看原图、署名、保存
        AnimatedVisibility(
            visible = selected != null,
            enter = fadeIn() + scaleIn(initialScale = 0.92f),
            exit = fadeOut() + scaleOut(targetScale = 0.92f)
        ) {

            val item = selected ?: lastSelected

            if (item != null) {

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.94f))
                        .clickable {
                            selected = null
                        }
                ) {

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {

                            Text(
                                item.credit,
                                color = Color.White.copy(alpha = 0.75f),
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )

                            IconButton(
                                onClick = {
                                    selected = null
                                }
                            ) {

                                Icon(
                                    imageVector = Icons.Filled.Clear,
                                    contentDescription = "关闭预览",
                                    tint = Color.White
                                )
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .clip(RoundedCornerShape(20.dp)),
                            contentAlignment = Alignment.Center
                        ) {

                            AvatarImage(
                                url = item.fullUrl,
                                contentDescription = "头像大图",
                                modifier = Modifier.fillMaxSize(),
                                gridThumb = false,
                                contentScale = ContentScale.Fit
                            )
                        }

                        Spacer(Modifier.height(16.dp))

                        Button(
                            onClick = {
                                saveAvatar(
                                    context = context,
                                    item = item,
                                    category = category
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            shape = RoundedCornerShape(18.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AccentColorState.value
                            )
                        ) {

                            Icon(
                                imageVector = Icons.Filled.Download,
                                contentDescription = null,
                                tint = Color(0xFF102017),
                                modifier = Modifier.size(20.dp)
                            )

                            Spacer(Modifier.width(8.dp))

                            Text(
                                "保存到相册",
                                color = Color(0xFF102017),
                                fontSize = 16.sp
                            )
                        }

                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun AvatarChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {

    Box(
        modifier = Modifier
            .background(
                if (selected) {
                    AccentColorState.value
                } else {
                    SurfaceGlass.copy(alpha = 0.72f)
                },
                RoundedCornerShape(50.dp)
            )
            .border(
                1.dp,
                Color.White.copy(alpha = 0.12f),
                RoundedCornerShape(50.dp)
            )
            .clickable {
                onClick()
            }
            .padding(horizontal = 16.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {

        Text(
            text,
            color = if (selected) {
                Color.Black
            } else {
                TextMuted
            },
            fontSize = 14.sp
        )
    }
}

// 头像图片加载：统一自定义 UA（nekos.best 必须），
// 网格图限制解码尺寸省内存，加载中骨架占位
@Composable
private fun AvatarImage(
    url: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    gridThumb: Boolean,
    contentScale: ContentScale = ContentScale.Crop
) {

    val ctx = LocalContext.current

    val request = remember(url, gridThumb) {

        val builder = ImageRequest.Builder(ctx)
            .data(url)
            .addHeader("User-Agent", AVATAR_USER_AGENT)
            .crossfade(true)

        if (gridThumb) {
            builder.size(512, 512)
        }

        builder.build()
    }

    SubcomposeAsyncImage(
        model = request,
        contentDescription = contentDescription,
        contentScale = contentScale,
        modifier = modifier,
        loading = {

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(SurfaceInner)
            )
        },
        error = {

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF2A332C)),
                contentAlignment = Alignment.Center
            ) {

                Text(
                    "加载失败",
                    color = TextMuted,
                    fontSize = 12.sp
                )
            }
        }
    )
}

// 保存头像：复用现有图片下载落盘（DownloadManager + 设置里的保存位置），
// 只换 UA（nekos.best 拒绝浏览器 UA）、不带抖音 Referer
private fun saveAvatar(
    context: Context,
    item: AvatarItem,
    category: String
) {

    val manager = context.getSystemService(
        Context.DOWNLOAD_SERVICE
    ) as DownloadManager

    val fileName =
        "VideoX_avatar_${System.currentTimeMillis()}.${item.ext}"

    val ok = enqueueImageDownload(
        context = context,
        manager = manager,
        imageUrl = item.fullUrl,
        displayTitle = "VideoX - 头像库·$category（图 1/1）",
        fileName = fileName,
        userAgent = AVATAR_USER_AGENT,
        referer = null
    )

    if (ok) {
        buzz(context)
    }

    Toast.makeText(
        context,
        if (ok) {
            "已提交保存，下载完成后在相册查看"
        } else {
            "保存提交失败"
        },
        Toast.LENGTH_LONG
    ).show()
}

// 按分类取一页头像。page 从 0 开始。
private suspend fun fetchAvatarPage(
    category: String,
    diceStyle: String,
    page: Int,
    shuffledIndices: MutableMap<String, List<Int>>
): List<AvatarItem> {

    return when (category) {

        // 情侣：Safebooru couple 标签（单张双人图，没有成对两张的可靠免费源）
        "情侣" -> fetchSafebooruCouple()

        // 动漫女/男：nekos.best 主库与 NekosAPI 补量交替
        "动漫女" -> if (page % 2 == 0) {
            fetchNekosBest("waifu")
        } else {
            fetchNekosApi("girl")
        }

        "动漫男" -> if (page % 2 == 0) {
            fetchNekosBest("husbando")
        } else {
            fetchNekosApi("boy")
        }

        // 真人女/男：randomuser 编号枚举（每性别 100 张，128px，见回报说明）
        "真人女" -> randomUserPage(
            genderPath = "women",
            page = page,
            shuffledIndices = shuffledIndices
        )

        "真人男" -> randomUserPage(
            genderPath = "men",
            page = page,
            shuffledIndices = shuffledIndices
        )

        // 真人高清：100k-faces 编号枚举（1024px AI 人脸，无性别信息）
        // 混入 Pravatar 精选（网格 300px、大图 1000px）
        "真人高清" -> facesHdPage()

        // 抽象：DiceBear 生成，换 seed 即换图
        "抽象" -> diceBearPage(diceStyle)

        else -> emptyList()
    }
}

// nekos.best：GET /api/v2/{waifu|husbando}?amount=20
// 返回 results[].url / artist_name / source_url，原图 1240px 以上，无缩略图
private suspend fun fetchNekosBest(
    apiCategory: String
): List<AvatarItem> {

    val text = httpGetText(
        "https://nekos.best/api/v2/$apiCategory?amount=20"
    )

    val results = JSONObject(text).optJSONArray("results")
        ?: return emptyList()

    val list = mutableListOf<AvatarItem>()

    for (i in 0 until results.length()) {

        val obj = results.optJSONObject(i) ?: continue
        val url = obj.optString("url")

        if (url.isBlank()) {
            continue
        }

        val artist = obj.optString("artist_name")

        list.add(
            AvatarItem(
                id = "nekosbest:$url",
                thumbUrl = url,
                fullUrl = url,
                ext = "png",
                credit = if (artist.isNotBlank()) {
                    "作者 $artist · nekos.best"
                } else {
                    "nekos.best"
                }
            )
        )
    }

    return list
}

// NekosAPI：GET /v4/images/random?rating=safe&limit=20&tags={girl|boy}
// 返回顶层数组，url 为 webp 原图；safe 里仍可能混露骨 tag，再滤一遍
private suspend fun fetchNekosApi(
    tag: String
): List<AvatarItem> {

    val text = httpGetText(
        "https://api.nekosapi.com/v4/images/random" +
                "?rating=safe&limit=20&tags=$tag"
    )

    val array = JSONArray(text)
    val list = mutableListOf<AvatarItem>()

    for (i in 0 until array.length()) {

        val obj = array.optJSONObject(i) ?: continue
        val url = obj.optString("url")

        if (url.isBlank()) {
            continue
        }

        val tags = obj.optJSONArray("tags")
        var blocked = false

        if (tags != null) {

            for (j in 0 until tags.length()) {

                if (tags.optString(j) in NEKOSAPI_BLOCKED_TAGS) {
                    blocked = true
                    break
                }
            }
        }

        if (blocked) {
            continue
        }

        val artist = obj.optString("artist_name")

        list.add(
            AvatarItem(
                id = "nekosapi:${obj.optLong("id")}",
                thumbUrl = url,
                fullUrl = url,
                ext = "webp",
                credit = if (artist.isNotBlank() && artist != "null") {
                    "作者 $artist · NekosAPI"
                } else {
                    "NekosAPI"
                }
            )
        )
    }

    return list
}

// Safebooru 情侣图：couple 标签 + general 级 + 排除泳装类 + 随机排序
// sample_url 宽 850 做网格图，file_url 原图做大图/保存
private suspend fun fetchSafebooruCouple(): List<AvatarItem> {

    val text = httpGetText(
        "https://safebooru.org/index.php" +
                "?page=dapi&s=post&q=index&json=1&limit=30" +
                "&tags=couple+rating:general" +
                "+-swimsuit+-bikini+-underwear+sort:random"
    )

    val array = JSONArray(text)
    val list = mutableListOf<AvatarItem>()

    for (i in 0 until array.length()) {

        val obj = array.optJSONObject(i) ?: continue
        val fileUrl = obj.optString("file_url")
        val sampleUrl = obj.optString("sample_url")

        // 只收静态图，视频/动图帖（webm/mp4/gif）跳过
        val lower = fileUrl.lowercase()

        if (
            fileUrl.isBlank() ||
            (!lower.endsWith(".jpg") &&
                    !lower.endsWith(".jpeg") &&
                    !lower.endsWith(".png"))
        ) {
            continue
        }

        list.add(
            AvatarItem(
                id = "safebooru:${obj.optLong("id")}",
                thumbUrl = sampleUrl.ifBlank { fileUrl },
                fullUrl = fileUrl,
                ext = imageFileExtension(fileUrl),
                credit = "Safebooru"
            )
        )
    }

    return list
}

// randomuser 真人头像：portraits/{men|women}/{0..99}.jpg，128×128
// 编号洗牌后按页切片，100 张翻完返回空（界面提示没有更多）
private fun randomUserPage(
    genderPath: String,
    page: Int,
    shuffledIndices: MutableMap<String, List<Int>>
): List<AvatarItem> {

    val indices = shuffledIndices.getOrPut(genderPath) {
        (0..99).shuffled(Random(System.nanoTime()))
    }

    val pageSize = 30
    val from = page * pageSize

    if (from >= indices.size) {
        return emptyList()
    }

    val slice = indices.subList(
        from,
        minOf(from + pageSize, indices.size)
    )

    return slice.map { index ->

        val url =
            "https://randomuser.me/api/portraits/$genderPath/$index.jpg"

        AvatarItem(
            id = "randomuser:$genderPath:$index",
            thumbUrl = url,
            fullUrl = url,
            ext = "jpg",
            credit = "randomuser.me"
        )
    }
}

// 真人高清一页：100k-faces 随机编号 24 张 + Pravatar 随机 6 张
// 100k-faces 路径规则实测：/0/{编号/1000}/{%06d}.jpg，编号 1..9999，
// 1024×1024 约 550KB/张且无缩略图，网格靠 Coil 降采样解码
private fun facesHdPage(): List<AvatarItem> {

    val random = Random(System.nanoTime())
    val list = mutableListOf<AvatarItem>()

    repeat(24) {

        val number = random.nextInt(1, 10000)
        val url = "https://ozgrozer.github.io/100k-faces" +
                "/0/${number / 1000}/" +
                "%06d.jpg".format(number)

        list.add(
            AvatarItem(
                id = "100kfaces:$number",
                thumbUrl = url,
                fullUrl = url,
                ext = "jpg",
                credit = "100k-faces · AI 生成人脸"
            )
        )
    }

    repeat(6) {

        val index = random.nextInt(1, 71)

        list.add(
            AvatarItem(
                id = "pravatar:$index:${UUID.randomUUID()}",
                thumbUrl = "https://i.pravatar.cc/300?img=$index",
                fullUrl = "https://i.pravatar.cc/1000?img=$index",
                ext = "jpg",
                credit = "Pravatar"
            )
        )
    }

    return list.shuffled(random)
}

// DiceBear 抽象生成：一页 30 个随机 seed，PNG 上限 256px
private fun diceBearPage(
    style: String
): List<AvatarItem> {

    val label = DICEBEAR_STYLES
        .firstOrNull { it.first == style }?.second
        ?: style

    return (1..30).map {

        val seed = UUID.randomUUID().toString().take(12)
        val url = "https://api.dicebear.com/9.x/$style" +
                "/png?seed=$seed&size=256"

        AvatarItem(
            id = "dicebear:$style:$seed",
            thumbUrl = url,
            fullUrl = url,
            ext = "png",
            credit = "DiceBear · $label"
        )
    }
}

// 带自定义 UA 的 GET，返回文本（失败抛异常，界面统一提示）
private suspend fun httpGetText(
    urlText: String
): String {

    return withContext(Dispatchers.IO) {

        val connection = URL(urlText)
            .openConnection() as HttpURLConnection

        try {

            connection.requestMethod = "GET"
            connection.connectTimeout = 20000
            connection.readTimeout = 30000

            connection.setRequestProperty(
                "User-Agent",
                AVATAR_USER_AGENT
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
                    "接口 HTTP $status"
                )
            }

            response.removePrefix("﻿").trim()

        } finally {

            connection.disconnect()
        }
    }
}
