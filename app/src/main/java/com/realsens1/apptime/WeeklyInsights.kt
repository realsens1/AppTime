package com.realsens1.apptime

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.realsens1.apptime.data.DailyUsage
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun WeeklyInsightsScreen(rows: List<DailyUsage>, label: (String) -> String, timeFormat: String, animations: Boolean = true) {
    val zone = remember { ZoneId.systemDefault() }
    val today = remember { LocalDate.now(zone) }
    val days = remember(today) { (6 downTo 0).map { today.minusDays(it.toLong()) } }
    val dailyTotals = remember(rows, days, zone) {
        days.associateWith { date ->
            val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
            val end = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            rows.filter { it.dayStart >= start && it.dayStart < end }.sumOf { it.usageMillis }
        }
    }
    var selectedDay by remember(days) { mutableStateOf(today) }
    val selectedStart = selectedDay.atStartOfDay(zone).toInstant().toEpochMilli()
    val selectedEnd = selectedDay.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val selectedApps = remember(rows, selectedDay) {
        rows.filter { it.dayStart >= selectedStart && it.dayStart < selectedEnd }
            .groupBy { it.packageName }
            .mapValues { it.value.sumOf { row -> row.usageMillis } }
            .toList().sortedByDescending { it.second }
    }
    val total = dailyTotals.values.sum()
    val average = total / 7L
    val previousStart = today.minusDays(13).atStartOfDay(zone).toInstant().toEpochMilli()
    val previousEnd = today.minusDays(6).atStartOfDay(zone).toInstant().toEpochMilli()
    val previousTotal = rows.filter { it.dayStart >= previousStart && it.dayStart < previousEnd }.sumOf { it.usageMillis }
    val weekChange = if (previousTotal > 0L) ((total - previousTotal).toDouble() / previousTotal * 100.0).roundToInt() else null
    val weekdays = days.filter { it.dayOfWeek.value <= 5 }.mapNotNull { dailyTotals[it] }
    val weekends = days.filter { it.dayOfWeek.value >= 6 }.mapNotNull { dailyTotals[it] }
    val weekdayAverage = if (weekdays.isEmpty()) 0L else weekdays.sum() / weekdays.size
    val weekendAverage = if (weekends.isEmpty()) 0L else weekends.sum() / weekends.size
    val maxValue = (dailyTotals.values.maxOrNull() ?: 0L).coerceAtLeast(1L)
    val animatedBars = days.map { date ->
        animateFloatAsState(
            targetValue = (dailyTotals[date] ?: 0L).toFloat() / maxValue.toFloat(),
            animationSpec = if (animations) tween(durationMillis = 700) else androidx.compose.animation.core.snap(),
            label = "weeklyBar"
        ).value
    }
    val mostActive = dailyTotals.maxByOrNull { it.value }?.takeIf { it.value > 0L }
    val quietest = dailyTotals.filterValues { it > 0L }.minByOrNull { it.value }
    val accent = MaterialTheme.colorScheme.primary

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Weekly insights", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("See which days take up most of your screen time.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("LAST 7 DAYS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
                Text(formatDuration(total, timeFormat), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                Text("Average ${formatDuration(average, timeFormat)} per day", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    when {
                        weekChange == null -> "Previous-week comparison appears once older records are available."
                        weekChange > 0 -> "${weekChange}% more screen time than the previous 7 days"
                        weekChange < 0 -> "${-weekChange}% less screen time than the previous 7 days"
                        else -> "Same screen time as the previous 7 days"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Canvas(Modifier.fillMaxWidth().height(116.dp)) {
                    val gap = 10.dp.toPx()
                    val barWidth = ((size.width - gap * (days.size - 1)) / days.size).coerceAtLeast(2f)
                    days.forEachIndexed { index, date ->
                        val barHeight = animatedBars[index] * (size.height - 5.dp.toPx())
                        drawRoundRect(
                            color = if (date == selectedDay) accent else accent.copy(alpha = 0.42f),
                            topLeft = Offset(index * (barWidth + gap), size.height - barHeight),
                            size = Size(barWidth, barHeight.coerceAtLeast(3.dp.toPx())),
                            cornerRadius = CornerRadius(7.dp.toPx())
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    days.forEach { date ->
                        val selected = date == selectedDay
                        Column(
                            Modifier.weight(1f).background(if (selected) accent.copy(alpha = 0.16f) else Color.Transparent, RoundedCornerShape(10.dp))
                                .clickable { selectedDay = date }.padding(vertical = 7.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()).take(2), style = MaterialTheme.typography.labelSmall, color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(date.dayOfMonth.toString(), style = MaterialTheme.typography.labelMedium, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            InsightStatCard("Most active", mostActive?.key?.dayOfWeek?.getDisplayName(TextStyle.FULL, Locale.getDefault()) ?: "No data", mostActive?.let { formatDuration(it.value, timeFormat) } ?: "No records", Modifier.weight(1f))
            InsightStatCard("Quietest", quietest?.key?.dayOfWeek?.getDisplayName(TextStyle.FULL, Locale.getDefault()) ?: "No data", quietest?.let { formatDuration(it.value, timeFormat) } ?: "No records", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            InsightStatCard("Weekday average", formatDuration(weekdayAverage, timeFormat), "Mon–Fri", Modifier.weight(1f))
            InsightStatCard("Weekend average", formatDuration(weekendAverage, timeFormat), "Sat–Sun", Modifier.weight(1f))
        }
        Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${selectedDay.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())} app usage", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(selectedDay.toString(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (selectedApps.isEmpty()) {
                    Text("No saved usage records for this day.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    selectedApps.take(10).forEachIndexed { index, app ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${index + 1}.", color = accent, modifier = Modifier.width(25.dp), fontWeight = FontWeight.Bold)
                            Text(label(app.first), modifier = Modifier.weight(1f), maxLines = 1)
                            Text(formatDuration(app.second, timeFormat), style = MaterialTheme.typography.bodyMedium)
                        }
                        if (index != selectedApps.take(10).lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    }
                }
            }
        }
        Text("Weekly insights use records saved on this device. Older history depends on what Android still makes available.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun InsightStatCard(title: String, value: String, detail: String, modifier: Modifier = Modifier) {
    Card(modifier, shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
