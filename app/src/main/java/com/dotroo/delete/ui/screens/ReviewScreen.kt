package com.dotroo.delete.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Size
import com.dotroo.delete.data.MediaItem
import com.dotroo.delete.data.Settings
import com.dotroo.delete.ui.MainViewModel
import com.dotroo.delete.ui.components.BigButton
import com.dotroo.delete.ui.components.CircleButton
import com.dotroo.delete.ui.components.MediaViewer
import com.dotroo.delete.ui.components.VideoBadge
import com.dotroo.delete.ui.components.softCard
import androidx.compose.ui.text.font.FontWeight
import com.dotroo.delete.ui.components.GhostButton
import com.dotroo.delete.ui.theme.Dotroo
import com.dotroo.delete.util.formatBytes

/** Everything staged for deletion, with a one-tap rescue per item and a single confirm button. */
@Composable
fun ReviewScreen(vm: MainViewModel, settings: Settings, onBack: () -> Unit) {
    val items by vm.stagedItems.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val colors = Dotroo.colors
    val total = items.sumOf { it.size }
    var explainer by remember { mutableStateOf<Boolean?>(null) } // pending permanent flag
    var confirmForever by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<MediaItem?>(null) }

    fun begin(permanent: Boolean) {
        if (!settings.explainerSeen && !vm.canManageMedia()) explainer = permanent else vm.startReview(permanent)
    }

    Column(Modifier.fillMaxSize().background(colors.bg).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            CircleButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack, size = 46.dp)
            Column(Modifier.padding(start = 16.dp)) {
                Text(
                    if (items.isEmpty()) "Nothing staged" else "${items.size} item${if (items.size == 1) "" else "s"} · ${formatBytes(total)}",
                    style = MaterialTheme.typography.bodySmall, color = colors.muted,
                )
                Text("Review", style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), color = colors.text)
            }
        }
        if (items.isEmpty()) {
            Column(Modifier.weight(1f).fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Icon(Icons.Rounded.Delete, null, tint = colors.muted, modifier = Modifier.size(48.dp))
                Spacer(Modifier.height(12.dp))
                Text("Your tray is empty", style = MaterialTheme.typography.titleMedium, color = colors.text)
                Text("Swipe left on anything you want to remove. It waits here until you confirm.", style = MaterialTheme.typography.bodyMedium, color = colors.muted)
            }
        } else {
            Text(
                "These stay on your phone until you confirm. Tap one to look closer, or × to take it back.",
                style = MaterialTheme.typography.bodySmall, color = colors.muted, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
            LazyVerticalGrid(
                // Three across on a phone; fewer when large text needs bigger tiles, more on a tablet.
                columns = GridCells.Adaptive(96.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.6f)),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(items, key = { it.key }) { item ->
                    Box(
                        Modifier.aspectRatio(1f).softCard(22.dp, elevation = 8.dp, color = colors.surfaceHigh)
                            .clickable(onClickLabel = "Look closer") { viewing = item }
                            .semantics { contentDescription = "${if (item.isVideo) "Video" else "Photo"}, ${formatBytes(item.size)}" },
                    ) {
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current).data(item.uri).size(Size(320, 320)).build(),
                            contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                        )
                        Text(
                            formatBytes(item.size), style = MaterialTheme.typography.labelMedium, color = Color.White,
                            modifier = Modifier.align(Alignment.BottomStart).padding(6.dp).clip(RoundedCornerShape(50)).background(Color(0x99000000)).padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                        if (item.isVideo) VideoBadge(item.durationMs, Modifier.align(Alignment.TopStart).padding(6.dp))
                        // A full-size touch target around a small button, so it isn't missed (or hit) by accident.
                        Box(Modifier.align(Alignment.TopEnd).size(48.dp).clickable { vm.rescue(item.key) }, contentAlignment = Alignment.Center) {
                            Box(Modifier.size(28.dp).clip(CircleShape).background(Color(0x99000000)), contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Close, "Keep this one", tint = Color.White, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
        Column(Modifier.fillMaxWidth().softCard(32.dp, elevation = 24.dp).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 16.dp)) {
            if (vm.canManageMedia()) {
                Text("Media management is on, so Android won't ask again.", style = MaterialTheme.typography.bodySmall, color = colors.muted, modifier = Modifier.padding(bottom = 8.dp))
            }
            BigButton(
                text = if (settings.deletesForever) "Delete ${items.size} forever · ${formatBytes(total)}" else "Move ${items.size} to Trash · ${formatBytes(total)}",
                onClick = { if (settings.deletesForever) confirmForever = true else begin(false) },
                enabled = items.isNotEmpty() && !busy,
                container = colors.delete, content = Color.White,
                icon = Icons.Rounded.Delete,
                trailingArrow = false,
            )
            if (!settings.deletesForever && items.isNotEmpty()) {
                GhostButton("Delete forever instead", { confirmForever = true }, color = colors.muted)
            }
        }
    }

    viewing?.let { item ->
        MediaViewer(item, onClose = { viewing = null }) {
            BigButton("Keep this one", { viewing = null; vm.rescue(item.key) }, container = Color.White, content = Color.Black, icon = Icons.Rounded.Check)
        }
    }
    explainer?.let { permanent ->
        AlertDialog(
            onDismissRequest = { explainer = null },
            title = { Text("Android will ask you to confirm") },
            text = {
                Text(
                    if (permanent) "The next box is a system dialog, not ours. These items will be deleted permanently."
                    else "The next box is a system dialog, not ours. Items go to Trash first, so you can restore them for a limited time.",
                )
            },
            confirmButton = { TextButton(onClick = { explainer = null; vm.markExplainerSeen(); vm.startReview(permanent) }) { Text("Continue") } },
            dismissButton = { TextButton(onClick = { explainer = null }) { Text("Not yet") } },
        )
    }
    if (confirmForever) {
        AlertDialog(
            onDismissRequest = { confirmForever = false },
            title = { Text("Delete forever?") },
            text = { Text("${if (items.size == 1) "1 item" else "${items.size} items"} (${formatBytes(total)}) will be removed immediately and can't be restored from Trash.") },
            confirmButton = { TextButton(onClick = { confirmForever = false; begin(true) }) { Text("Delete forever", color = colors.delete) } },
            dismissButton = { TextButton(onClick = { confirmForever = false }) { Text("Cancel") } },
        )
    }
}
