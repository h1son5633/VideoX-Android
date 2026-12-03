package com.videox.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// ---- FlClash NavigationDock port -------------------------------------------
// A faithful Compose port of chen08209/prism_ui's NavigationDock (the same
// code already running in Coda-Android), retinted to VideoX's palette:
// a capsule floating 21dp from the sides and max(21dp, nav-bar inset) off
// the bottom; a selection lens on spring physics that the finger can press,
// lift, drag and fling; velocity jelly on the lens; a press swell on the
// whole bar; content turns accent-colored only where the lens covers it.

private data class DockItem(val title: String, val icon: ImageVector)

private fun dockRubberBand(overshoot: Float, limit: Float): Float {
    val pull = 1f - 1f / (kotlin.math.abs(overshoot) * 0.55f / limit + 1f)
    return limit * pull * kotlin.math.sign(overshoot)
}

private fun dockSaturate(value: Float): Float =
    kotlin.math.tanh(value.toDouble()).toFloat()

private val dockTravelSpring = spring<Float>(dampingRatio = 0.82f, stiffness = 247f)
private val dockFollowSpring = spring<Float>(dampingRatio = 0.9f, stiffness = 1024f)
private val dockPressSpring = spring<Float>(dampingRatio = 0.593f, stiffness = 311f)
private val dockLiftSpring = spring<Float>(dampingRatio = 0.9f, stiffness = 630f)
private val dockJellySpring = spring<Float>(dampingRatio = 0.4f, stiffness = 100f)
private val dockTrackSpring = spring<Float>(dampingRatio = 1.0f, stiffness = 2700f)

