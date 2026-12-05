package dev.paceguard.app.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import dev.paceguard.app.ui.theme.PaceGuardColors
import dev.paceguard.app.ui.theme.PaceGuardType
import dev.paceguard.app.ui.theme.isExtraLargeFontScale
import dev.paceguard.shared.engine.RunningAnalyticsMath
import dev.paceguard.shared.engine.ZoneTimeSlice
import dev.paceguard.shared.model.DistanceUnit
import dev.paceguard.shared.model.HrSample
import dev.paceguard.shared.model.SpeedSample
import dev.paceguard.shared.model.SplitRecord

@Composable
fun HrZoneDistributionBar(
    slices: List<ZoneTimeSlice>,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val totalSec = slices.sumOf { it.durationSec }.coerceAtLeast(1L)
    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (compact) 8.dp else 14.dp)
        ) {
            val gapPx = 2.dp.toPx()
            val nonZero = slices.filter { it.durationSec > 0L }
            if (nonZero.isEmpty()) {
                drawRoundRect(
                    color = PaceGuardColors.ElevatedSurface,
                    size = size,
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                )
                return@Canvas
            }
            val totalGap = gapPx * (nonZero.size - 1).coerceAtLeast(0)
            val usableWidth = (size.width - totalGap).coerceAtLeast(1f)
            var x = 0f
            nonZero.forEach { slice ->
                val frac = slice.durationSec.toFloat() / totalSec.toFloat()
                val w = (usableWidth * frac).coerceAtLeast(2f)
                drawRect(
                    color = PaceGuardColors.zoneColor(slice.zone),
                    topLeft = Offset(x, 0f),
                    size = Size(w, size.height)
                )
                x += w + gapPx
            }
        }

        if (!compact) {
            Spacer(modifier = Modifier.height(10.dp))
            val extraLarge = isExtraLargeFontScale()
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                slices.forEach { slice ->
                    if (extraLarge) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .background(
                                            PaceGuardColors.zoneColor(slice.zone),
                                            RoundedCornerShape(1.dp)
                                        )
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Z${slice.zone} ${slice.label}",
                                    style = PaceGuardType.MetricHeader.copy(color = PaceGuardColors.TextPrimary)
                                )
                            }
                            Text(
                                text = "${RunningAnalyticsMath.formatDuration(slice.durationSec)}  (${"%4.1f%%".format(slice.percentage)})",
                                style = PaceGuardType.NumericSmall.copy(color = PaceGuardColors.TextSecondary),
                                modifier = Modifier.padding(start = 16.dp)
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .background(
                                            PaceGuardColors.zoneColor(slice.zone),
                                            RoundedCornerShape(1.dp)
                                        )
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Z${slice.zone} ${slice.label}",
                                    style = PaceGuardType.MetricHeader.copy(color = PaceGuardColors.TextPrimary)
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = RunningAnalyticsMath.formatDuration(slice.durationSec),
                                    style = PaceGuardType.NumericSmall.copy(color = PaceGuardColors.TextSecondary)
                                )
                                Text(
                                    text = "%4.1f%%".format(slice.percentage),
                                    style = PaceGuardType.NumericSmall
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PaceHrDualSparkline(
    hrSeries: List<HrSample>,
    speedSeries: List<SpeedSample>,
    modifier: Modifier = Modifier
) {
    val hrValues = hrSeries.map { it.bpm.toFloat() }
    val speedValues = speedSeries.map { it.metersPerSec.toFloat() }

    val minHr = hrValues.minOrNull() ?: 90f
    val maxHr = (hrValues.maxOrNull() ?: 180f).coerceAtLeast(minHr + 5f)
    val minSpd = speedValues.minOrNull() ?: 1.0f
    val maxSpd = (speedValues.maxOrNull() ?: 4.0f).coerceAtLeast(minSpd + 0.5f)

    Column(modifier = modifier.fillMaxWidth()) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "PACE (LIME) // HR (CYAN)",
                style = PaceGuardType.MetricHeader,
                modifier = Modifier.weight(1f, fill = true)
            )
            Text(
                text = if (hrValues.isNotEmpty()) {
                    "HR ${minHr.toInt()}–${maxHr.toInt()} BPM"
                } else {
                    "NO SERIES"
                },
                style = PaceGuardType.NumericSmall.copy(color = PaceGuardColors.Zone2)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
        ) {
            // Subtle horizontal hairlines
            for (i in 0..3) {
                val y = (size.height / 3f) * i
                drawLine(
                    color = PaceGuardColors.HairlineBorder,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.dp.toPx()
                )
            }

            if (speedValues.size >= 2) {
                val speedPath = Path()
                speedValues.forEachIndexed { idx, v ->
                    val x = (idx.toFloat() / (speedValues.size - 1).toFloat()) * size.width
                    val norm = ((v - minSpd) / (maxSpd - minSpd)).coerceIn(0f, 1f)
                    val y = size.height - (norm * (size.height - 8.dp.toPx()) + 4.dp.toPx())
                    if (idx == 0) speedPath.moveTo(x, y) else speedPath.lineTo(x, y)
                }
                drawPath(
                    path = speedPath,
                    color = PaceGuardColors.SignalLime,
                    style = Stroke(
                        width = 1.8.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }

            if (hrValues.size >= 2) {
                val hrPath = Path()
                hrValues.forEachIndexed { idx, v ->
                    val x = (idx.toFloat() / (hrValues.size - 1).toFloat()) * size.width
                    val norm = ((v - minHr) / (maxHr - minHr)).coerceIn(0f, 1f)
                    val y = size.height - (norm * (size.height - 8.dp.toPx()) + 4.dp.toPx())
                    if (idx == 0) hrPath.moveTo(x, y) else hrPath.lineTo(x, y)
                }
                drawPath(
                    path = hrPath,
                    color = PaceGuardColors.Zone2,
                    style = Stroke(
                        width = 1.8.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IntervalSplitBarChart(
    splits: List<SplitRecord>,
    modifier: Modifier = Modifier,
    distanceUnit: DistanceUnit = DistanceUnit.KM
) {
    if (splits.isEmpty()) return
    val paces = splits.mapNotNull { it.avgPaceSecPerKm }
    val slowest = (paces.maxOrNull() ?: 600).coerceAtLeast(300)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        splits.forEach { split ->
            val durSec = ((split.endEpochMs - split.startEpochMs) / 1000L).coerceAtLeast(0L)
            val barColor = when {
                split.targetHrCeilingBpm != null && split.avgHrBpm != null &&
                    split.avgHrBpm!! > split.targetHrCeilingBpm!! -> PaceGuardColors.Zone4
                split.blockType.name == "RUN" -> PaceGuardColors.SignalLime
                else -> PaceGuardColors.Zone1
            }
            val ratio = split.avgPaceSecPerKm?.let { p ->
                (1f - ((p - 180f) / (slowest - 180f).coerceAtLeast(60f))).coerceIn(0.18f, 1f)
            } ?: 0.2f

            Column {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "#${split.blockIndex + 1} ${split.blockLabel}",
                        style = PaceGuardType.MetricHeader.copy(color = PaceGuardColors.TextPrimary),
                        modifier = Modifier.weight(1f, fill = true)
                    )
                    Text(
                        text = "${RunningAnalyticsMath.formatPace(split.avgPaceSecPerKm, distanceUnit)} ${RunningAnalyticsMath.paceUnitLabel(distanceUnit)}  |  ${split.avgHrBpm ?: "--"} BPM  |  ${RunningAnalyticsMath.formatDuration(durSec)}",
                        style = PaceGuardType.NumericSmall.copy(color = PaceGuardColors.TextSecondary)
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                ) {
                    drawRect(
                        color = PaceGuardColors.ElevatedSurface,
                        size = size
                    )
                    drawRect(
                        color = barColor,
                        size = Size(size.width * ratio, size.height)
                    )
                }
            }
        }
    }
}
