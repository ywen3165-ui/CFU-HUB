package com.campushub.core.designsystem

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 顶层导航 dock 占用的空间：
 * - [bottom]：手机底部浮动 dock 的总高度（含手势条与留白），滚动内容底部需额外留出；
 * - [start]：平板左侧 dock 的宽度（含边距），内容需从右侧开始。
 *
 * 二级页面不显示 dock，默认值为 0。
 */
data class DockInsets(
    val bottom: Dp = 0.dp,
    val start: Dp = 0.dp,
)

val LocalDockInsets = compositionLocalOf { DockInsets() }

/**
 * 顶层页面容器：平板宽屏时避开左侧 dock，并把内容限制在可读宽度内居中。
 * 手机竖屏下与直接放置内容一致。
 */
@Composable
fun DockContentFrame(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val insets = LocalDockInsets.current
    Box(
        modifier = modifier.fillMaxSize().padding(start = insets.start),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .widthIn(max = 920.dp)
                .fillMaxWidth(),
        ) {
            content()
        }
    }
}
