package com.anepse.app

import android.graphics.Paint as NativePaint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * One time bucket of price and volume data used by [PriceChart].
 *
 * @property time Unix timestamp in seconds, interpreted and labelled in UTC.
 * @property open Opening price of the bucket.
 * @property high Highest price of the bucket.
 * @property low Lowest price of the bucket.
 * @property close Closing (last) price of the bucket.
 * @property volume Traded volume for the bucket. Zero hides volume for that bucket.
 */
data class Candle(
    val time: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Long = 0,
)

/** Rendering style for [PriceChart]. */
enum class ChartMode { Line, Candle }

private const val MaxRenderedPoints = 800
private const val GridLevels = 5

private val GridColor = Color(0xFFE6EAEB)
private val AxisLabelColor = Color(0xFF8A9497)
private val CrosshairColor = Color(0xFF5A6C6E)
private val UpColor = Color(0xFF6DBC70)
private val DownColor = Color(0xFFFC5857)
private val TooltipBackground = Color(0xFF1F2A2D)
private val TooltipCaption = Color(0xFFBCC7C9)
private val NepseZone: TimeZone = TimeZone.getTimeZone("Asia/Kathmandu")

/**
 * Interactive NEPSE-style price chart with optional volume and press-to-scrub inspection.
 *
 * The chart fills the available width; pass a height through [modifier]. It draws in line or
 * candlestick mode, labels the price axis with five values, and places five Kathmandu-time labels along
 * the bottom. Pressing and dragging selects the nearest candle, draws a crosshair and tooltip, and
 * reports the selection through [onScrub]. Releasing the pointer reports `null`.
 *
 * [candles] are expected to be ordered oldest to newest. Lists larger than 800 entries are
 * downsampled for drawing while scrubbing still maps exactly to the original list positions.
 *
 * @param candles Price history to render.
 * @param modifier Modifier applied to the chart canvas. Supply the height here.
 * @param mode Line or candlestick rendering.
 * @param lineColor Colour of the close-price line in line mode.
 * @param fillColor Colour of the gradient area under the line. Alpha is honoured.
 * @param showVolume Reserves the lower part of the chart for volume bars when volume exists.
 * @param yLabelDecimals Number of decimals used for price labels and scrub tooltips.
 * @param onScrub Called with the selected candle while inspecting and with `null` on release.
 */
