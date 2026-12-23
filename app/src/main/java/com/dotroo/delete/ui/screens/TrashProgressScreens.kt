package com.dotroo.delete.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import com.dotroo.delete.ui.components.GradientTile
import com.dotroo.delete.ui.components.TileColors
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Size as CoilSize
import com.dotroo.delete.data.MediaItem
import com.dotroo.delete.data.TrashStatus
import com.dotroo.delete.ui.MainViewModel
import com.dotroo.delete.ui.components.BigButton
import com.dotroo.delete.ui.components.GhostButton
import com.dotroo.delete.ui.components.PageHeader
import com.dotroo.delete.ui.components.softCard
import androidx.compose.ui.text.font.FontWeight
import com.dotroo.delete.ui.components.ProgressRing
import com.dotroo.delete.ui.components.SectionTitle
import com.dotroo.delete.ui.components.StatTile
import com.dotroo.delete.ui.theme.Dotroo
import com.dotroo.delete.util.formatBytes
import com.dotroo.delete.util.formatDate
import java.util.concurrent.TimeUnit

private const val TRASH_DAYS = 30L

@Composable
fun TrashScreen(vm: MainViewModel) {
    val entries by vm.trashEntries.collectAsStateWithLifecycle()
    val live by vm.trashedLive.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val colors = Dotroo.colors
    val inTrash = entries.filter { it.status == TrashStatus.IN_TRASH.code }
    var selected by remember { mutableStateOf(setOf<Long>()) }
    var confirmFree by remember { mutableStateOf(false) }
    val now = System.currentTimeMillis()

    LazyColumn(Modifier.fillMaxSize().background(colors.bg), contentPadding = PaddingValues(bottom = 132.dp)) {
        item {
            PageHeader("Waiting before they're gone for good", "Trash", Modifier.statusBarsPadding().padding(top = 8.dp))
        }
        item {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatTile("In Trash", formatBytes(progress.inTrashBytes), Modifier.weight(1f), colors.maybe)
                StatTile("Freed on your phone", formatBytes(progress.freedBytes), Modifier.weight(1f), colors.keep)
            }
        }
        if (inTrash.isEmpty()) {
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    GradientTile(Icons.Rounded.Delete, TileColors.Orange, size = 84.dp)
                    Spacer(Modifier.height(22.dp))
                    Text("Trash is empty", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = colors.text)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Items you delete land here first. Android keeps them for a limited time, then removes them and releases the space.",
                        style = MaterialTheme.typography.bodyMedium, color = colors.muted, textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            item {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                    BigButton("Free ${formatBytes(inTrash.sumOf { it.bytes })} now", { confirmFree = true }, enabled = !busy)
                    if (selected.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        BigButton("Restore ${selected.size} selected", { vm.restore(selected.toList()); selected = emptySet() }, container = colors.surfaceHigh, content = colors.text)
                    }
                }
            }
            item { SectionTitle("${inTrash.size} item${if (inTrash.size == 1) "" else "s"}", trailing = "Tap to select for restore") }
            items(inTrash, key = { it.mediaKey }) { e ->
                val isSel = e.mediaKey in selected
                val expiresMs = live[e.mediaKey]?.expiresSec?.takeIf { it > 0 }?.times(1000L) ?: (e.trashedAt + TimeUnit.DAYS.toMillis(TRASH_DAYS))
                val daysLeft = TimeUnit.MILLISECONDS.toDays((expiresMs - now).coerceAtLeast(0))
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp).softCard(24.dp, elevation = 10.dp)
                        .clickable { selected = if (isSel) selected - e.mediaKey else selected + e.mediaKey }.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current).data(MediaItem.uriForKey(e.mediaKey)).size(CoilSize(240, 240)).build(),
                        contentDescription = null, contentScale = ContentScale.Crop,
                        modifier = Modifier.size(58.dp).clip(RoundedCornerShape(18.dp)).background(colors.surfaceHigh),
                    )
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(e.name.ifEmpty { "Item" }, style = MaterialTheme.typography.bodyLarge, color = colors.text, maxLines = 1)
                        Text(
                            "${formatBytes(e.bytes)} · ${if (daysLeft <= 0) "expires soon" else "$daysLeft days left"}",
                            style = MaterialTheme.typography.bodySmall, color = if (daysLeft <= 3) colors.maybe else colors.muted,
                        )
                    }
                    Icon(if (isSel) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null, tint = if (isSel) colors.brand else colors.muted)
                }
            }
        }
    }
    if (confirmFree) {
        val total = inTrash.sumOf { it.bytes }
        AlertDialog(
            onDismissRequest = { confirmFree = false },
            title = { Text("Free ${formatBytes(total)} now?") },
            text = { Text("${if (inTrash.size == 1) "This item" else "These ${inTrash.size} items"} will be deleted permanently and can't be restored.") },
            confirmButton = { TextButton(onClick = { confirmFree = false; vm.freeTrashNow() }) { Text("Delete forever", color = colors.delete) } },
            dismissButton = { TextButton(onClick = { confirmFree = false }) { Text("Cancel") } },
        )
    }
}

