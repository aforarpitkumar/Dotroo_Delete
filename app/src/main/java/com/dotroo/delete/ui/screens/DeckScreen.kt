package com.dotroo.delete.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.DisposableEffect
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Size
import com.dotroo.delete.data.MediaItem
import com.dotroo.delete.data.Settings
import com.dotroo.delete.ui.DeckAction
import com.dotroo.delete.ui.DeckViewModel
import com.dotroo.delete.ui.components.BigButton
import com.dotroo.delete.ui.components.GhostButton
import com.dotroo.delete.ui.components.RollingText
import com.dotroo.delete.ui.components.StatTile
import com.dotroo.delete.ui.components.CircleButton
import com.dotroo.delete.ui.components.TileColors
import com.dotroo.delete.ui.components.softCard
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.font.FontWeight
import com.dotroo.delete.ui.components.SwipeStack
import com.dotroo.delete.ui.components.rememberSwipeStackState
import com.dotroo.delete.ui.theme.Dotroo
import com.dotroo.delete.util.Haptics
import com.dotroo.delete.util.formatBytes
import androidx.media3.common.MediaItem as ExoMediaItem

@Composable
fun DeckScreen(
    vm: DeckViewModel,
    settings: Settings,
    onExit: () -> Unit,
    onReview: () -> Unit,
    onNextQueue: () -> Unit,
    onFirstSwipe: () -> Unit,
) {
    val state = vm.state // snapshot state: written synchronously by each swipe
    val stagedCount by vm.stagedCount.collectAsStateWithLifecycle()
    val stagedBytes by vm.stagedBytes.collectAsStateWithLifecycle()
    val view = LocalView.current
    val level = androidx.compose.runtime.rememberUpdatedState(settings.haptics)
    val haptics = remember(view) { Haptics(view) { level.value } }
    val stack = rememberSwipeStackState(settings.reduceMotion)
    var viewing by remember { mutableStateOf<MediaItem?>(null) }
    val colors = Dotroo.colors

    BackHandler(enabled = viewing == null) { onExit() }
    BackHandler(enabled = viewing != null) { viewing = null }

    Box(Modifier.fillMaxSize().background(colors.bg)) {
        // Edge glow that follows the drag: red on the left, green on the right, amber on top.
        Canvas(Modifier.fillMaxSize()) {
            val d = stack.deleteProgress() * 0.22f
            val k = stack.keepProgress() * 0.22f
            val m = stack.maybeProgress() * 0.22f
            if (d > 0.002f) drawRect(Brush.horizontalGradient(listOf(colors.delete.copy(alpha = d), Color.Transparent), endX = size.width * 0.55f))
            if (k > 0.002f) drawRect(Brush.horizontalGradient(listOf(Color.Transparent, colors.keep.copy(alpha = k)), startX = size.width * 0.45f))
            if (m > 0.002f) drawRect(Brush.verticalGradient(listOf(colors.maybe.copy(alpha = m), Color.Transparent), endY = size.height * 0.4f))
        }

        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            // Top bar: round close button, title with position, and the review pill.
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                CircleButton(Icons.Rounded.Close, "Close", onExit, size = 46.dp)
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(state.title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = colors.text, maxLines = 1)
                    if (!state.loading && state.queue.isNotEmpty()) {
                        Text(
                            "${(state.pos + 1).coerceAtMost(state.queue.size)} of ${state.queue.size}",
                            style = MaterialTheme.typography.bodySmall, color = colors.muted,
                        )
                    }
                }
                ReviewChip(stagedCount, stagedBytes, onReview)
            }
            ProgressLine(state.progress)

            fun undo() {
                val action = vm.undo() ?: return
                haptics.undo()
                stack.playUndo(action, vm.state.pos)
            }

            if (state.loading) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("Getting your cards ready…", color = colors.muted, style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                val top = state.queue.getOrNull(state.pos)
                val actions = remember(top?.key) {
                    listOf(
                        CustomAccessibilityAction("Delete") { stack.trigger(DeckAction.DELETE); true },
                        CustomAccessibilityAction("Keep") { stack.trigger(DeckAction.KEEP); true },
                        CustomAccessibilityAction("Maybe, review later") { stack.trigger(DeckAction.MAYBE); true },
                    )
                }
                // The stack stays composed even when the queue is finished, so the last card can finish leaving
                // and an undo can glide the card back in; the summary fades in over it afterwards.
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    SwipeStack(
                        state = stack,
                        queue = state.queue, pos = state.pos, notes = state.notes,
                        haptics = haptics,
                        wiggleHint = !settings.coachSeen && state.pos == 0,
                        allowMaybe = settings.advancedMode,
                        onDecide = {
                            if (!settings.coachSeen) onFirstSwipe()
                            vm.decide(it)
                        },
                        onTap = { viewing = it },
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 30.dp)
                            .semantics {
                                contentDescription = top?.let { "${if (it.isVideo) "Video" else "Photo"}, ${formatBytes(it.size)}" } ?: ""
                                customActions = actions
                            },
                    )
                    androidx.compose.animation.AnimatedVisibility(
                        visible = state.finished,
                        // Crossfades over the last card as it leaves, so there is never a blank beat.
                        enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(240, delayMillis = 60)),
                        exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120)),
                    ) {
                        FinishedPanel(
                            modifier = Modifier.fillMaxSize().background(colors.bg),
                            empty = state.queue.isEmpty(),
                            keeps = state.keeps, deletes = state.deletes, maybes = state.maybes, showMaybe = settings.advancedMode,
                            sessionBytes = state.sessionStagedBytes,
                            stagedCount = stagedCount, stagedBytes = stagedBytes,
                            canUndo = vm.canUndo,
                            onUndo = ::undo,
                            onReview = onReview, onNext = onNextQueue, onDone = onExit,
                        )
                    }
                }
                if (!state.finished) {
                    Controls(
                        canUndo = vm.canUndo && state.pos > 0,
                        onDelete = { stack.trigger(DeckAction.DELETE) },
                        onKeep = { stack.trigger(DeckAction.KEEP) },
                        onMaybe = { stack.trigger(DeckAction.MAYBE) },
                        onUndo = ::undo,
                        showMaybe = settings.advancedMode,
                    )
                }
            }
        }

        viewing?.let { item ->
            Viewer(
                item = item,
                onClose = { viewing = null },
                onDecide = { a -> viewing = null; stack.trigger(a) },
            )
        }
    }
}

