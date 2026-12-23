package com.dotroo.delete.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dotroo.delete.data.MediaAccess
import com.dotroo.delete.domain.HomeData
import com.dotroo.delete.domain.MonthStat
import com.dotroo.delete.domain.QueueSpec
import com.dotroo.delete.domain.Queues
import com.dotroo.delete.ui.MainViewModel
import com.dotroo.delete.ui.components.BigButton
import com.dotroo.delete.ui.components.CircleButton
import com.dotroo.delete.ui.components.GhostButton
import com.dotroo.delete.ui.components.GradientTile
import com.dotroo.delete.ui.components.PageHeader
import com.dotroo.delete.ui.components.ProgressRing
import com.dotroo.delete.ui.components.RollingText
import com.dotroo.delete.ui.components.SectionTitle
import com.dotroo.delete.ui.components.TileColors
import com.dotroo.delete.ui.components.softCard
import com.dotroo.delete.ui.components.tile
import com.dotroo.delete.ui.components.vector
import com.dotroo.delete.ui.theme.Dotroo
import com.dotroo.delete.util.formatBytes
import com.dotroo.delete.util.monthShort
import com.dotroo.delete.util.openAppSettings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Easy mode shows the essentials only; Advanced shows every queue, folder, month and stat. */
@Composable
fun HomeScreen(vm: MainViewModel, advanced: Boolean, onStart: (String) -> Unit, onReview: () -> Unit, onOpenTrash: () -> Unit) {
    if (advanced) AdvancedHome(vm, onStart, onReview) else EasyHome(vm, onStart, onReview, onOpenTrash)
}

/** What to say when there is nothing to start: finished, empty and "we can't see your photos" are different things. */
@Composable
private fun NothingToStart(h: HomeData, access: MediaAccess) {
    val limited = access == MediaAccess.PARTIAL
    val done = !h.nothingVisible
    Text(
        when {
            done && limited -> "You've reviewed everything you shared."
            done -> "Everything has been reviewed. Nice work."
            limited -> "There's nothing to review yet."
            else -> "No photos or videos found yet. Take a few and come back."
        },
        style = MaterialTheme.typography.titleMedium, color = if (done) Dotroo.colors.keep else Dotroo.colors.text,
    )
}

/** Shown while the user is sharing only part of their gallery, with both ways to share more. */
@Composable
private fun LimitedAccessCard(vm: MainViewModel, nothingVisible: Boolean) {
    val colors = Dotroo.colors
    val ctx = LocalContext.current
    val chooser = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.onPermissionResult() }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).softCard(28.dp).padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GradientTile(Icons.Rounded.PhotoLibrary, TileColors.Purple, size = 48.dp)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(
                    if (nothingVisible) "Your photos aren't shared yet" else "You're sharing only some photos",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = colors.text,
                )
                Text("Dotroo Delete can only clean what you let it see. Nothing leaves your phone.", style = MaterialTheme.typography.bodySmall, color = colors.muted)
            }
        }
        Spacer(Modifier.height(14.dp))
        // Android's own dialog offers both "limited" and "allow all"; it stops appearing after repeated refusals.
        BigButton(if (nothingVisible) "Share photos" else "Share more photos", { chooser.launch(vm.requiredPermissions()) })
        GhostButton("Allow all in settings", { ctx.openAppSettings() }, color = colors.muted)
    }
}