@Composable
fun PriceChart(
    candles: List<Candle>,
    modifier: Modifier = Modifier,
    mode: ChartMode = ChartMode.Line,
    lineColor: Color = Color(0xFFFC5857),
    fillColor: Color = Color(0x33FC5857),
    showVolume: Boolean = true,
    yLabelDecimals: Int = 1,
    onScrub: (Candle?) -> Unit = {},
) {
    val density = LocalDensity.current
    val chartData = remember(candles, mode) { buildChartData(candles, mode) }
    val yLabels = remember(chartData.bounds, yLabelDecimals) {
        buildYAxisLabels(chartData.bounds, yLabelDecimals)
    }
    val plotLeftPx = remember(yLabels, density) {
        val measuringPaint = NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
            textSize = with(density) { 9.sp.toPx() }
        }
        val widestLabel = yLabels.maxOfOrNull { measuringPaint.measureText(it) } ?: 0f
        max(
            with(density) { 44.dp.toPx() },
            widestLabel + with(density) { 10.dp.toPx() },
        )
    }
    var selectedIndex by remember(candles) { mutableIntStateOf(-1) }
    val selectedCandle = candles.getOrNull(selectedIndex)
    val tooltipLines = remember(selectedCandle, mode, yLabelDecimals) {
        selectedCandle?.let { buildTooltipLines(it, mode, yLabelDecimals) }.orEmpty()
    }
    val currentOnScrub by rememberUpdatedState(onScrub)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(candles, mode, plotLeftPx) {
                if (candles.isEmpty()) return@pointerInput
                val rightEdge = size.width - 8.dp.toPx()
                val plotWidth = (rightEdge - plotLeftPx).coerceAtLeast(1f)
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    try {
                        var index = nearestCandleIndex(
                            x = down.position.x,
                            plotLeft = plotLeftPx,
                            plotWidth = plotWidth,
                            count = candles.size,
                            mode = mode,
                        )
                        selectedIndex = index
                        currentOnScrub(candles.getOrNull(index))
                        down.consume()
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            index = nearestCandleIndex(
                                x = change.position.x,
                                plotLeft = plotLeftPx,
                                plotWidth = plotWidth,
                                count = candles.size,
                                mode = mode,
                            )
                            if (index != selectedIndex) {
                                selectedIndex = index
                                currentOnScrub(candles.getOrNull(index))
                            }
                            change.consume()
                        }
                    } finally {
                        if (selectedIndex >= 0) {
                            selectedIndex = -1
                            currentOnScrub(null)
                        }
                    }
                }
            }
    ) {
        val right = size.width - 8.dp.toPx()
        val left = plotLeftPx
        val top = 10.dp.toPx()
        val bottom = size.height - 22.dp.toPx()
        if (right <= left + 1f || bottom <= top + 1f) return@Canvas

        if (candles.isEmpty()) {
            drawGrid(left = left, right = right, top = top, bottom = bottom)
            drawEmptyMessage(left = left, right = right, top = top, bottom = bottom)
            return@Canvas
        }

        val bounds = chartData.bounds
        val hasVolume = showVolume && chartData.maxVolume > 0L
        val plotHeight = bottom - top
        val volumeAreaHeight = if (hasVolume) plotHeight * 0.18f else 0f
        val volumeGap = if (hasVolume) 6.dp.toPx() else 0f
        val priceBottom = bottom - volumeAreaHeight - volumeGap
        if (priceBottom <= top + 1f) return@Canvas
        val priceHeight = priceBottom - top
        val plotWidth = right - left

        fun priceY(value: Double): Float {
            val range = bounds.max - bounds.min
            if (range <= 1e-9) return top + priceHeight / 2f
            val fraction = ((value - bounds.min) / range).coerceIn(0.0, 1.0)
            return priceBottom - (fraction * priceHeight).toFloat()
        }

        drawGrid(left = left, right = right, top = top, bottom = priceBottom)

        if (hasVolume) {
            val maxVolume = chartData.maxVolume.toDouble()
            val slot = plotWidth / chartData.displayCandles.size
            val barWidth = (slot * 0.68f).coerceIn(1f, 12.dp.toPx())
            chartData.displayCandles.forEachIndexed { index, display ->
                val volume = display.candle.volume
                if (volume > 0L) {
                    val barHeight = (volume / maxVolume * volumeAreaHeight).toFloat()
                    val centerX = left + (index + 0.5f) * slot
                    val color = if (display.candle.close >= display.candle.open) UpColor else DownColor
                    drawRect(
                        color = color.copy(alpha = 0.35f),
                        topLeft = Offset(centerX - barWidth / 2f, bottom - barHeight),
                        size = Size(barWidth, barHeight),
                    )
                }
            }
        }

        when (mode) {
            ChartMode.Line -> {
                val points = chartData.linePoints
                if (points.isNotEmpty()) {
                    if (points.size == 1) {
                        val y = priceY(points.first().close)
                        drawLine(
                            color = lineColor,
                            start = Offset(left, y),
                            end = Offset(right, y),
                            strokeWidth = 1.8.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    } else {
                        val denominator = (candles.size - 1).toFloat()
                        val linePath = Path()
                        points.forEachIndexed { index, point ->
                            val x = left + point.index.toFloat() / denominator * plotWidth
                            val y = priceY(point.close)
                            if (index == 0) linePath.moveTo(x, y) else linePath.lineTo(x, y)
                        }
                        val firstX = left + points.first().index.toFloat() / denominator * plotWidth
                        val lastX = left + points.last().index.toFloat() / denominator * plotWidth
                        val fillPath = Path().apply {
                            addPath(linePath)
                            lineTo(lastX, priceBottom)
                            lineTo(firstX, priceBottom)
                            close()
                        }
                        drawPath(
                            path = fillPath,
                            brush = Brush.verticalGradient(
                                colors = listOf(fillColor, Color.Transparent),
                                startY = top,
                                endY = priceBottom,
                            ),
                        )
                        drawPath(
                            path = linePath,
                            color = lineColor,
                            style = Stroke(
                                width = 1.8.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            ),
                        )
                    }
                }
            }

            ChartMode.Candle -> {
                val slot = plotWidth / chartData.displayCandles.size
                val bodyWidth = (slot * 0.62f).coerceIn(2f, 12f)
                chartData.displayCandles.forEachIndexed { index, display ->
                    val candle = display.candle
                    val centerX = left + (index + 0.5f) * slot
                    val openY = priceY(candle.open)
                    val closeY = priceY(candle.close)
                    val highY = priceY(candle.high)
                    val lowY = priceY(candle.low)
                    val color = if (candle.close >= candle.open) UpColor else DownColor
                    drawLine(
                        color = color,
                        start = Offset(centerX, highY),
                        end = Offset(centerX, lowY),
                        strokeWidth = 1f,
                    )
                    val bodyTop = min(openY, closeY)
                    val bodyHeight = max(abs(closeY - openY), 1f)
                    drawRect(
                        color = color,
                        topLeft = Offset(centerX - bodyWidth / 2f, bodyTop),
                        size = Size(bodyWidth, bodyHeight),
                    )
                }
            }
        }

        val axisPaint = NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
            color = AxisLabelColor.toArgb()
            textSize = 9.sp.toPx()
            typeface = Typeface.DEFAULT
            isSubpixelText = true
        }
        drawYAxisLabels(
            labels = yLabels,
            paint = axisPaint,
            plotLeft = left,
            top = top,
            bottom = priceBottom,
        )
        drawXAxisLabels(
            labels = chartData.xLabels,
            paint = axisPaint,
            plotLeft = left,
            plotRight = right,
            plotBottom = bottom,
        )

        if (selectedCandle != null && selectedIndex in candles.indices) {
            val hairX = crosshairPositionX(
                mode = mode,
                selectedIndex = selectedIndex,
                candleCount = candles.size,
                displayCandles = chartData.displayCandles,
                plotLeft = left,
                plotWidth = plotWidth,
            )
            val closeY = priceY(selectedCandle.close)
            drawLine(
                color = CrosshairColor,
                start = Offset(hairX, top),
                end = Offset(hairX, bottom),
                strokeWidth = 1f,
                pathEffect = PathEffect.dashPathEffect(
                    floatArrayOf(4.dp.toPx(), 4.dp.toPx()),
                    0f,
                ),
            )
            drawCircle(
                color = Color.White,
                radius = 5.dp.toPx(),
                center = Offset(hairX, closeY),
            )
            val dotColor = when {
                mode == ChartMode.Candle && selectedCandle.close < selectedCandle.open -> DownColor
                mode == ChartMode.Candle -> UpColor
                else -> lineColor
            }
            drawCircle(
                color = dotColor,
                radius = 3.dp.toPx(),
                center = Offset(hairX, closeY),
            )
            if (tooltipLines.isNotEmpty()) {
                drawTooltip(
                    lines = tooltipLines,
                    anchorX = hairX,
                    plotLeft = left,
                    plotRight = right,
                    plotTop = top,
                )
            }
        }
    }
}