@Composable
fun FlClashDock(selected: Int, onSelect: (Int) -> Unit) {
    val items = listOf(
        DockItem("解析", Icons.Filled.Link),
        DockItem("下载", Icons.Filled.Download),
        DockItem("设置", Icons.Filled.Settings)
    )
    val dark = AppDarkState.value
    val density = LocalDensity.current
    val navInset = with(density) {
        WindowInsets.navigationBars.getBottom(density).toDp()
    }
    val bottomMargin = maxOf(21.dp, navInset)
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    // pointerInput(Unit) never restarts, so it must read the LATEST selection
    // through this delegate; capturing `selected` directly would freeze the
    // value from the first composition and break taps back to that page.
    val currentSelected by rememberUpdatedState(selected)

    val lens = remember { Animatable(selected.toFloat()) }
    val lift = remember { Animatable(0f) }
    val swell = remember { Animatable(0f) }
    val jelly = remember { Animatable(0f) }
    val stretch = remember { Animatable(0f) }
    var pressedIndex by remember { mutableStateOf<Int?>(null) }
    var lensTarget by remember { mutableStateOf(selected.toFloat()) }
    var liftDropJob by remember { mutableStateOf<Job?>(null) }

    // Selection changed from outside the dock (pager swipe): follow it.
    LaunchedEffect(selected) {
        if (pressedIndex == null) {
            lensTarget = selected.toFloat()
            lens.animateTo(selected.toFloat(), dockTravelSpring)
        }
    }

    // Jelly: the lens stretches with its speed and squashes while braking.
    LaunchedEffect(Unit) {
        var prevVelocity = 0f
        var prevMillis = 0L
        while (true) {
            withFrameMillis { millis ->
                val velocity = lens.velocity
                if (prevMillis != 0L) {
                    val dt = (millis - prevMillis) / 1000f
                    if (dt > 0.001f) {
                        val acceleration = (velocity - prevVelocity) / dt
                        val braking = max(
                            0f, -acceleration * kotlin.math.sign(velocity)
                        )
                        val target = 0.2f * dockSaturate(
                            kotlin.math.abs(velocity) / 3f
                        ) - 0.15f * dockSaturate(braking / 25f)
                        if (kotlin.math.abs(target - jelly.targetValue) > 0.002f) {
                            scope.launch { jelly.animateTo(target, dockJellySpring) }
                        }
                    }
                }
                prevVelocity = velocity
                prevMillis = millis
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 21.dp)
            .padding(bottom = bottomMargin)
            .padding(top = 8.dp)
    ) {
        val count = items.size
        val barWidth = minOf(maxWidth, 274.dp)
        val pad = 4.dp
        val span = barWidth - pad * 2
        // Even layout for <=3 destinations, as in the original: each lens is
        // a touch wider than its cell, neighbours overlapping by 8.
        val lensWidth = (span + 16.dp) / count
        val cellWidth = lensWidth - 8.dp
        val inset = 4.dp
        fun centerAt(position: Float) =
            pad + inset + cellWidth * (position + 0.5f)
        fun positionOf(x: Dp): Float {
            val raw = ((x - pad - inset) / cellWidth) - 0.5f
            return when {
                raw < 0f -> dockRubberBand(raw, 0.35f)
                raw > (count - 1) -> (count - 1) +
                    dockRubberBand(raw - (count - 1), 0.35f)
                else -> raw
            }
        }
        fun indexAt(position: Float): Int =
            position.roundToInt().coerceIn(0, count - 1)

        val liftNow = lift.value
        val jellyNow = jelly.value
        val lensW = (lensWidth + 16.dp * liftNow) * (1f + jellyNow)
        val lensH = (54.dp + 16.dp * liftNow) * (1f - jellyNow * 1.4f)
        val lensLeft = centerAt(lens.value) - lensW / 2
        val lensTop = pad + (54.dp - lensH) / 2

        // VideoX palette: board = SurfaceGlass, lens = SurfaceInner.
        // 玻璃感：中等强度半透明磨砂（用户 2026-12-01 指定，写死不提供调节）：
        // 底板约 78% 不透明，镜片约 88%，描边略加强勾出玻璃边缘。
        val barColor = if (dark) Color(0xFF1C241F).copy(alpha = 0.78f)
            else Color.White.copy(alpha = 0.78f)
        val lensBase = if (dark) Color(0xFF252E28).copy(alpha = 0.88f)
            else Color(0xFFE6EDE7).copy(alpha = 0.88f)
        val onSurface = TextMain
        val wash = 0.08f * liftNow
        val lensColor = Color(
            red = onSurface.red * wash + lensBase.red * (1f - wash),
            green = onSurface.green * wash + lensBase.green * (1f - wash),
            blue = onSurface.blue * wash + lensBase.blue * (1f - wash)
        )
        val baseTint = TextMuted
        val accent = AccentColorState.value

        val itemsRow: @Composable (Color) -> Unit = { color ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = pad + inset, vertical = pad)
            ) {
                items.forEach { item ->
                    Column(
                        modifier = Modifier
                            .width(cellWidth)
                            .fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            item.icon,
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                            tint = color
                        )
                        Spacer(Modifier.height(1.dp))
                        Text(
                            item.title,
                            fontSize = 10.sp,
                            lineHeight = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = color,
                            modifier = Modifier.padding(bottom = 1.dp)
                        )
                    }
                }
            }
        }

        val swellScale = 1f + swell.value * min(0.25f, 16f / barWidth.value)
        val pullDp = stretch.value
        val barScaleX = swellScale *
            (1f + kotlin.math.abs(pullDp) / barWidth.value * 0.5f)

        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
            // Hit area: the bar plus an 8dp slop halo, as in the original.
            Box(
                modifier = Modifier
                    .width(barWidth + 16.dp)
                    .height(78.dp)
                    .pointerInput(Unit) {
                        val tracker = VelocityTracker()
                        awaitPointerEventScope {
                            while (true) {
                                val downEvent = awaitPointerEvent()
                                val change = downEvent.changes
                                    .firstOrNull { it.changedToDown() } ?: continue
                                tracker.resetTracking()
                                tracker.addPosition(
                                    change.uptimeMillis, change.position
                                )
                                val startX =
                                    (change.position.x / density.density).dp - 8.dp
                                var dragging = false
                                var dragIndex = indexAt(positionOf(startX))
                                pressedIndex = dragIndex
                                liftDropJob?.cancel()
                                scope.launch { swell.animateTo(1f, dockPressSpring) }
                                scope.launch { lift.animateTo(1f, dockLiftSpring) }
                                lensTarget = dragIndex.toFloat()
                                scope.launch {
                                    lens.animateTo(
                                        dragIndex.toFloat(), dockTravelSpring
                                    )
                                }
                                var released = false
                                while (!released) {
                                    val event = awaitPointerEvent()
                                    val c = event.changes
                                        .firstOrNull { it.id == change.id } ?: break
                                    when {
                                        c.changedToUp() -> released = true
                                        c.positionChanged() -> {
                                            tracker.addPosition(
                                                c.uptimeMillis, c.position
                                            )
                                            val x = (c.position.x /
                                                density.density).dp - 8.dp
                                            if (!dragging &&
                                                kotlin.math.abs((x - startX).value) > 18f
                                            ) {
                                                dragging = true
                                            }
                                            if (dragging) {
                                                val over = when {
                                                    x < 0.dp -> x.value
                                                    x > barWidth -> (x - barWidth).value
                                                    else -> 0f
                                                }
                                                scope.launch {
                                                    stretch.animateTo(
                                                        dockRubberBand(
                                                            over, 62f * 7f / 32f
                                                        ),
                                                        dockTrackSpring
                                                    )
                                                }
                                                val pos = positionOf(x)
                                                lensTarget = pos
                                                scope.launch {
                                                    lens.animateTo(
                                                        pos, dockFollowSpring
                                                    )
                                                }
                                                val idx = indexAt(pos)
                                                if (idx != dragIndex) {
                                                    dragIndex = idx
                                                    haptics.performHapticFeedback(
                                                        HapticFeedbackType.TextHandleMove
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                scope.launch { swell.animateTo(0f, dockPressSpring) }
                                scope.launch {
                                    stretch.animateTo(0f, dockPressSpring)
                                }
                                var commitIndex = dragIndex
                                if (dragging) {
                                    val velocity = tracker.calculateVelocity().x /
                                        density.density
                                    val lead = velocity / cellWidth.value * 0.1f
                                    val flung = (lensTarget + lead).roundToInt()
                                        .coerceIn(dragIndex - 1, dragIndex + 1)
                                        .coerceIn(0, count - 1)
                                    if (flung != dragIndex) {
                                        commitIndex = flung
                                        haptics.performHapticFeedback(
                                            HapticFeedbackType.TextHandleMove
                                        )
                                    }
                                }
                                val targetIndex = commitIndex
                                lensTarget = targetIndex.toFloat()
                                scope.launch {
                                    lens.animateTo(
                                        targetIndex.toFloat(), dockTravelSpring
                                    )
                                }
                                pressedIndex = null
                                if (commitIndex != currentSelected) {
                                    onSelect(commitIndex)
                                }
                                // The lens stays lifted until it has fully
                                // risen and arrived, then falls.
                                val arrived = targetIndex.toFloat()
                                liftDropJob = scope.launch {
                                    snapshotFlow {
                                        lift.value >= 0.975f &&
                                            kotlin.math.abs(lens.value - arrived) <= 0.04f
                                    }.first { it }
                                    lift.animateTo(0f, dockLiftSpring)
                                }
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(barWidth)
                        .height(62.dp)
                        .graphicsLayer {
                            scaleX = barScaleX
                            scaleY = swellScale
                            translationX = pullDp * density.density
                        }
                        .shadow(
                            12.dp, CircleShape,
                            ambientColor = Color.Black.copy(alpha = 0.16f),
                            spotColor = Color.Black.copy(alpha = 0.16f)
                        )
                        .clip(CircleShape)
                        .background(barColor)
                        .border(
                            1.dp,
                            (if (dark) Color.White else Color.Black)
                                .copy(alpha = 0.12f),
                            CircleShape
                        )
                ) {
                    // The lens itself.
                    Box(
                        modifier = Modifier
                            .offset(x = lensLeft, y = lensTop)
                            .size(lensW, lensH)
                            .clip(CircleShape)
                            .background(lensColor)
                    )
                    itemsRow(baseTint)
                    // Accent copy of the items, revealed only where the
                    // lens covers it. Like the Flutter original (a
                    // full-size stack child clipped by the lens path), the
                    // copy is laid out exactly like the base row — same
                    // size, same origin — and clipped to the lens shape
                    // when drawn, so the two copies cannot drift apart.
                    // (v1.3.2 nested a full-size row translated by
                    // -lensLeft inside a lens-sized clip box; on device
                    // that rendered the accent copy one cell off, showing
                    // the neighbouring tab inside the lens.)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .drawWithContent {
                                val path = Path().apply {
                                    addRoundRect(
                                        RoundRect(
                                            rect = Rect(
                                                offset = Offset(
                                                    lensLeft.toPx(),
                                                    lensTop.toPx()
                                                ),
                                                size = Size(
                                                    lensW.toPx(),
                                                    lensH.toPx()
                                                )
                                            ),
                                            cornerRadius = CornerRadius(
                                                lensH.toPx() / 2f
                                            )
                                        )
                                    )
                                }
                                clipPath(path) {
                                    this@drawWithContent.drawContent()
                                }
                            }
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = 1f + 0.16f * liftNow
                                    scaleY = 1f + 0.16f * liftNow
                                    transformOrigin = TransformOrigin(
                                        (centerAt(lens.value) / barWidth)
                                            .coerceIn(0f, 1f),
                                        0.5f
                                    )
                                }
                        ) {
                            itemsRow(accent)
                        }
                    }
                }
            }
        }
    }
}
