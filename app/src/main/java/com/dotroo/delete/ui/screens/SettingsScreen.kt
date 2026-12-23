package com.dotroo.delete.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.dotroo.delete.data.HapticLevel
import com.dotroo.delete.data.Settings
import com.dotroo.delete.data.ThemeMode
import com.dotroo.delete.ui.MainViewModel
import com.dotroo.delete.ui.theme.Dotroo
import com.dotroo.delete.ui.components.ChoiceChip
import com.dotroo.delete.ui.components.PageHeader
import com.dotroo.delete.ui.components.softCard
import androidx.compose.ui.graphics.Color

@Composable
fun SettingsScreen(vm: MainViewModel, s: Settings) {
    val colors = Dotroo.colors
    val ctx = LocalContext.current
    var confirmReset by remember { mutableStateOf(false) }
    var confirmWipe by remember { mutableStateOf(false) }
    val manage = vm.canManageMedia()

    Column(Modifier.fillMaxSize().background(colors.bg).statusBarsPadding()) {
        PageHeader("Make it yours", "Settings", Modifier.padding(top = 8.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 132.dp)) {
            // Experience first: this is the switch between the simple and the full app.
            Group("Experience") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)) {
                    Text("Mode", style = MaterialTheme.typography.bodyLarge, color = colors.text)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChoiceChip("Easy", !s.advancedMode, { vm.setAdvancedMode(false) })
                        ChoiceChip("Advanced", s.advancedMode, { vm.setAdvancedMode(true) })
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        if (s.advancedMode) "Every queue, month and folder, similar shots, weekly goals, activity stats and full controls."
                        else "Just the essentials: one big button, a few quick cleanups, and delete or keep.",
                        style = MaterialTheme.typography.bodySmall, color = colors.muted,
                    )
                }
            }
            if (s.advancedMode) {
                Group("Cleaning") {
                    Toggle("Delete forever", "Skip Trash. Space is freed immediately, but items can't be restored.", s.permanentDelete, vm::setPermanentDelete)
                    Toggle("Include favourites", "Show items you've starred in your gallery", s.includeFavorites, vm::setIncludeFavorites)
                    Choice("Big video threshold", listOf(25, 50, 100, 250), s.bigVideoMb, { "$it MB" }, vm::setBigVideoMb)
                    Choice("Weekly goal", listOf(250, 500, 1000, 2000), s.weeklyGoalMb, { if (it >= 1000) "${it / 1000} GB" else "$it MB" }, vm::setWeeklyGoalMb)
                    Row(
                        Modifier.fillMaxWidth().clickable { vm.manageMediaIntent()?.let { ctx.startActivity(it) } }.padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Skip Android's confirmation", style = MaterialTheme.typography.bodyLarge, color = colors.text)
                            Text(
                                if (manage) "On. Android won't ask again for each batch." else "Off. Grant \"media management\" so batches don't need a prompt.",
                                style = MaterialTheme.typography.bodySmall, color = colors.muted,
                            )
                        }
                        Text(if (manage) "On" else "Set up", Modifier.padding(start = 12.dp), style = MaterialTheme.typography.labelLarge, color = colors.brand)
                    }
                }
            }
            Group("Feel") {
                Choice("Haptics", HapticLevel.entries, s.haptics, { it.name.lowercase().replaceFirstChar(Char::uppercase) }, vm::setHaptics)
                if (s.advancedMode) Toggle("Reduce motion", "Swap flying cards for quick fades", s.reduceMotion, vm::setReduceMotion)
                Choice("Theme", ThemeMode.entries, s.theme, { it.name.lowercase().replaceFirstChar(Char::uppercase) }, vm::setTheme)
            }
            Group("Notifications") {
                if (s.advancedMode) {
                    Toggle("Weekly cleanup suggestion", "At most once a week", s.notifSuggestions, vm::setNotifSuggestions)
                    Toggle("Low storage warning", "When your phone is almost full", s.notifStorage, vm::setNotifStorage)
                    Toggle("Trash reminder", "Before items in Trash expire", s.notifTrash, vm::setNotifTrash)
                } else {
                    // One simple switch drives all three reminders.
                    val all = s.notifSuggestions || s.notifStorage || s.notifTrash
                    Toggle("Cleanup reminders", "A gentle nudge now and then. Never more than once a week.", all) { on ->
                        vm.setNotifSuggestions(on); vm.setNotifStorage(on); vm.setNotifTrash(on)
                    }
                }
                Row(
                    Modifier.fillMaxWidth().clickable {
                        ctx.startActivity(Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(AndroidSettings.EXTRA_APP_PACKAGE, ctx.packageName))
                    }.padding(horizontal = 20.dp, vertical = 14.dp),
                ) { Text("System notification settings", style = MaterialTheme.typography.bodyLarge, color = colors.brand) }
            }
            Group("Privacy") {
                Text(
                    "Everything happens on your phone. Photos, videos and the data we keep about them never leave the device, and there's no account.",
                    Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = colors.muted,
                )
                if (s.advancedMode) Toggle("Hide previews in recent apps", "Blocks screenshots and app-switcher thumbnails", s.hidePreviews, vm::setHidePreviews)
                Row(
                    Modifier.fillMaxWidth().clickable {
                        ctx.startActivity(Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
                    }.padding(horizontal = 20.dp, vertical = 14.dp),
                ) { Text("Manage photo access", style = MaterialTheme.typography.bodyLarge, color = colors.brand) }
                if (s.advancedMode) {
                    Row(Modifier.fillMaxWidth().clickable { confirmReset = true }.padding(horizontal = 20.dp, vertical = 14.dp)) {
                        Text("Reset my Keep and Maybe history", style = MaterialTheme.typography.bodyLarge, color = colors.text)
                    }
                }
                Row(Modifier.fillMaxWidth().clickable { confirmWipe = true }.padding(horizontal = 20.dp, vertical = 14.dp)) {
                    Text("Delete all app data", style = MaterialTheme.typography.bodyLarge, color = colors.delete)
                }
            }
            Text("Dotroo Delete 1.0.0", Modifier.fillMaxWidth().padding(24.dp), style = MaterialTheme.typography.bodySmall, color = colors.muted)
        }
    }
    if (confirmReset) AlertDialog(
        onDismissRequest = { confirmReset = false },
        title = { Text("Reset history?") },
        text = { Text("Photos you kept will come back into your queues. Nothing on your phone is deleted.") },
        confirmButton = { TextButton(onClick = { confirmReset = false; vm.resetDecisions() }) { Text("Reset") } },
        dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } },
    )
    if (confirmWipe) AlertDialog(
        onDismissRequest = { confirmWipe = false },
        title = { Text("Delete all app data?") },
        text = { Text("Clears decisions, the Trash ledger and settings stored by this app. Your photos and videos are not touched.") },
        confirmButton = { TextButton(onClick = { confirmWipe = false; vm.deleteMyData() }) { Text("Delete", color = colors.delete) } },
        dismissButton = { TextButton(onClick = { confirmWipe = false }) { Text("Cancel") } },
    )
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    val colors = Dotroo.colors
    Text(title, Modifier.padding(start = 28.dp, top = 22.dp, bottom = 8.dp), style = MaterialTheme.typography.labelLarge, color = colors.muted)
    Column(Modifier.padding(horizontal = 20.dp).softCard(28.dp)) { content() }
}

@Composable
private fun Toggle(title: String, sub: String, value: Boolean, onChange: (Boolean) -> Unit) {
    val colors = Dotroo.colors
    Row(Modifier.fillMaxWidth().clickable { onChange(!value) }.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = colors.text)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = colors.muted)
        }
        Switch(value, onChange, colors = SwitchDefaults.colors(checkedTrackColor = colors.brand, checkedThumbColor = Color.White, uncheckedTrackColor = colors.surfaceHigh, uncheckedThumbColor = Color.White, uncheckedBorderColor = colors.outline))
    }
}

@Composable
private fun <T> Choice(title: String, options: List<T>, value: T, label: (T) -> String, onChange: (T) -> Unit) {
    val colors = Dotroo.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = colors.text)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { o -> ChoiceChip(label(o), o == value, { onChange(o) }) }
        }
    }
}