@Composable
private fun AdvancedHome(vm: MainViewModel, onStart: (String) -> Unit, onReview: () -> Unit) {
    val home by vm.home.collectAsStateWithLifecycle()
    val stagedCount by vm.stagedCount.collectAsStateWithLifecycle()
    val stagedBytes by vm.stagedBytes.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val analysis by vm.library.analysis.collectAsStateWithLifecycle()
    val colors = Dotroo.colors
    val access by vm.access.collectAsStateWithLifecycle()
    val today = remember { SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(Date()) }

    LazyColumn(Modifier.fillMaxSize().background(colors.bg), contentPadding = PaddingValues(bottom = 132.dp)) {
        item {
            PageHeader(today, "Clean up your phone", Modifier.statusBarsPadding().padding(top = 8.dp)) {
                CircleButton(Icons.Outlined.Delete, "Review staged items", onReview, badge = stagedCount)
            }
        }
        val h = home
        if (h == null) {
            item { Box(Modifier.fillMaxWidth().height(260.dp), contentAlignment = Alignment.Center) { Text("Looking at your storage…", color = colors.muted) } }
            return@LazyColumn
        }
        if (access == MediaAccess.PARTIAL) item { LimitedAccessCard(vm, h.nothingVisible) }
        item { StorageCard(h, access, onStart) }

        if (stagedCount > 0) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).softCard(28.dp).clickable(onClick = onReview).padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GradientTile(Icons.Rounded.Delete, TileColors.Pink.let { Color(0xFFFF8A80) to Color(0xFFFF4D5A) }, size = 48.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text("$stagedCount staged · ${formatBytes(stagedBytes)}", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = colors.text)
                        Text("Review, then confirm once", style = MaterialTheme.typography.bodySmall, color = colors.muted)
                    }
                    Row(
                        Modifier.clip(RoundedCornerShape(50)).background(colors.accent).padding(horizontal = 16.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Review", style = MaterialTheme.typography.labelLarge, color = colors.onAccent)
                        Icon(Icons.Rounded.ChevronRight, null, tint = colors.onAccent, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        item {
            val goal = progress.weeklyGoalBytes.coerceAtLeast(1L)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).softCard(28.dp).padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ProgressRing(progress.weekBytes.toFloat() / goal, 56.dp, 8.dp, colors.brand) {
                    Icon(Icons.Rounded.Check, null, tint = if (progress.weekBytes >= goal) colors.brand else colors.muted.copy(alpha = 0.5f), modifier = Modifier.size(20.dp))
                }
                Column(Modifier.padding(start = 16.dp)) {
                    Text("Weekly goal", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = colors.text)
                    Text("${formatBytes(progress.weekBytes)} of ${formatBytes(goal)} cleared", style = MaterialTheme.typography.bodySmall, color = colors.muted)
                }
            }
        }

        if (h.nothingVisible) return@LazyColumn // the storage card already says why

        item { SectionTitle("Quick start") }
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                item { QuickCard("Quick 25", "A two-minute session", com.dotroo.delete.domain.QueueIcon.SHUFFLE, Queues.RANDOM, onStart) }
                if (h.onThisDayCount > 0) item { QuickCard("On this day", "${h.onThisDayCount} from past years", com.dotroo.delete.domain.QueueIcon.CALENDAR, Queues.ON_THIS_DAY, onStart) }
                item { QuickCard("Everything", "${h.unreviewedCount} to review", com.dotroo.delete.domain.QueueIcon.ALL, Queues.ALL, onStart) }
            }
        }

        if (h.breakdown.isNotEmpty()) {
            item { SectionTitle("Where your space goes") }
            item {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp).softCard(32.dp).padding(horizontal = 12.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(22.dp),
                ) {
                    h.breakdown.chunked(3).forEach { row ->
                        Row(Modifier.fillMaxWidth()) {
                            row.forEach { q -> CategoryTile(q, Modifier.weight(1f), onStart) }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
        analysis?.let { a ->
            item {
                Text(
                    "Finding similar photos… ${(a * 100).toInt()}%",
                    Modifier.padding(horizontal = 28.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = colors.muted,
                )
            }
        }

        if (h.folders.isNotEmpty()) {
            item { SectionTitle("Folders") }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(h.folders, key = { it.id }) { f -> FolderPill(f, onStart) }
                }
            }
        }

        val byYear = h.months.groupBy { it.year }
        byYear.forEach { (year, months) ->
            item(key = "y$year") { SectionTitle(year, trailing = "${months.sumOf { it.unreviewed }} to review") }
            item(key = "m$year") {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp).softCard(32.dp).padding(horizontal = 10.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    months.chunked(4).forEach { row ->
                        Row(Modifier.fillMaxWidth()) {
                            row.forEach { m -> MonthCell(m, Modifier.weight(1f)) { onStart(Queues.MONTH_PREFIX + m.key) } }
                            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StorageCard(h: HomeData, access: MediaAccess, onStart: (String) -> Unit) {
    val colors = Dotroo.colors
    val s = h.storage
    val pct = (s.usedFraction * 100).toInt()
    val healthColor = when { h.healthScore >= 75 -> colors.keep; h.healthScore >= 50 -> colors.maybe; else -> colors.delete }
    val videoColor = Color(0xFF4CB8FF)
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).softCard(32.dp).padding(22.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Storage used", style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                Text("$pct%", style = MaterialTheme.typography.displayLarge.copy(fontWeight = FontWeight.Bold), color = colors.text)
                Text("${formatBytes(s.usedBytes)} of ${formatBytes(s.totalBytes)}", style = MaterialTheme.typography.bodySmall, color = colors.muted)
            }
            ProgressRing(h.healthScore / 100f, 88.dp, 10.dp, healthColor) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${h.healthScore}", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = colors.text)
                    Text("health", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        val total = s.totalBytes.coerceAtLeast(1L).toFloat()
        val free = s.freeBytes.coerceAtLeast(0L)
        val photos = h.photoBytes.coerceAtMost(s.usedBytes)
        val videos = h.videoBytes.coerceAtMost((s.usedBytes - photos).coerceAtLeast(0))
        val other = (s.usedBytes - photos - videos).coerceAtLeast(0)
        Row(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp)).background(colors.surfaceHigh), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            if (photos > 0) Box(Modifier.weight((photos / total).coerceAtLeast(0.01f)).fillMaxSize().background(colors.brand))
            if (videos > 0) Box(Modifier.weight((videos / total).coerceAtLeast(0.01f)).fillMaxSize().background(videoColor))
            if (other > 0) Box(Modifier.weight((other / total).coerceAtLeast(0.01f)).fillMaxSize().background(colors.muted.copy(alpha = 0.45f)))
            Box(Modifier.weight((free / total).coerceAtLeast(0.01f)).fillMaxSize())
        }
        Spacer(Modifier.height(12.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Legend(colors.brand, "Photos ${formatBytes(h.photoBytes)}")
            Legend(videoColor, "Videos ${formatBytes(h.videoBytes)}")
            Legend(colors.muted.copy(alpha = 0.45f), "${formatBytes(s.freeBytes)} free")
        }
        Spacer(Modifier.height(20.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.outline.copy(alpha = 0.7f)))
        Spacer(Modifier.height(18.dp))
        if (h.recoverableBytes > 0) {
            Text("Potentially recoverable", style = MaterialTheme.typography.bodyMedium, color = colors.muted)
            RollingText(formatBytes(h.recoverableBytes), MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), colors.text)
            Spacer(Modifier.height(16.dp))
        }
        val rec = h.recommended
        if (rec != null) {
            BigButton("Start cleaning", { onStart(rec.id) }, icon = Icons.Rounded.AutoAwesome, trailingArrow = true)
            Text(
                "Recommended: ${rec.title} · ${rec.count} to review",
                Modifier.fillMaxWidth().padding(top = 10.dp), style = MaterialTheme.typography.bodySmall, color = colors.muted, textAlign = TextAlign.Center,
            )
        } else {
            NothingToStart(h, access)
        }
    }
}

@Composable
private fun Legend(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(text, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.bodySmall, color = Dotroo.colors.muted, maxLines = 1)
    }
}

@Composable
private fun QuickCard(title: String, sub: String, icon: com.dotroo.delete.domain.QueueIcon, id: String, onStart: (String) -> Unit) {
    val colors = Dotroo.colors
    Row(
        Modifier.softCard(28.dp, elevation = 14.dp).clickable { onStart(id) }.padding(start = 14.dp, end = 22.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GradientTile(icon.vector(), icon.tile(), size = 48.dp)
        Column(Modifier.padding(start = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = colors.text, maxLines = 1)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = colors.muted, maxLines = 1)
        }
    }
}

/** A gradient squircle with its label and count underneath, like the reference's Ride / Food / Package tiles. */
@Composable
private fun CategoryTile(q: QueueSpec, modifier: Modifier, onStart: (String) -> Unit) {
    val colors = Dotroo.colors
    val enabled = q.count > 0
    Column(
        modifier.clip(RoundedCornerShape(20.dp)).clickable(enabled = enabled) { onStart(q.id) }.padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.graphicsLayer { alpha = if (enabled) 1f else 0.45f }) { GradientTile(q.icon.vector(), q.icon.tile(), size = 72.dp) }
        Spacer(Modifier.height(10.dp))
        Text(q.title, style = MaterialTheme.typography.labelLarge, color = colors.text, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        Text(
            if (enabled) "${q.count} · ${formatBytes(q.bytes)}" else "All clear",
            style = MaterialTheme.typography.bodySmall, color = if (enabled) colors.muted else colors.keep, textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun FolderPill(f: QueueSpec, onStart: (String) -> Unit) {
    val colors = Dotroo.colors
    Row(
        Modifier.softCard(26.dp, elevation = 10.dp).clickable(enabled = f.count > 0) { onStart(f.id) }.padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(f.title.ifEmpty { "Unsorted" }, style = MaterialTheme.typography.labelLarge, color = colors.text, maxLines = 1)
        Text("  ${f.count}", style = MaterialTheme.typography.labelLarge, color = colors.muted)
    }
}

@Composable
private fun MonthCell(m: MonthStat, modifier: Modifier, onClick: () -> Unit) {
    val colors = Dotroo.colors
    val done = m.unreviewed == 0
    Column(
        modifier.clip(RoundedCornerShape(20.dp)).clickable(enabled = !done, onClick = onClick).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ProgressRing(m.progress, 52.dp, 6.dp, if (done) colors.keep else colors.brand) {
            Text(monthShort(m.key), style = MaterialTheme.typography.labelLarge, color = colors.text)
        }
        Spacer(Modifier.height(6.dp))
        Text(if (done) "Done" else "${m.unreviewed}", style = MaterialTheme.typography.bodySmall, color = if (done) colors.keep else colors.muted)
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Easy mode
// ---------------------------------------------------------------------------------------------------------------

/**
 * The beginner view: how much room you have, one big button, a few one-tap cleanups, and (only when relevant) the
 * staged and recently-deleted shortcuts. No months, folders, weekly goal, health score or breakdown.
 */
@Composable
private fun EasyHome(vm: MainViewModel, onStart: (String) -> Unit, onReview: () -> Unit, onOpenTrash: () -> Unit) {
    val home by vm.home.collectAsStateWithLifecycle()
    val stagedCount by vm.stagedCount.collectAsStateWithLifecycle()
    val stagedBytes by vm.stagedBytes.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val colors = Dotroo.colors
    val access by vm.access.collectAsStateWithLifecycle()
    val today = remember { SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(Date()) }

    LazyColumn(Modifier.fillMaxSize().background(colors.bg), contentPadding = PaddingValues(bottom = 132.dp)) {
        item {
            PageHeader(today, "Clean up your phone", Modifier.statusBarsPadding().padding(top = 8.dp)) {
                CircleButton(Icons.Outlined.Delete, "Review staged items", onReview, badge = stagedCount)
            }
        }
        val h = home
        if (h == null) {
            item { Box(Modifier.fillMaxWidth().height(260.dp), contentAlignment = Alignment.Center) { Text("Looking at your storage…", color = colors.muted) } }
            return@LazyColumn
        }

        if (access == MediaAccess.PARTIAL) item { LimitedAccessCard(vm, h.nothingVisible) }
        item {
            val s = h.storage
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).softCard(32.dp).padding(22.dp)) {
                Text("Free space", style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                Text(formatBytes(s.freeBytes), style = MaterialTheme.typography.displayLarge.copy(fontWeight = FontWeight.Bold), color = colors.text)
                Text("of ${formatBytes(s.totalBytes)}", style = MaterialTheme.typography.bodySmall, color = colors.muted)
                Spacer(Modifier.height(16.dp))
                Box(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)).background(colors.surfaceHigh)) {
                    Box(Modifier.fillMaxWidth(s.usedFraction.coerceIn(0.02f, 1f)).fillMaxSize().clip(RoundedCornerShape(6.dp)).background(colors.brand))
                }
                if (h.recoverableBytes > 0) {
                    Spacer(Modifier.height(14.dp))
                    Text("You could free about ${formatBytes(h.recoverableBytes)}", style = MaterialTheme.typography.bodyMedium, color = colors.text)
                }
                Spacer(Modifier.height(20.dp))
                val rec = h.recommended
                if (rec != null) {
                    BigButton("Start cleaning", { onStart(rec.id) }, icon = Icons.Rounded.AutoAwesome, trailingArrow = true)
                } else {
                    NothingToStart(h, access)
                }
            }
        }

        if (stagedCount > 0) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).softCard(28.dp).clickable(onClick = onReview).padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GradientTile(Icons.Rounded.Delete, Color(0xFFFF8A80) to Color(0xFFFF4D5A), size = 48.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text("Ready to delete", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = colors.text)
                        Text("$stagedCount items · ${formatBytes(stagedBytes)}", style = MaterialTheme.typography.bodySmall, color = colors.muted)
                    }
                    Row(
                        Modifier.clip(RoundedCornerShape(50)).background(colors.accent).padding(horizontal = 16.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Review", style = MaterialTheme.typography.labelLarge, color = colors.onAccent)
                        Icon(Icons.Rounded.ChevronRight, null, tint = colors.onAccent, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        if (h.unreviewedCount > 0) {
            item { SectionTitle("Quick cleanups") }
            item {
                val tiles = buildList {
                    add(QueueSpec(Queues.RANDOM, "Quick 25", "", com.dotroo.delete.domain.QueueIcon.SHUFFLE, 25, 0, 25))
                    addAll(h.breakdown.filter { it.count > 0 }.sortedByDescending { it.bytes }.take(2))
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp).softCard(32.dp).padding(horizontal = 12.dp, vertical = 20.dp),
                ) {
                    tiles.forEach { q ->
                        if (q.id == Queues.RANDOM) {
                            Column(
                                Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).clickable { onStart(q.id) }.padding(vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                GradientTile(q.icon.vector(), q.icon.tile(), size = 72.dp)
                                Spacer(Modifier.height(10.dp))
                                Text("Quick 25", style = MaterialTheme.typography.labelLarge, color = colors.text, maxLines = 1)
                                Text("2 minutes", style = MaterialTheme.typography.bodySmall, color = colors.muted, maxLines = 1)
                            }
                        } else CategoryTile(q, Modifier.weight(1f), onStart)
                    }
                    repeat(3 - tiles.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }

        if (progress.inTrashBytes > 0) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp).softCard(28.dp).clickable(onClick = onOpenTrash).padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GradientTile(Icons.Rounded.Delete, TileColors.Orange, size = 44.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text("Recently deleted", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = colors.text)
                        Text("${formatBytes(progress.inTrashBytes)} · restore or free the space", style = MaterialTheme.typography.bodySmall, color = colors.muted)
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = colors.muted)
                }
            }
        }
    }
}