private data class PriceBounds(val min: Double, val max: Double)

private data class LinePoint(val index: Int, val close: Double)

private data class DisplayCandle(
    val candle: Candle,
    val startIndex: Int,
    val endIndexExclusive: Int,
)

private data class ChartData(
    val bounds: PriceBounds,
    val linePoints: List<LinePoint>,
    val displayCandles: List<DisplayCandle>,
    val maxVolume: Long,
    val xLabels: List<String>,
)

private fun buildChartData(candles: List<Candle>, mode: ChartMode): ChartData {
    if (candles.isEmpty()) {
        return ChartData(
            bounds = PriceBounds(0.0, 1.0),
            linePoints = emptyList(),
            displayCandles = emptyList(),
            maxVolume = 0L,
            xLabels = emptyList(),
        )
    }
    val displayCandles = aggregateCandles(candles, MaxRenderedPoints)
    return ChartData(
        bounds = buildPriceBounds(candles, mode),
        linePoints = sampleLinePoints(candles),
        displayCandles = displayCandles,
        maxVolume = displayCandles.maxOfOrNull { it.candle.volume } ?: 0L,
        xLabels = buildXAxisLabels(candles),
    )
}

private fun sampleLinePoints(candles: List<Candle>): List<LinePoint> {
    if (candles.isEmpty()) return emptyList()
    if (candles.size <= MaxRenderedPoints) {
        return candles.mapIndexed { index, candle -> LinePoint(index, candle.close) }
    }
    val result = ArrayList<LinePoint>(MaxRenderedPoints)
    val lastIndex = candles.lastIndex
    for (index in 0 until MaxRenderedPoints) {
        val sourceIndex = (index.toLong() * lastIndex / (MaxRenderedPoints - 1)).toInt()
        result += LinePoint(sourceIndex, candles[sourceIndex].close)
    }
    return result
}

