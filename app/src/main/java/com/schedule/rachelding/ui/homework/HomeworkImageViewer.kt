package com.schedule.rachelding.ui.homework

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * 全屏查看作业图片。
 *
 * 行为对齐口袋：宽度铺满、双指缩放（1~5 倍）、左右滑动切换上一张下一张。
 * 放大状态下拖动只平移不翻页（翻页被临时关掉），缩回 1 倍后恢复。
 */
@Composable
fun HomeworkImageViewer(
    images: List<String>,
    startIndex: Int,
    loader: suspend (String) -> ByteArray,
    onClose: () -> Unit,
) {
    if (images.isEmpty()) return
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            // 黑底要延伸到状态栏（否则上面留一条灰）
            decorFitsSystemWindows = false,
        ),
    ) {
        val pager = rememberPagerState(
            initialPage = startIndex.coerceIn(0, images.size - 1),
            pageCount = { images.size },
        )
        var zoomed by remember { mutableStateOf(false) }

        // 黑底上把状态栏图标反白，否则时间/电量看不清
        val view = androidx.compose.ui.platform.LocalView.current
        androidx.compose.runtime.SideEffect {
            val dialogWindow = (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
            val window = dialogWindow ?: (view.context as? android.app.Activity)?.window
            if (window != null) {
                androidx.core.view.WindowCompat.getInsetsController(window, view)
                    .isAppearanceLightStatusBars = false
            }
        }

        Box(Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(
                state = pager,
                userScrollEnabled = !zoomed,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                ZoomablePage(
                    url = images[page],
                    loader = loader,
                    onClose = onClose,
                ) { z -> zoomed = z }
            }

            // 顶部页码
            Text(
                "${pager.currentPage + 1} / ${images.size}",
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 12.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.18f))
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            )

            // 右上角不再放叉：返回键或点击空白关闭（onDismissRequest）
        }
    }
}

/** 单张图：铺满、保持比例、双指缩放、放大后可拖动。 */
@Composable
private fun ZoomablePage(
    url: String,
    loader: suspend (String) -> ByteArray,
    onClose: () -> Unit,
    onZoomChanged: (Boolean) -> Unit,
) {
    var bytes by remember(url) { mutableStateOf<ByteArray?>(null) }
    LaunchedEffect(url) {
        if (url.isNotBlank()) bytes = runCatching { loader(url) }.getOrNull()
    }
    val bmp = remember(bytes) {
        bytes?.takeIf { it.isNotEmpty() }?.let {
            runCatching { BitmapFactory.decodeByteArray(it, 0, it.size) }
                .getOrNull()?.asImageBitmap()
        }
    }

    var scale by remember(url) { mutableStateOf(1f) }
    var offset by remember(url) { mutableStateOf(Offset.Zero) }

    LaunchedEffect(scale) { onZoomChanged(scale > 1.02f) }

    // ★ 用 transformable 并在 1 倍时禁用平移（canPan = false），
    //   这样单指左右滑会交给外层 Pager 翻页；
    //   之前用 detectTransformGestures 会吃掉所有拖动，翻页失效。
    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val next = (scale * zoomChange).coerceIn(1f, 5f)
        scale = next
        offset = if (next <= 1.02f) Offset.Zero else offset + panChange
    }
    Box(
        Modifier
            .fillMaxSize()
            .transformable(state = transformState, canPan = { scale > 1.02f }),
        contentAlignment = Alignment.Center,
    ) {
        // 黑色留白：点一下退出
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    androidx.compose.foundation.gestures.detectTapGestures { onClose() }
                },
        )

        if (bmp != null) {
            // ★ 图片只占自身显示区域，不铺满整屏 —— 否则上下/左右的黑边会被它盖住，
            //   点黑边退出就失效了。这里按图片比例算实际尺寸后居中。
            androidx.compose.foundation.layout.BoxWithConstraints(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                val imgRatio = bmp.width.toFloat() / bmp.height.toFloat()
                val boxRatio = maxWidth.value / maxHeight.value
                val w = if (imgRatio >= boxRatio) maxWidth else maxHeight * imgRatio
                val h = if (imgRatio >= boxRatio) maxWidth / imgRatio else maxHeight
                Image(
                    bitmap = bmp,
                    contentDescription = "作业图片",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(w, h)
                        .onSizeChanged { imgW = it.width.toFloat(); imgH = it.height.toFloat() }
                        .graphicsLayer(
                            scaleX = scale,
                            scaleY = scale,
                            translationX = offset.x,
                            translationY = offset.y,
                        )
                        // 图片上吞掉点击，避免点图也退出
                        .pointerInput(Unit) {
                            androidx.compose.foundation.gestures.detectTapGestures { }
                        },
                )
            }
        } else {
            Text("加载中…", color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
        }
    }
}
