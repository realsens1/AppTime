package com.realsens1.apptime

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.realsens1.apptime.data.UsageDatabase
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private const val STREAK_TARGET = 2 * 3_600_000L
private const val XP_CAP = 240L
private const val XP_PER_LEVEL = 500L

data class Score(val level: Int = 1, val xp: Long = 0, val streak: Int = 0, val best: Long = 0) {
    val title get() = when {
        level >= 30 -> "Legend"
        level >= 20 -> "Pro"
        level >= 10 -> "Scroller"
        level >= 5 -> "Regular"
        else -> "Rookie"
    }
    val colors get() = when {
        level >= 30 -> listOf(Color(0xFFB8860B), Color(0xFFE0508A))
        level >= 20 -> listOf(Color(0xFFC2367A), Color(0xFF7A35F5))
        level >= 10 -> listOf(Color(0xFF0E8F74), Color(0xFF2A55F5))
        level >= 5 -> listOf(Color(0xFF7A35F5), Color(0xFF2A8FF5))
        else -> listOf(Color(0xFF2A55F5), Color(0xFF9B35F5))
    }
}

suspend fun readScore(context: Context, todayTotal: Long): Score {
    val zone = ZoneId.systemDefault()
    val days = UsageDatabase.get(context).usageDao().all()
        .filter { it.packageName != context.packageName }
        .groupBy { Instant.ofEpochMilli(it.dayStart).atZone(zone).toLocalDate() }
        .mapValues { entry -> entry.value.sumOf { it.usageMillis } }
        .toMutableMap()
    val now = LocalDate.now(zone)
    days[now] = maxOf(todayTotal, days[now] ?: 0L)
    val xp = days.values.sumOf { minOf(it / 60_000L, XP_CAP) }
    var day = if ((days[now] ?: 0L) >= STREAK_TARGET) now else now.minusDays(1)
    var streak = 0
    while ((days[day] ?: 0L) >= STREAK_TARGET) {
        streak++
        day = day.minusDays(1)
    }
    return Score((xp / XP_PER_LEVEL).toInt() + 1, xp, streak, days.values.maxOrNull() ?: 0L)
}

@Composable
fun ScoreCard(score: Score) {
    val context = LocalContext.current
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Level ${score.level} \u00B7 ${score.title}", fontSize = 22.sp, fontWeight = FontWeight.Black)
            LinearProgressIndicator(progress = { (score.xp % XP_PER_LEVEL).toFloat() / XP_PER_LEVEL }, modifier = Modifier.fillMaxWidth())
            Text("${XP_PER_LEVEL - score.xp % XP_PER_LEVEL} XP to the next level")
            Text("\uD83D\uDD25 ${score.streak} day streak (2h a day)")
            Text("\uD83C\uDFC6 Best day: ${formatDuration(score.best)}")
            Text("New card colors at levels 5, 10, 20 and 30", style = MaterialTheme.typography.bodySmall)
            Button(onClick = { context.startActivity(Intent(context, FriendsActivity::class.java)) }) { Text("Friends and account") }
            OutlinedButton(onClick = {
                val text = "My AppTime score: Level ${score.level} ${score.title}, ${score.streak} day streak, best day ${formatDuration(score.best)}"
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                context.startActivity(Intent.createChooser(send, "Share score"))
            }) { Text("Share my score") }
        }
    }
}