@Composable
fun ProgressScreen(vm: MainViewModel) {
    val p by vm.progress.collectAsStateWithLifecycle()
    val sessions by vm.sessions.collectAsStateWithLifecycle()
    val home by vm.home.collectAsStateWithLifecycle()
    val colors = Dotroo.colors
    val goal = p.weeklyGoalBytes.coerceAtLeast(1L)
    val monthsDone = home?.months?.count { it.unreviewed == 0 && it.total > 0 && it.key != "undated" } ?: 0

    LazyColumn(Modifier.fillMaxSize().background(colors.bg), contentPadding = PaddingValues(bottom = 132.dp)) {
        item {
            PageHeader("Your cleanups so far", "Activity", Modifier.statusBarsPadding().padding(top = 8.dp))
        }
        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).softCard(32.dp).padding(22.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ProgressRing(p.weekBytes.toFloat() / goal, 96.dp, 10.dp, colors.brand) {
                    Text("${(p.weekBytes * 100 / goal).coerceAtMost(999)}%", style = MaterialTheme.typography.titleLarge, color = colors.text)
                }
                Column(Modifier.padding(start = 20.dp)) {
                    Text("This week", style = MaterialTheme.typography.titleMedium, color = colors.text)
                    Text(formatBytes(p.weekBytes), style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), color = colors.text)
                    Text("of ${formatBytes(goal)} goal", style = MaterialTheme.typography.bodySmall, color = colors.muted)
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatTile("Cleared in total", formatBytes(p.clearedBytes), Modifier.weight(1f), colors.text)
                    StatTile("Freed on your phone", formatBytes(p.freedBytes), Modifier.weight(1f), colors.keep)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatTile("Items reviewed", "${p.reviewedItems}", Modifier.weight(1f))
                    StatTile("Months finished", "$monthsDone", Modifier.weight(1f))
                }
            }
        }
        item { SectionTitle("Last 8 weeks") }
        item { WeekBars(p.weeks) }
        item { SectionTitle("Milestones") }
        item {
            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                p.milestones.forEach { m ->
                    Row(
                        Modifier.fillMaxWidth().softCard(22.dp, elevation = 8.dp).padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(if (m.achieved) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null, tint = if (m.achieved) colors.keep else colors.muted)
                        Text(m.title, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge, color = if (m.achieved) colors.text else colors.muted)
                    }
                }
            }
        }
        val recent = sessions.filter { it.keeps + it.deletes + it.maybes > 0 }.take(8)
        if (recent.isNotEmpty()) {
            item { SectionTitle("Recent sessions") }
            items(recent, key = { it.id }) { s ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 5.dp).softCard(22.dp, elevation = 8.dp).padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(s.queueTitle, style = MaterialTheme.typography.titleMedium, color = colors.text)
                        Text(formatDate(s.startedAt), style = MaterialTheme.typography.bodySmall, color = colors.muted)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("${s.keeps + s.deletes + s.maybes} reviewed", style = MaterialTheme.typography.bodyMedium, color = colors.text)
                        Text("${s.deletes} to delete · ${formatBytes(s.bytesStaged)}", style = MaterialTheme.typography.bodySmall, color = colors.muted)
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekBars(weeks: List<Long>) {
    val colors = Dotroo.colors
    val max = (weeks.maxOrNull() ?: 0L).coerceAtLeast(1L)
    Canvas(Modifier.fillMaxWidth().padding(horizontal = 20.dp).height(110.dp)) {
        val n = weeks.size
        val gap = 10.dp.toPx()
        val bw = (size.width - gap * (n - 1)) / n
        weeks.forEachIndexed { i, v ->
            val h = (size.height * (v.toFloat() / max)).coerceAtLeast(4.dp.toPx())
            val x = i * (bw + gap)
            drawRoundRect(
                color = if (i == n - 1) colors.brand else colors.outline,
                topLeft = Offset(x, size.height - h), size = Size(bw, h), cornerRadius = CornerRadius(6.dp.toPx()),
            )
        }
    }
}