private fun aggregateCandles(candles: List<Candle>, maxCount: Int): List<DisplayCandle> {
    if (candles.isEmpty()) return emptyList()
    val bucketCount = min(candles.size, maxCount)
    val result = ArrayList<DisplayCandle>(bucketCount)
    for (bucket in 0 until bucketCount) {
        val start = bucket * candles.size / bucketCount
        val endExclusive = (bucket + 1) * candles.size / bucketCount
        val first = candles[start]
        val last = candles[endExclusive - 1]
        var high = first.high
        var low = first.low
        var volume = 0L
        for (index in start until endExclusive) {
            high = max(high, candles[index].high)
            low = min(low, candles[index].low)
            volume += candles[index].volume
        }
        val merged = Candle(
            time = last.time,
            open = first.open,
            high = high,
            low = low,
            close = last.close,
            volume = volume,
        )
        result += DisplayCandle(
            candle = merged,
            startIndex = start,
            endIndexExclusive = endExclusive,
        )
    }
    return result
}

private fun buildPriceBounds(candles: List<Candle>, mode: ChartMode): PriceBounds {
    var minimum = Double.POSITIVE_INFINITY
    var maximum = Double.NEGATIVE_INFINITY
    for (candle in candles) {
        val low = if (mode == ChartMode.Line) candle.close else min(candle.low, candle.close)
        val high = if (mode == ChartMode.Line) candle.close else max(candle.high, candle.close)
        if (low.isFinite()) minimum = min(minimum, low)
        if (high.isFinite()) maximum = max(maximum, high)
    }
    if (!minimum.isFinite() || !maximum.isFinite()) return PriceBounds(0.0, 1.0)
    if (maximum - minimum <= 1e-9) {
        val padding = max(abs(minimum) * 0.01, 1.0)
        return PriceBounds(minimum - padding, maximum + padding)
    }
    val padding = (maximum - minimum) * 0.06
    return PriceBounds(minimum - padding, maximum + padding)
}

private fun buildYAxisLabels(bounds: PriceBounds, decimals: Int): List<String> {
    val stepCount = (GridLevels - 1).toDouble()
    return (0 until GridLevels).map { index ->
        val value = bounds.max - (bounds.max - bounds.min) * index / stepCount
        formatPrice(if (abs(value) < 1e-9) 0.0 else value, decimals)
    }
}

private fun buildXAxisLabels(candles: List<Candle>): List<String> {
    if (candles.isEmpty()) return emptyList()
    val firstTime = candles.first().time
    val lastTime = candles.last().time
    val span = lastTime - firstTime
    val pattern = if (span <= 36L * 60L * 60L) "h:mm a" else "MMM d"
    val formatter = SimpleDateFormat(pattern, Locale.US).apply { timeZone = NepseZone }
    return (0 until GridLevels).map { index ->
        val time = if (span == 0L) firstTime else firstTime + span * index / (GridLevels - 1)
        formatter.format(Date(time * 1000L))
    }
}

private fun buildTooltipLines(candle: Candle, mode: ChartMode, decimals: Int): List<String> {
    val formatter = SimpleDateFormat("MMM d, h:mm a", Locale.US).apply { timeZone = NepseZone }
    val caption = formatter.format(Date(candle.time * 1000L))
    return if (mode == ChartMode.Line) {
        listOf(caption, formatPrice(candle.close, decimals))
    } else {
        listOf(
            caption,
            "O ${formatPrice(candle.open, decimals)}   H ${formatPrice(candle.high, decimals)}",
            "L ${formatPrice(candle.low, decimals)}   C ${formatPrice(candle.close, decimals)}",
        )
    }
}

private fun formatPrice(value: Double, decimals: Int): String {
    val safeDecimals = decimals.coerceIn(0, 6)
    return String.format(Locale.US, "%.${safeDecimals}f", value)
}

