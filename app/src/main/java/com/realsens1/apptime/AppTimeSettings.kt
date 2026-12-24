package com.realsens1.apptime

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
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
    val haptics: Boolean = true,
    val animations: Boolean = true,
    val dailyGoalMinutes: Int = 240,
    val themeMode: String = "Dark"
)

@Composable
fun AppTimeSettingsPanel(
    value: AppTimeSettings,
    onChange: (AppTimeSettings) -> Unit,
    onPermission: () -> Unit,
    onExport: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsGroup("Appearance", "Make AppTime comfortable to use") {
            ChoiceSetting("Theme", value.themeMode, listOf("Light", "Dark", "System")) { onChange(value.copy(themeMode = it)) }
            ChoiceSetting("Accent", value.accent, listOf("Indigo", "Emerald", "Rose", "Amber", "Sky", "Coral", "Cyan", "Violet")) { onChange(value.copy(accent = it)) }
            SwitchSetting("Animations", "Smooth page and chart transitions", value.animations) { onChange(value.copy(animations = it)) }
        }
        SettingsGroup("Dashboard", "Keep the information you care about") {
            SwitchSetting("Weekly insights", "Show the weekly usage chart", value.showWeekly) { onChange(value.copy(showWeekly = it)) }
            ChoiceSetting("App sorting", value.sortMode, listOf("Most used", "Least used", "A–Z")) { onChange(value.copy(sortMode = it)) }
            ChoiceSetting("Apps shown", value.maxApps, listOf("10", "20", "50", "All")) { onChange(value.copy(maxApps = it)) }
            SwitchSetting("Usage bars", "Show relative usage for each app", value.showBars) { onChange(value.copy(showBars = it)) }
            SwitchSetting("Compact app cards", "Fit more apps on screen", value.compactCards) { onChange(value.copy(compactCards = it)) }
            SwitchSetting("Package names", "Show Android package IDs", value.showPackages) { onChange(value.copy(showPackages = it)) }
        }
        SettingsGroup("Daily goal", "A simple target for your screen time") {
            Text("${value.dailyGoalMinutes / 60}h ${value.dailyGoalMinutes % 60}m per day", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Slider(value = value.dailyGoalMinutes.toFloat(), onValueChange = { onChange(value.copy(dailyGoalMinutes = it.toInt())) }, valueRange = 30f..720f, steps = 22)
        }
        SettingsGroup("Preferences", "Small details") {
            ChoiceSetting("Time format", value.timeFormat, listOf("Smart", "Hours", "Minutes", "Seconds")) { onChange(value.copy(timeFormat = it)) }
            SwitchSetting("Haptic feedback", "Gentle touch feedback", value.haptics) { onChange(value.copy(haptics = it)) }
        }
        SettingsGroup("Your data", "Usage history stays on this device") {
            FilledTonalButton(onClick = onPermission, modifier = Modifier.fillMaxWidth()) { Text("Manage Usage Access") }
            FilledTonalButton(onClick = onExport, modifier = Modifier.fillMaxWidth()) { Text("Export usage history") }
            Text("AppTime updates today's usage automatically while it is open.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun SettingsGroup(title: String, subtitle: String, content: @Composable ColumnScope.() -> Unit) {
    Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            content()
        }
    }
}

@Composable
private fun ChoiceSetting(title: String, selected: String, options: List<String>, onSelect: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(title, fontWeight = FontWeight.SemiBold)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            options.forEach { option ->
                FilterChip(
                    selected = selected == option,
                    onClick = { onSelect(option) },
                    label = { Text(option) },
                    shape = RoundedCornerShape(11.dp)
                )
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
