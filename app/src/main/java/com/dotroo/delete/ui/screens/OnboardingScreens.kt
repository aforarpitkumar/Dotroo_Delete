package com.dotroo.delete.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.text.font.FontWeight
import com.dotroo.delete.ui.components.softCard
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.vector.ImageVector
import com.dotroo.delete.data.MediaAccess
import com.dotroo.delete.ui.components.BigButton
import com.dotroo.delete.ui.components.GhostButton
import com.dotroo.delete.ui.theme.Dotroo
import com.dotroo.delete.util.openAppSettings
import kotlinx.coroutines.launch

@Composable
fun WelcomeScreen(onDone: (advanced: Boolean) -> Unit) {
    val colors = Dotroo.colors
    val pages = 4
    val pager = rememberPagerState { pages }
    val scope = rememberCoroutineScope()
    var advanced by remember { mutableStateOf(false) }
    val last = pages - 1
    Column(Modifier.fillMaxSize().background(colors.bg).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.End) {
            if (pager.currentPage < last) GhostButton("Skip", { scope.launch { pager.animateScrollToPage(last) } }, Modifier.width(96.dp), color = colors.muted)
            else Spacer(Modifier.height(52.dp))
        }
        HorizontalPager(pager, Modifier.weight(1f)) { page ->
            if (page == last) {
                ModeChoice(advanced) { advanced = it }
            } else {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    when (page) {
                        0 -> SwipeDemo()
                        1 -> Badge(Icons.Rounded.Delete, colors.maybe)
                        else -> Badge(Icons.Rounded.Lock, colors.keep)
                    }
                    Spacer(Modifier.height(36.dp))
                    Text(
                        when (page) { 0 -> "Clear your gallery in minutes"; 1 -> "Nothing is deleted until you say so"; else -> "Private by design" },
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), color = colors.text, textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        when (page) {
                            0 -> "Swipe left to delete, right to keep. One photo at a time, with undo always one tap away."
                            1 -> "Deletes wait in a review tray. You confirm once, and items go to Trash first so you can change your mind."
                            else -> "Your photos stay on your phone. Everything is analysed on the device. No account, no uploads."
                        },
                        style = MaterialTheme.typography.bodyLarge, color = colors.muted, textAlign = TextAlign.Center,
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.Center) {
            repeat(pages) { i ->
                Box(
                    Modifier.padding(4.dp).size(if (i == pager.currentPage) 22.dp else 8.dp, 8.dp).clip(RoundedCornerShape(4.dp))
                        .background(if (i == pager.currentPage) colors.brand else colors.outline),
                )
            }
        }
        Box(Modifier.padding(horizontal = 24.dp, vertical = 16.dp)) {
            BigButton(if (pager.currentPage < last) "Continue" else "Get started", {
                if (pager.currentPage < last) scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } else onDone(advanced)
            })
        }
    }
}

/** Last setup step: Easy (just the essentials) or Advanced (everything). Changeable later in Settings. */
@Composable
private fun ModeChoice(advanced: Boolean, onPick: (Boolean) -> Unit) {
    val colors = Dotroo.colors
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp), verticalArrangement = Arrangement.Center) {
        Text("How do you want to use it?", style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), color = colors.text)
        Spacer(Modifier.height(6.dp))
        Text("You can switch any time in Settings.", style = MaterialTheme.typography.bodyMedium, color = colors.muted)
        Spacer(Modifier.height(24.dp))
        ModeCard(
            title = "Easy", tag = "Recommended",
            description = "Just swipe. One big button, a few quick cleanups, nothing else in the way.",
            icon = Icons.Rounded.AutoAwesome, tile = com.dotroo.delete.ui.components.TileColors.Green,
            selected = !advanced, onClick = { onPick(false) },
        )
        Spacer(Modifier.height(14.dp))
        ModeCard(
            title = "Advanced", tag = null,
            description = "Every queue, month and folder, similar shots, weekly goals, activity stats and full controls.",
            icon = Icons.Rounded.Tune, tile = com.dotroo.delete.ui.components.TileColors.Purple,
            selected = advanced, onClick = { onPick(true) },
        )
    }
}