private fun nearestCandleIndex(
    x: Float,
    plotLeft: Float,
    plotWidth: Float,
    count: Int,
    mode: ChartMode,
): Int {
    if (count <= 0) return -1
    if (count == 1) return 0
    val fraction = ((x - plotLeft) / plotWidth).coerceIn(0f, 1f)
    return if (mode == ChartMode.Line) {
        (fraction * (count - 1)).roundToInt().coerceIn(0, count - 1)
    } else {
        (fraction * count - 0.5f).roundToInt().coerceIn(0, count - 1)
    }
}

private fun crosshairPositionX(
    mode: ChartMode,
    selectedIndex: Int,
    candleCount: Int,
    displayCandles: List<DisplayCandle>,
    plotLeft: Float,
    plotWidth: Float,
): Float {
    if (candleCount <= 1) return plotLeft + plotWidth / 2f
    if (mode == ChartMode.Line) {
        return plotLeft + selectedIndex.toFloat() / (candleCount - 1) * plotWidth
    }
    val displayIndex = findDisplayIndex(displayCandles, selectedIndex)
    if (displayIndex < 0) return plotLeft + plotWidth / 2f
    val slot = plotWidth / displayCandles.size
    return plotLeft + (displayIndex + 0.5f) * slot
}

private fun findDisplayIndex(displayCandles: List<DisplayCandle>, originalIndex: Int): Int {
    var low = 0
    var high = displayCandles.lastIndex
    while (low <= high) {
        val middle = (low + high) / 2
        val bucket = displayCandles[middle]
        when {
            originalIndex < bucket.startIndex -> high = middle - 1
            originalIndex >= bucket.endIndexExclusive -> low = middle + 1
            else -> return middle
        }
    }
    return -1
}

private fun DrawScope.drawGrid(left: Float, right: Float, top: Float, bottom: Float) {
    val height = bottom - top
    for (index in 0 until GridLevels) {
        val y = top + height * index / (GridLevels - 1).toFloat()
        drawLine(
            color = GridColor,
            start = Offset(left, y),
            end = Offset(right, y),
            strokeWidth = 1f,
        )
    }
}

private fun DrawScope.drawEmptyMessage(left: Float, right: Float, top: Float, bottom: Float) {
    val paint = NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
        color = AxisLabelColor.toArgb()
        textSize = 10.sp.toPx()
        textAlign = NativePaint.Align.CENTER
        typeface = Typeface.DEFAULT
        isSubpixelText = true
    }
    val metrics = paint.fontMetrics
    val centerX = (left + right) / 2f
    val baseline = (top + bottom) / 2f - (metrics.ascent + metrics.descent) / 2f
    drawContext.canvas.nativeCanvas.drawText("No chart data", centerX, baseline, paint)
}

private fun DrawScope.drawYAxisLabels(
    labels: List<String>,
    paint: NativePaint,
    plotLeft: Float,
    top: Float,
    bottom: Float,
) {
    if (labels.isEmpty()) return
    val canvas = drawContext.canvas.nativeCanvas
    paint.textAlign = NativePaint.Align.RIGHT
    val metrics = paint.fontMetrics
    val baselineOffset = -(metrics.ascent + metrics.descent) / 2f
    val step = (bottom - top) / (GridLevels - 1).toFloat()
    labels.forEachIndexed { index, label ->
        canvas.drawText(
            label,
            plotLeft - 6.dp.toPx(),
            top + step * index + baselineOffset,
            paint,
        )
    }
}

private fun DrawScope.drawXAxisLabels(
    labels: List<String>,
    paint: NativePaint,
    plotLeft: Float,
    plotRight: Float,
    plotBottom: Float,
) {
    if (labels.isEmpty()) return
    val canvas = drawContext.canvas.nativeCanvas
    val step = (plotRight - plotLeft) / (labels.size - 1).coerceAtLeast(1).toFloat()
    val baseline = plotBottom + 15.dp.toPx()
    labels.forEachIndexed { index, label ->
        paint.textAlign = when (index) {
            0 -> NativePaint.Align.LEFT
            labels.lastIndex -> NativePaint.Align.RIGHT
            else -> NativePaint.Align.CENTER
        }
        canvas.drawText(label, plotLeft + step * index, baseline, paint)
    }
}

