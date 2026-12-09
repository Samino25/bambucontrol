package com.example.bambucontrol.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Locale

/**
 * Natívny farebný čiarový graf v Jetpack Compose (bez externých knižníc).
 * Vykresľuje sa len pri otvorenej obrazovke z 10-sekundových vzoriek uložených v SQLite.
 */
@Composable
fun MetricLineChartCard(
    title: String,
    currentValueText: String,
    values: List<Double>,
    unitSuffix: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = currentValueText,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = accentColor
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (values.size < 2) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(145.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Zbieram 10-sekundové vzorky pre graf...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                val minVal = values.minOrNull() ?: 0.0
                val maxVal = values.maxOrNull() ?: 1.0
                val range = (maxVal - minVal).coerceAtLeast(0.001)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formatAxisValue(maxVal, unitSuffix),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${values.size} vzoriek (á 10 s)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(145.dp)
                ) {
                    val width = size.width
                    val height = size.height
                    val topPad = 8.dp.toPx()
                    val bottomPad = 8.dp.toPx()
                    val usableHeight = (height - topPad - bottomPad).coerceAtLeast(1f)

                    // Jemná vodorovná mriežka (4 úrovne)
                    for (i in 0..3) {
                        val y = topPad + (usableHeight / 3f) * i
                        drawLine(
                            color = gridColor,
                            start = Offset(0f, y),
                            end = Offset(width, y),
                            strokeWidth = 1.dp.toPx()
                        )
                    }

                    // Prepočet hodnôt na súradnice na plátne
                    val stepX = width / (values.size - 1).coerceAtLeast(1)
                    val points = values.mapIndexed { index, value ->
                        val normalized = ((value - minVal) / range).toFloat().coerceIn(0f, 1f)
                        Offset(
                            x = index * stepX,
                            y = topPad + usableHeight * (1f - normalized)
                        )
                    }

                    val linePath = Path().apply {
                        moveTo(points.first().x, points.first().y)
                        for (i in 1 until points.size) {
                            val prev = points[i - 1]
                            val curr = points[i]
                            val midX = (prev.x + curr.x) / 2f
                            cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
                        }
                    }

                    // Farebná gradientová výplň pod krivkou
                    val fillPath = Path().apply {
                        addPath(linePath)
                        lineTo(points.last().x, height)
                        lineTo(points.first().x, height)
                        close()
                    }

                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                accentColor.copy(alpha = 0.32f),
                                accentColor.copy(alpha = 0.02f)
                            ),
                            startY = topPad,
                            endY = height
                        )
                    )

                    // Hlavná farebná krivka
                    drawPath(
                        path = linePath,
                        color = accentColor,
                        style = Stroke(
                            width = 2.6.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )

                    // Zvýraznený posledný (aktuálny) bod
                    val lastPoint = points.last()
                    drawCircle(
                        color = accentColor,
                        radius = 4.5.dp.toPx(),
                        center = lastPoint
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Min: ${formatAxisValue(minVal, unitSuffix)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun formatAxisValue(value: Double, unitSuffix: String): String {
    val pattern = if (unitSuffix == "kWh") "%.3f %s" else "%.1f %s"
    return String.format(Locale.US, pattern, value, unitSuffix)
}