@Composable
private fun ModeCard(
    title: String, tag: String?, description: String, icon: ImageVector,
    tile: Pair<androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color>,
    selected: Boolean, onClick: () -> Unit,
) {
    val colors = Dotroo.colors
    val shape = RoundedCornerShape(28.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .softCard(28.dp, elevation = if (selected) 20.dp else 10.dp)
            .border(if (selected) 2.dp else 0.dp, if (selected) colors.brand else androidx.compose.ui.graphics.Color.Transparent, shape)
            .clickable(onClick = onClick)
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        com.dotroo.delete.ui.components.GradientTile(icon, tile, size = 56.dp)
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            // The tag drops to its own line when large text leaves no room beside the title.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = colors.text)
                if (tag != null) com.dotroo.delete.ui.components.Pill(tag, colors.brand)
            }
            Text(description, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
        }
        Box(
            Modifier.size(26.dp).clip(CircleShape)
                .background(if (selected) colors.brand else colors.surfaceHigh),
            contentAlignment = Alignment.Center,
        ) { if (selected) Icon(Icons.Rounded.Check, null, tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(16.dp)) }
    }
}

@Composable
private fun Badge(icon: ImageVector, tint: androidx.compose.ui.graphics.Color) {
    Box(Modifier.size(150.dp).clip(CircleShape).background(tint.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(64.dp))
    }
}

/** A looping card that leans left (delete), then right (keep): the whole gesture, no video needed. */
@Composable
private fun SwipeDemo() {
    val colors = Dotroo.colors
    val t = rememberInfiniteTransition(label = "demo")
    val x by t.animateFloat(
        -1f, 1f,
        infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "x",
    )
    Box(Modifier.size(220.dp, 260.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(180.dp, 230.dp).graphicsLayer { scaleX = 0.92f; scaleY = 0.92f; translationY = 24f }.clip(RoundedCornerShape(28.dp)).background(colors.surfaceHigh))
        Box(
            Modifier.size(180.dp, 230.dp)
                .graphicsLayer { translationX = x * 90f; rotationZ = x * 10f }
                .clip(RoundedCornerShape(28.dp))
                .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(colors.brand, colors.brandEnd))),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.PhotoLibrary, null, tint = colors.onAccent.copy(alpha = 0.7f), modifier = Modifier.size(56.dp))
        }
        val dAlpha = (-x).coerceIn(0f, 1f)
        val kAlpha = x.coerceIn(0f, 1f)
        Icon(Icons.Rounded.Delete, null, tint = colors.delete, modifier = Modifier.align(Alignment.CenterStart).size(36.dp).graphicsLayer { alpha = dAlpha })
        Icon(Icons.Rounded.Check, null, tint = colors.keep, modifier = Modifier.align(Alignment.CenterEnd).size(36.dp).graphicsLayer { alpha = kAlpha })
    }
}

@Composable
fun PermissionScreen(access: MediaAccess, permissions: Array<String>, onResult: () -> Unit) {
    val colors = Dotroo.colors
    val ctx = LocalContext.current
    var asked by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { asked = true; onResult() }
    Column(
        Modifier.fillMaxSize().background(colors.bg).statusBarsPadding().navigationBarsPadding().padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Only the text scrolls, so the button stays reachable with large system text.
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Badge(Icons.Rounded.PhotoLibrary, colors.brand)
            Spacer(Modifier.height(28.dp))
            Text("Dotroo Delete needs to see your photos and videos", style = MaterialTheme.typography.headlineMedium, color = colors.text, textAlign = TextAlign.Center)
            Spacer(Modifier.height(20.dp))
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Bullet("What we read", "Thumbnails and file details like size and date, to build your queues.")
                Bullet("What we never do", "Upload anything, or delete without you confirming each batch.")
                Bullet("Your choice", "You can allow selected photos only, and change this any time in Settings.")
            }
        }
        Spacer(Modifier.height(16.dp))
        BigButton(if (asked) "Try again" else "Allow access", { launcher.launch(permissions) })
        if (asked && access == MediaAccess.DENIED) {
            GhostButton("Open app settings", { ctx.openAppSettings() }, color = colors.muted)
        }
    }
}

@Composable
private fun Bullet(title: String, text: String) {
    val colors = Dotroo.colors
    Row(verticalAlignment = Alignment.Top) {
        Icon(Icons.Rounded.Check, null, tint = colors.brand, modifier = Modifier.padding(top = 2.dp).size(20.dp))
        Column(Modifier.padding(start = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = colors.text)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
        }
    }
}