private fun DrawScope.drawTooltip(
    lines: List<String>,
    anchorX: Float,
    plotLeft: Float,
    plotRight: Float,
    plotTop: Float,
) {
    if (lines.isEmpty()) return
    val horizontalPadding = 7.dp.toPx()
    val verticalPadding = 5.dp.toPx()
    val lineGap = 2.dp.toPx()
    val availableWidth = (plotRight - plotLeft - 8.dp.toPx()).coerceAtLeast(1f)
    val paint = NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.DEFAULT
        isSubpixelText = true
        textSize = 9.sp.toPx()
    }
    var widestLine = lines.maxOf { paint.measureText(it) }
    var bubbleWidth = widestLine + horizontalPadding * 2f
    if (bubbleWidth > availableWidth) {
        val scale = availableWidth / bubbleWidth
        paint.textSize = (paint.textSize * scale).coerceAtLeast(7.sp.toPx())
        widestLine = lines.maxOf { paint.measureText(it) }
        bubbleWidth = min(widestLine + horizontalPadding * 2f, availableWidth)
    }
    val lineHeight = paint.textSize + lineGap
    val bubbleHeight = lines.size * lineHeight - lineGap + verticalPadding * 2f
    val minimumLeft = plotLeft + 2.dp.toPx()
    val maximumLeft = max(minimumLeft, plotRight - bubbleWidth - 2.dp.toPx())
    val sideOffset = 10.dp.toPx()
    val preferredLeft = if (anchorX + sideOffset + bubbleWidth <= plotRight - 2.dp.toPx()) {
        anchorX + sideOffset
    } else {
        anchorX - sideOffset - bubbleWidth
    }
    val bubbleLeft = preferredLeft.coerceIn(minimumLeft, maximumLeft)
    val bubbleTop = plotTop + 4.dp.toPx()
    drawRoundRect(
        color = TooltipBackground.copy(alpha = 0.94f),
        topLeft = Offset(bubbleLeft, bubbleTop),
        size = Size(bubbleWidth, bubbleHeight),
        cornerRadius = CornerRadius(6.dp.toPx()),
    )
    val canvas = drawContext.canvas.nativeCanvas
    paint.textAlign = NativePaint.Align.LEFT
    val metrics = paint.fontMetrics
    lines.forEachIndexed { index, line ->
        paint.color = if (index == 0) TooltipCaption.toArgb() else Color.White.toArgb()
        val baseline = bubbleTop + verticalPadding - metrics.ascent + index * lineHeight
        canvas.drawText(line, bubbleLeft + horizontalPadding, baseline, paint)
    }
}

/**
 * Compact open/high/low/close row intended to sit above [PriceChart] while scrubbing.
 *
 * Values are bold and coloured by direction; labels stay grey. When [candle] is null the row
 * shows em-dash placeholders so the surrounding layout does not jump. Values use two decimals
 * and never use grouping separators.
 *
 * @param candle Candle currently selected by the chart, or `null` when not scrubbing.
 * @param upColor Value colour when close is greater than or equal to open.
 * @param downColor Value colour when close is below open.
 * @param modifier Modifier applied to the row.
 */
@Composable
fun ChartPeriodHeader(
    candle: Candle?,
    upColor: Color = Color(0xFF6DBC70),
    downColor: Color = Color(0xFFFC5857),
    modifier: Modifier = Modifier,
) {
    val valueColor = when {
        candle == null -> AxisLabelColor
        candle.close >= candle.open -> upColor
        else -> downColor
    }
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OhlcValue(
            label = "O",
            value = candle?.open,
            valueColor = valueColor,
            modifier = Modifier.weight(1f),
        )
        OhlcValue(
            label = "H",
            value = candle?.high,
            valueColor = valueColor,
            modifier = Modifier.weight(1f),
        )
        OhlcValue(
            label = "L",
            value = candle?.low,
            valueColor = valueColor,
            modifier = Modifier.weight(1f),
        )
        OhlcValue(
            label = "C",
            value = candle?.close,
            valueColor = valueColor,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun OhlcValue(
    label: String,
    value: Double?,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = AxisLabelColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
        Text(
            text = value?.let { formatPrice(it, 2) } ?: "—",
            color = valueColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
