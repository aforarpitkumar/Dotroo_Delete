package com.dotroo.delete.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dotroo.delete.data.Settings
import com.dotroo.delete.data.TrashStatus
import com.dotroo.delete.domain.OpKind
import com.dotroo.delete.ui.MainViewModel
import com.dotroo.delete.ui.components.BigButton
import com.dotroo.delete.ui.components.GhostButton
import com.dotroo.delete.ui.components.ProgressRing
import com.dotroo.delete.ui.components.RollingText
import com.dotroo.delete.ui.components.softCard
import com.dotroo.delete.ui.theme.Dotroo
import com.dotroo.delete.util.Haptics
import com.dotroo.delete.util.formatBytes
import kotlinx.coroutines.delay

@Composable
fun ResultScreen(vm: MainViewModel, settings: Settings, onFreeNow: (batchId: Long) -> Unit, onNextQueue: () -> Unit, onDone: () -> Unit) {
    val result by vm.lastResult.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val entries by vm.trashEntries.collectAsStateWithLifecycle()
    val colors = Dotroo.colors
    val r = result
    // What "Free the space now" would delete: this batch only, and only what is still in Trash.
    val batch = if (r != null && r.kind == OpKind.TRASH) entries.filter { it.batchId == r.batchId && it.status == TrashStatus.IN_TRASH.code } else emptyList()
    var confirmFree by remember { mutableStateOf(false) }
    val view = LocalView.current
    val level = androidx.compose.runtime.rememberUpdatedState(settings.haptics)
    val haptics = remember(view) { Haptics(view) { level.value } }
    val context = LocalContext.current

    // The big number rolls up from zero a beat after the screen appears.
    var shown by remember { mutableStateOf(0L) }
    val target = r?.bytes ?: 0L
    LaunchedEffect(target, r) {
        shown = 0L
        delay(350)
        shown = target
        if (r != null && r.items > 0) haptics.complete()
    }

    var askNotif by remember { mutableStateOf(false) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { askNotif = false }
    LaunchedEffect(r) {
        if (r != null && r.items > 0 && !r.cancelled && !settings.notifPromptShown && Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) { delay(1200); askNotif = true }
    }

    val check = remember { Animatable(0f) }
    LaunchedEffect(r) { check.snapTo(0f); check.animateTo(1f, spring(0.7f, Spring.StiffnessLow)) }

    Column(
        Modifier.fillMaxSize().background(colors.bg).statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(32.dp))
        val good = r != null && r.items > 0
        val ringColor = if (good) colors.keep else colors.maybe
        Box(Modifier.size(96.dp).clip(CircleShape).background(ringColor.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(48.dp)) {
                val p = Path().apply {
                    moveTo(size.width * 0.12f, size.height * 0.55f)
                    lineTo(size.width * 0.40f, size.height * 0.82f)
                    lineTo(size.width * 0.90f, size.height * 0.20f)
                }
                val m = PathMeasure().apply { setPath(p, false) }
                val out = Path()
                m.getSegment(0f, m.length * check.value, out, true)
                if (good) drawPath(out, ringColor, style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                else drawLine(ringColor, Offset(size.width * 0.5f, size.height * 0.15f), Offset(size.width * 0.5f, size.height * 0.62f), strokeWidth = 6.dp.toPx(), cap = StrokeCap.Round)
                if (!good) drawCircle(ringColor, 4.dp.toPx(), Offset(size.width * 0.5f, size.height * 0.88f))
            }
        }
        Spacer(Modifier.height(24.dp))

        if (r == null) {
            Text("All done", style = MaterialTheme.typography.headlineMedium, color = colors.text)
        } else if (r.cancelled && r.items == 0) {
            Text("Nothing was changed", style = MaterialTheme.typography.headlineMedium, color = colors.text)
            Spacer(Modifier.height(8.dp))
            Text(
                "You cancelled the Android dialog. " +
                    if (r.kind == OpKind.TRASH || r.kind == OpKind.PERMANENT) "Everything you staged is still waiting in Review." else "Everything is still in Trash.",
                style = MaterialTheme.typography.bodyMedium, color = colors.muted, textAlign = TextAlign.Center)
        } else if (r.items == 0) {
            Text("Couldn't complete that", style = MaterialTheme.typography.headlineMedium, color = colors.text)
            Spacer(Modifier.height(8.dp))
            Text(
                "Android didn't apply the change to ${r.failed} item${if (r.failed == 1) "" else "s"}. " +
                    if (r.kind == OpKind.TRASH || r.kind == OpKind.PERMANENT) "They are still staged, so you can try again." else "You can try again from Trash.",
                style = MaterialTheme.typography.bodyMedium, color = colors.muted, textAlign = TextAlign.Center)
        } else {
            RollingText(formatBytes(shown), MaterialTheme.typography.displayLarge, colors.text)
            Spacer(Modifier.height(4.dp))
            Text(
                when (r.kind) {
                    OpKind.TRASH -> "moved to Trash"
                    OpKind.PERMANENT -> "deleted for good"
                    OpKind.FREE_TRASH -> "freed on your phone"
                    OpKind.RESTORE -> "restored to your gallery"
                },
                style = MaterialTheme.typography.titleLarge, color = colors.muted,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "${r.items} item${if (r.items == 1) "" else "s"}" + if (r.failed > 0) " · ${r.failed} couldn't be changed" else "",
                style = MaterialTheme.typography.bodyMedium, color = colors.muted,
            )
            if (r.kind == OpKind.TRASH) {
                Spacer(Modifier.height(10.dp))
                Text(
                    "Space is released once Trash is emptied or expires. You can free it right now.",
                    style = MaterialTheme.typography.bodySmall, color = colors.muted, textAlign = TextAlign.Center,
                )
            }
        }

        Spacer(Modifier.height(28.dp))
        // Weekly goal (Advanced only)
        if (settings.advancedMode) {
        val goal = progress.weeklyGoalBytes.coerceAtLeast(1L)
        Row(Modifier.fillMaxWidth().softCard(28.dp).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            ProgressRing(progress.weekBytes.toFloat() / goal, 64.dp, 8.dp, colors.brand) {
                Text("${(progress.weekBytes * 100 / goal).coerceAtMost(999)}%", style = MaterialTheme.typography.labelLarge, color = colors.text)
            }
            Column(Modifier.padding(start = 16.dp)) {
                Text("This week", style = MaterialTheme.typography.titleMedium, color = colors.text)
                Text("${formatBytes(progress.weekBytes)} of ${formatBytes(goal)} goal", style = MaterialTheme.typography.bodyMedium, color = colors.muted)
            }
        }
        }
        Spacer(Modifier.height(24.dp))
        if (batch.isNotEmpty()) {
            BigButton("Free the space now", { confirmFree = true }, enabled = !busy, container = colors.brand, content = Color.White)
            Spacer(Modifier.height(8.dp))
        }
        BigButton("Clean something else", onNextQueue, container = colors.surfaceHigh, content = colors.text)
        GhostButton("Done", onDone, color = colors.muted)
    }

    if (confirmFree && r != null) {
        val total = formatBytes(batch.sumOf { it.bytes })
        AlertDialog(
            onDismissRequest = { confirmFree = false },
            title = { Text("Free $total now?") },
            text = {
                Text(
                    (if (batch.size == 1) "The item you just moved" else "The ${batch.size} items you just moved") +
                        " to Trash will be deleted permanently and can't be restored. Anything else in Trash stays there.",
                )
            },
            confirmButton = { TextButton(onClick = { confirmFree = false; onFreeNow(r.batchId) }) { Text("Delete forever", color = colors.delete) } },
            dismissButton = { TextButton(onClick = { confirmFree = false }) { Text("Cancel") } },
        )
    }
    if (askNotif && !confirmFree) {
        AlertDialog(
            onDismissRequest = { askNotif = false; vm.markNotifPromptShown() },
            title = { Text("A gentle weekly nudge?") },
            text = { Text("We can tell you when there's something worth cleaning or your phone is almost full. At most one a week, and you choose what we send.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.markNotifPromptShown()
                    if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) else askNotif = false
                }) { Text("Yes, please") }
            },
            dismissButton = { TextButton(onClick = { askNotif = false; vm.markNotifPromptShown() }) { Text("Not now") } },
        )
    }
}
