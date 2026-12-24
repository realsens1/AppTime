package com.realsens1.apptime

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

data class AppTimeSettings(
    val timeFormat: String = "Smart",
    val accent: String = "Indigo",
    val compactCards: Boolean = false,
    val showWeekly: Boolean = true,
    val sortMode: String = "Most used",
    val maxApps: String = "All",
    val showPackages: Boolean = false,
    val showBars: Boolean = true,
    val autoRefresh: Boolean = true,
    val haptics: Boolean = true,
    val animations: Boolean = true,
    val soundEffects: Boolean = false,
    val dailyGoalMinutes: Int = 240
)


@Composable
fun AppTimeSettingsPanel(
    value: AppTimeSettings,
    onChange: (AppTimeSettings) -> Unit,
    onPermission: () -> Unit,
    onExport: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Card(shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("LOOK & FEEL", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                ChoiceSetting("Accent color", value.accent, listOf("Indigo", "Emerald", "Rose", "Amber", "Sky", "Coral", "Cyan", "Violet")) { onChange(value.copy(accent = it)) }
                SwitchSetting("Compact app cards", "Fit more apps on screen", value.compactCards) { onChange(value.copy(compactCards = it)) }
                SwitchSetting("Animations", "Animate charts and interface changes", value.animations) { onChange(value.copy(animations = it)) }
            }
        }
        Card(shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("DASHBOARD", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                SwitchSetting("Weekly insights", "Show the seven-day chart", value.showWeekly) { onChange(value.copy(showWeekly = it)) }
                ChoiceSetting("App sorting", value.sortMode, listOf("Most used", "Least used", "A–Z")) { onChange(value.copy(sortMode = it)) }
                ChoiceSetting("Apps to display", value.maxApps, listOf("10", "20", "50", "All")) { onChange(value.copy(maxApps = it)) }
                SwitchSetting("Show package names", "Display Android package IDs", value.showPackages) { onChange(value.copy(showPackages = it)) }
                SwitchSetting("Usage progress bars", "Show relative app usage", value.showBars) { onChange(value.copy(showBars = it)) }
            }
        }
        Card(shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("GOALS & FEEDBACK", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                Text("Daily screen-time goal · ${value.dailyGoalMinutes} minutes", fontWeight = FontWeight.SemiBold)
                Slider(value = value.dailyGoalMinutes.toFloat(), onValueChange = { onChange(value.copy(dailyGoalMinutes = it.toInt())) }, valueRange = 30f..720f, steps = 22)
                SwitchSetting("Automatic live refresh", "Update today's usage while AppTime is open", value.autoRefresh) { onChange(value.copy(autoRefresh = it)) }
                SwitchSetting("Haptic feedback", "Tactile feedback where supported", value.haptics) { onChange(value.copy(haptics = it)) }
                SwitchSetting("Sound effects", "Subtle sounds for selected interactions", value.soundEffects) { onChange(value.copy(soundEffects = it)) }
            }
        }
        Card(shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("DATA & PERMISSIONS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                ChoiceSetting("Time format", value.timeFormat, listOf("Smart", "Hours", "Minutes", "Seconds")) { onChange(value.copy(timeFormat = it)) }
                OutlinedButton(onClick = onPermission, modifier = Modifier.fillMaxWidth()) { Text("Manage Usage Access") }
                OutlinedButton(onClick = onExport, modifier = Modifier.fillMaxWidth()) { Text("Export usage history (CSV)") }
                Text("Your usage records are stored locally on this device.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun AppTimeSettingsDialog(
    initial: AppTimeSettings,
    onDismiss: () -> Unit,
    onSave: (AppTimeSettings) -> Unit,
    onPermission: () -> Unit
) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Personalize AppTime", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 560.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("APPEARANCE", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                ChoiceSetting("Accent color", value.accent, listOf("Indigo", "Emerald", "Rose", "Amber", "Sky")) { value = value.copy(accent = it) }
                SwitchSetting("Compact app cards", "Fit more apps on the screen", value.compactCards) { value = value.copy(compactCards = it) }
                Text("DASHBOARD", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                SwitchSetting("Weekly insights", "Show the seven-day usage chart", value.showWeekly) { value = value.copy(showWeekly = it) }
                ChoiceSetting("App sorting", value.sortMode, listOf("Most used", "Least used", "A–Z")) { value = value.copy(sortMode = it) }
                ChoiceSetting("Apps to display", value.maxApps, listOf("10", "20", "50", "All")) { value = value.copy(maxApps = it) }
                SwitchSetting("Show package names", "Display Android package IDs under app names", value.showPackages) { value = value.copy(showPackages = it) }
                SwitchSetting("Usage progress bars", "Show relative usage bars for each app", value.showBars) { value = value.copy(showBars = it) }
                Text("DAILY GOAL", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                Text("Daily screen-time goal: ${value.dailyGoalMinutes} minutes", fontWeight = FontWeight.SemiBold)
                Slider(value = value.dailyGoalMinutes.toFloat(), onValueChange = { value = value.copy(dailyGoalMinutes = it.toInt()) }, valueRange = 30f..720f, steps = 22)
                Text("BEHAVIOR & FEEDBACK", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                SwitchSetting("Automatic live refresh", "Update today's usage while AppTime is open", value.autoRefresh) { value = value.copy(autoRefresh = it) }
                SwitchSetting("Haptic feedback", "Enable tactile feedback where supported", value.haptics) { value = value.copy(haptics = it) }
                SwitchSetting("Animations", "Use animated interface transitions", value.animations) { value = value.copy(animations = it) }
                SwitchSetting("Sound effects", "Play subtle sounds for selected interactions", value.soundEffects) { value = value.copy(soundEffects = it) }
                Text("TIME DISPLAY", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                ChoiceSetting("Time format", value.timeFormat, listOf("Smart", "Hours", "Minutes", "Seconds")) { value = value.copy(timeFormat = it) }
                OutlinedButton(onClick = onPermission, modifier = Modifier.fillMaxWidth()) { Text("Open Usage Access settings") }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(value) }) { Text("Save settings") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        shape = RoundedCornerShape(24.dp)
    )
}

@Composable
private fun ChoiceSetting(title: String, selected: String, options: List<String>, onSelect: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(title, fontWeight = FontWeight.SemiBold)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { option ->
                FilterChip(selected = selected == option, onClick = { onSelect(option) }, label = { Text(option) })
            }
        }
    }
}

@Composable
private fun SwitchSetting(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Column(Modifier.weight(1f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
