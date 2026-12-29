package com.campushub.feature.chaoxing

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 课表背景图的手动裁切/缩放弹窗：
 * - 初始按「完整显示」（Fit）放入裁切框，不会自动裁切；
 * - 可双指缩放、拖动，或用下方滑杆缩放，自己决定保留哪一块；
 * - 裁切框比例与课表背景区域一致，确认后按框内画面生成新的背景图。
 */
@Composable
internal fun BackgroundCropDialog(
    bitmap: Bitmap,
    aspect: Float,
    onDismiss: () -> Unit,
    onConfirm: (Bitmap) -> Unit,
) {
    val safeAspect = aspect.coerceIn(0.4f, 2.5f)
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    var frameSize by remember { mutableStateOf(IntSize.Zero) }
    var scale by remember(bitmap) { mutableStateOf(1f) }
    var offset by remember(bitmap) { mutableStateOf(Offset.Zero) }
    val bgColor = MaterialTheme.colorScheme.background
    val bgArgb = bgColor.toArgb()
    val frameHeight = 320.dp

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = "手动裁切背景图",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "双指缩放、拖动调整位置；不放大时完整显示整张图，不会自动裁切",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
                )
                Box(
                    modifier = Modifier.fillMaxWidth().height(frameHeight),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .aspectRatio(safeAspect)
                            .clip(RoundedCornerShape(14.dp))
                            .background(bgColor)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                            .onSizeChanged { frameSize = it }
                            .pointerInput(bitmap, frameSize) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val nextScale = (scale * zoom).coerceIn(1f, 4f)
                                    scale = nextScale
                                    offset = clampCropOffset(offset + pan, nextScale, bitmap, frameSize)
                                }
                            },
                    ) {
                        Canvas(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
                            val fw = size.width
                            val fh = size.height
                            if (fw <= 0f || fh <= 0f) return@Canvas
                            val fit = minOf(fw / bitmap.width, fh / bitmap.height)
                            val total = fit * scale
                            val dw = bitmap.width * total
                            val dh = bitmap.height * total
                            val left = (fw - dw) / 2f + offset.x
                            val top = (fh - dh) / 2f + offset.y
                            drawImage(
                                image = imageBitmap,
                                dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                                dstSize = IntSize(
                                    dw.roundToInt().coerceAtLeast(1),
                                    dh.roundToInt().coerceAtLeast(1),
                                ),
                                filterQuality = FilterQuality.Medium,
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "缩放",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Slider(
                        value = scale,
                        onValueChange = {
                            scale = it
                            offset = clampCropOffset(offset, it, bitmap, frameSize)
                        },
                        valueRange = 1f..4f,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    )
                    Text(
                        text = String.format(Locale.ROOT, "%.1fx", scale),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = {
                            scale = 1f
                            offset = Offset.Zero
                        },
                    ) { Text("重置") }
                    TextButton(
                        onClick = {
                            scale = (scale - 0.25f).coerceAtLeast(1f)
                            offset = clampCropOffset(offset, scale, bitmap, frameSize)
                        },
                    ) { Text("缩小") }
                    TextButton(
                        onClick = {
                            scale = (scale + 0.25f).coerceAtMost(4f)
                            offset = clampCropOffset(offset, scale, bitmap, frameSize)
                        },
                    ) { Text("放大") }
                    androidx.compose.foundation.layout.Spacer(modifier = Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("取消") }
                    Button(
                        onClick = {
                            val cropped = renderCroppedBackground(
                                source = bitmap,
                                aspect = safeAspect,
                                scale = scale,
                                offset = offset,
                                frameSize = frameSize,
                                backgroundColor = bgArgb,
                            )
                            onConfirm(cropped)
                        },
                        modifier = Modifier.padding(start = 6.dp),
                    ) { Text("使用这张") }
                }
            }
        }
    }
}

/** 把偏移限制在画面内：图片比裁切框大时不能拖出空白；比框小时居中 */
internal fun clampCropOffset(
    offset: Offset,
    scale: Float,
    bitmap: Bitmap,
    frameSize: IntSize,
): Offset {
    if (frameSize.width <= 0 || frameSize.height <= 0) return Offset.Zero
    val fw = frameSize.width.toFloat()
    val fh = frameSize.height.toFloat()
    val fit = minOf(fw / bitmap.width, fh / bitmap.height)
    val total = fit * scale
    val dw = bitmap.width * total
    val dh = bitmap.height * total
    val maxX = maxOf(0f, (dw - fw) / 2f)
    val maxY = maxOf(0f, (dh - fh) / 2f)
    return Offset(offset.x.coerceIn(-maxX, maxX), offset.y.coerceIn(-maxY, maxY))
}

/** 按裁切框内容生成新背景图（1080 宽，空白处填页面底色） */
internal fun renderCroppedBackground(
    source: Bitmap,
    aspect: Float,
    scale: Float,
    offset: Offset,
    frameSize: IntSize,
    backgroundColor: Int,
): Bitmap {
    val outW = 1080
    val outH = (outW / aspect).roundToInt().coerceAtLeast(1)
    val output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(output)
    canvas.drawColor(backgroundColor)

    val fw = frameSize.width.toFloat().takeIf { it > 0f } ?: 1f
    val fh = frameSize.height.toFloat().takeIf { it > 0f } ?: 1f
    val ratio = outW / fw
    val fit = minOf(fw / source.width, fh / source.height)
    val total = fit * scale
    val dw = source.width * total
    val dh = source.height * total
    val left = (fw - dw) / 2f + offset.x
    val top = (fh - dh) / 2f + offset.y

    val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    canvas.save()
    canvas.scale(ratio, ratio)
    canvas.drawBitmap(source, null, RectF(left, top, left + dw, top + dh), paint)
    canvas.restore()
    return output
}
