package com.gokhanrgn.yedekleme.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

@Composable
private fun grow(key: Any): Float {
    val progress = remember(key) { Animatable(0f) }
    LaunchedEffect(key) { progress.animateTo(1f, tween(900)) }
    return progress.value
}

@Composable
fun DonutChart(values: List<Pair<Color, Int>>, modifier: Modifier = Modifier) {
    val total = values.sumOf { it.second }
    val p = grow(values)
    val track = MaterialTheme.colorScheme.surfaceVariant
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(10.dp)) {
            val stroke = Stroke(18.dp.toPx(), cap = StrokeCap.Butt)
            drawArc(track, 0f, 360f, false, style = stroke)
            var start = -90f
            if (total > 0) values.forEach { (color, value) ->
                val sweep = 360f * value / total
                drawArc(color, start, sweep * p, false, style = stroke)
                start += sweep
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$total", style = MaterialTheme.typography.headlineSmall)
            Text("öğe", style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
fun BarChart(values: List<Long>, modifier: Modifier = Modifier) {
    val max = (values.maxOrNull() ?: 0L).coerceAtLeast(1L)
    val p = grow(values)
    val color = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        val slot = size.width / values.size.coerceAtLeast(7)
        values.forEachIndexed { i, v ->
            val h = (size.height * v / max * p).coerceAtLeast(4.dp.toPx())
            drawRoundRect(
                color,
                topLeft = Offset(i * slot + slot * 0.2f, size.height - h),
                size = Size(slot * 0.6f, h),
                cornerRadius = CornerRadius(6.dp.toPx())
            )
        }
    }
}
