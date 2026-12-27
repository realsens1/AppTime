package com.realsens1.apptime

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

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
    val animations: Boolean = true
)

@Composable
fun AppTimeSettingsDialog(
    initial: AppTimeSettings,
    onDismiss: () -> Unit,
    onSave: (AppTimeSettings) -> Unit,
    onPermission: () -> Unit
) {
    var value by remember { mutableStateOf(initial) }
    Dialog(onDismissRequest = { onSave(value) }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { onSave(value) }) { Text("\u2190", fontSize = 26.sp) }
                    Text("Settings", fontSize = 28.sp, fontWeight = FontWeight.Bold)
                }
                Section("Appearance") {
                    Choice("\uD83C\uDFA8", "Accent color", value.accent, listOf("Indigo", "Emerald", "Rose", "Amber", "Sky")) { value = value.copy(accent = it) }
                    Choice("\u23F1\uFE0F", "Time format", value.timeFormat, listOf("Smart", "Hours", "Minutes", "Seconds")) { value = value.copy(timeFormat = it) }
                }
                Section("Dashboard") {
                    Toggle("\uD83D\uDCCA", "Weekly insights", value.showWeekly) { value = value.copy(showWeekly = it) }
                    Choice("\u2195\uFE0F", "Sort apps", value.sortMode, listOf("Most used", "Least used", "A\u2013Z")) { value = value.copy(sortMode = it) }
                    Choice("\uD83D\uDD22", "Apps to show", value.maxApps, listOf("10", "20", "50", "All")) { value = value.copy(maxApps = it) }
                    Toggle("\uD83D\uDCE6", "Package names", value.showPackages) { value = value.copy(showPackages = it) }
                    Toggle("\uD83D\uDCF6", "Progress bars", value.showBars) { value = value.copy(showBars = it) }
                }
                Section("Data") {
                    Toggle("\uD83D\uDD04", "Refresh on return", value.autoRefresh) { value = value.copy(autoRefresh = it) }
                    Item("\uD83D\uDD10", "Usage access", onPermission) { Text("\u203A", fontSize = 24.sp) }
                }
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(title, Modifier.padding(start = 12.dp, top = 20.dp, bottom = 8.dp), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), content = content)
}

@Composable
private fun Item(icon: String, title: String, onClick: () -> Unit, trailing: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp).heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(icon, Modifier.width(40.dp), fontSize = 20.sp)
        Text(title, Modifier.weight(1f))
        trailing()
    }
}

@Composable
private fun Toggle(icon: String, title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Item(icon, title, { onChange(!checked) }) { Switch(checked = checked, onCheckedChange = onChange) }
}

@Composable
private fun Choice(icon: String, title: String, selected: String, options: List<String>, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Item(icon, title, { open = true }) {
        Box {
            Text(selected, color = MaterialTheme.colorScheme.primary)
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { option ->
                    DropdownMenuItem(text = { Text(option) }, onClick = { onSelect(option); open = false })
                }
            }
        }
    }
}