@Composable
private fun ReviewChip(count: Int, bytes: Long, onClick: () -> Unit) {
    val colors = Dotroo.colors
    var lastCount by remember { mutableStateOf(count) }
    var bump by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(count) { if (count > lastCount) bump = 1.06f; lastCount = count }
    val scale by animateFloatAsState(bump, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium), finishedListener = { bump = 1f }, label = "bump")
    Row(
        Modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .softCard(26.dp, elevation = 12.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Outlined.Delete, null, tint = if (count > 0) colors.delete else colors.muted, modifier = Modifier.size(18.dp))
        RollingText(
            if (count > 0) "$count · ${formatBytes(bytes)}" else "Review",
            MaterialTheme.typography.labelLarge, if (count > 0) colors.text else colors.muted,
        )
    }
}

@Composable
private fun ProgressLine(progress: Float) {
    val p by animateFloatAsState(progress, spring(stiffness = Spring.StiffnessLow), label = "progress")
    Box(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Dotroo.colors.surfaceHigh)) {
        Box(Modifier.fillMaxWidth(p).fillMaxSize().clip(RoundedCornerShape(2.dp)).background(Brush.horizontalGradient(listOf(Dotroo.colors.brand, Dotroo.colors.brandEnd))))
    }
}

@Composable
private fun Controls(canUndo: Boolean, onDelete: () -> Unit, onKeep: () -> Unit, onMaybe: () -> Unit, onUndo: () -> Unit, showMaybe: Boolean) {
    val colors = Dotroo.colors
    Column(Modifier.fillMaxWidth().padding(bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (showMaybe) {
            Row(
                Modifier.softCard(22.dp, elevation = 8.dp).clickable(onClick = onMaybe).padding(horizontal = 18.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Rounded.Schedule, null, tint = colors.maybe, modifier = Modifier.size(16.dp))
                Text("Maybe later", style = MaterialTheme.typography.labelLarge, color = colors.text)
            }
            Spacer(Modifier.height(14.dp))
        } else Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            RoundAction(Icons.Rounded.Delete, "Delete", Color(0xFFFF8A80) to Color(0xFFFF4D5A), 72.dp, onDelete)
            RoundAction(Icons.AutoMirrored.Rounded.Undo, "Undo", null, 54.dp, onUndo, enabled = canUndo)
            RoundAction(Icons.Rounded.Check, "Keep", TileColors.Green, 72.dp, onKeep)
        }
    }
}

/** A round action: a gradient disc with a white glyph, or (when [gradient] is null) a quiet white disc. */
@Composable
private fun RoundAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    gradient: Pair<Color, Color>?,
    size: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    val colors = Dotroo.colors
    var pressed by remember { mutableStateOf(false) }
    val s by animateFloatAsState(if (pressed) 0.9f else 1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium), label = "press")
    val base = Modifier
        .size(size)
        .graphicsLayer { scaleX = s; scaleY = s; alpha = if (enabled) 1f else 0.4f }
    val styled = if (gradient != null) {
        base
            .shadow(16.dp, CircleShape, clip = false, ambientColor = gradient.second.copy(alpha = 0.25f), spotColor = gradient.second.copy(alpha = 0.45f))
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(gradient.first, gradient.second)))
    } else base.softCard(size / 2, elevation = 12.dp)
    Box(
        styled
            .pointerInput(enabled) {
                detectTapGestures(onPress = { pressed = true; tryAwaitRelease(); pressed = false }, onTap = { if (enabled) onClick() })
            }
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = if (gradient != null) Color.White else colors.text, modifier = Modifier.size(size * 0.42f))
    }
}

@Composable
private fun FinishedPanel(
    modifier: Modifier,
    empty: Boolean,
    keeps: Int, deletes: Int, maybes: Int, showMaybe: Boolean,
    sessionBytes: Long,
    stagedCount: Int, stagedBytes: Long,
    canUndo: Boolean,
    onUndo: () -> Unit, onReview: () -> Unit, onNext: () -> Unit, onDone: () -> Unit,
) {
    val colors = Dotroo.colors
    Column(modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(if (empty) "Nothing to review here" else "Queue finished", style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), color = colors.text)
        Spacer(Modifier.height(6.dp))
        Text(
            if (empty) "You've already been through everything in this queue." else "Nice. Nothing is deleted until you confirm it.",
            style = MaterialTheme.typography.bodyMedium, color = colors.muted,
        )
        if (!empty) {
            Spacer(Modifier.height(24.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatTile("Kept", "$keeps", Modifier.weight(1f), colors.keep)
                StatTile("To delete", "$deletes", Modifier.weight(1f), colors.delete)
                if (showMaybe || maybes > 0) StatTile("Maybe", "$maybes", Modifier.weight(1f), colors.maybe)
            }
            if (sessionBytes > 0) {
                Spacer(Modifier.height(16.dp))
                Text("${formatBytes(sessionBytes)} ready to clear this session", style = MaterialTheme.typography.titleMedium, color = colors.text)
            }
        }
        Spacer(Modifier.height(28.dp))
        if (stagedCount > 0) {
            BigButton("Review $stagedCount · ${formatBytes(stagedBytes)}", onReview, container = colors.delete, content = Color.White, trailingArrow = true)
            Spacer(Modifier.height(10.dp))
        }
        BigButton("Next queue", onNext, container = if (stagedCount > 0) colors.surfaceHigh else colors.accent, content = if (stagedCount > 0) colors.text else colors.onAccent)
        if (canUndo) GhostButton("Undo last", onUndo, color = colors.muted)
        GhostButton("Done", onDone, color = colors.muted)
    }
}

/** Full-screen look at one item, with pinch and double-tap zoom, or a video with controls. */
@Composable
private fun Viewer(item: MediaItem, onClose: () -> Unit, onDecide: (DeckAction) -> Unit) {
    val colors = Dotroo.colors
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (item.isVideo) {
            val ctx = LocalContext.current
            val player = remember(item.key) {
                ExoPlayer.Builder(ctx).build().apply { setMediaItem(ExoMediaItem.fromUri(item.uri)); prepare(); playWhenReady = true }
            }
            DisposableEffect(player) { onDispose { player.release() } }
            AndroidView(factory = { PlayerView(it).apply { this.player = player; useController = true } }, modifier = Modifier.fillMaxSize())
        } else {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(item.uri).size(Size.ORIGINAL).build(),
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale = (scale * zoom).coerceIn(1f, 5f)
                            offset = if (scale <= 1.01f) Offset.Zero else offset + pan
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures(onDoubleTap = { if (scale > 1.1f) { scale = 1f; offset = Offset.Zero } else scale = 2.5f })
                    }
                    .graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y },
                contentScale = androidx.compose.ui.layout.ContentScale.Fit,
            )
        }
        Box(Modifier.statusBarsPadding().padding(8.dp).size(48.dp).clip(CircleShape).background(Color(0x66000000)).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Close, "Close", tint = Color.White)
        }
        Row(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = if (item.isVideo) 120.dp else 20.dp),
            horizontalArrangement = Arrangement.spacedBy(40.dp),
        ) {
            RoundAction(Icons.Rounded.Delete, "Delete", Color(0xFFFF8A80) to Color(0xFFFF4D5A), 64.dp, { onDecide(DeckAction.DELETE) })
            RoundAction(Icons.Rounded.Check, "Keep", TileColors.Green, 64.dp, { onDecide(DeckAction.KEEP) })
        }
    }
}
