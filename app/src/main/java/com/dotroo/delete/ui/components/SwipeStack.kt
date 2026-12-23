package com.dotroo.delete.ui.components

import android.content.Context
import android.view.TextureView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Size
import com.dotroo.delete.data.MediaItem
import com.dotroo.delete.ui.DeckAction
import com.dotroo.delete.ui.theme.Dotroo
import com.dotroo.delete.util.Haptics
import com.dotroo.delete.util.formatBytes
import com.dotroo.delete.util.formatDuration
import com.dotroo.delete.util.relativeAge
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import androidx.media3.common.MediaItem as ExoMediaItem

/*
 * How the swipe engine works
 * --------------------------
 * - ONE pointer handler lives on the stack container and never restarts, so a finger that lands the instant a
 *   card leaves is not lost. It drives a single [SwipeStackState.offset] that always belongs to the current top card.
 * - Cards are keyed by their index in the queue. A committed card keeps its composable (no image reload, no video
 *   restart) and simply switches role from TOP to LEAVING; the next card becomes TOP in the same frame because the
 *   position is Compose snapshot state, written synchronously by the commit.
 * - The offset is written synchronously while dragging (no coroutine hop), so the card tracks the finger with no lag
 *   and a spring-back can never be overwritten by a late move.
 * - Only the top card pays for the full treatment (info, stamps, video). The next card is image-only and the one
 *   behind it is a flat placeholder, which keeps overdraw low during fast swipes.
 */

private val Accelerate = CubicBezierEasing(0.4f, 0f, 1f, 1f)
private val CardShape = RoundedCornerShape(32.dp)

internal enum class CardRole { TOP, NEXT, FAR, LEAVING }

/** A committed card on its way off screen. */
@Stable
internal class Flight(
    val index: Int,
    val item: MediaItem,
    val start: Offset,
    val target: Offset,
    val durationMs: Int,
    val action: DeckAction,
    val rotation: Float,
) {
    val progress = Animatable(0f)
    var job: Job? = null

    fun currentOffset(): Offset {
        val t = progress.value
        return Offset(start.x + (target.x - start.x) * t, start.y + (target.y - start.y) * t)
    }
}

/** Shared gesture state for the top card, so overlays and the buttons react to the same drag. */
@Stable
class SwipeStackState(val reduceMotion: Boolean) {
    val offset = Animatable(Offset.Zero, Offset.VectorConverter)
    internal val settle = Animatable(0f)
    internal var width by mutableFloatStateOf(1f)
    internal var height by mutableFloatStateOf(1f)
    internal var armedAxis by mutableIntStateOf(0) // 0 none, 1 delete(left), 2 keep(right), 3 maybe(up)
    internal var touching by mutableStateOf(false)
    internal var flights by mutableStateOf<Map<Int, Flight>>(emptyMap())
    internal var commitImpl: ((DeckAction) -> Unit)? = null
    internal var undoImpl: ((DeckAction, Int) -> Unit)? = null

    internal val thrX get() = width * 0.32f
    internal val thrY get() = height * 0.22f

    /** True while a committed card is still flying away. */
    val busy: Boolean get() = flights.isNotEmpty()

    fun deleteProgress() = (-offset.value.x / thrX).coerceIn(0f, 1f)
    fun keepProgress() = (offset.value.x / thrX).coerceIn(0f, 1f)
    fun maybeProgress() = (-offset.value.y / thrY).coerceIn(0f, 1f)
    fun dragProgress() = max(deleteProgress(), max(keepProgress(), maybeProgress()))

    /** Commits the top card as if it had been swiped (used by the on-screen buttons). */
    fun trigger(action: DeckAction) { commitImpl?.invoke(action) }

    /**
     * Call right after the view model undid [action]; [newPos] is the restored card's index. The card glides back
     * in from where it left (or from wherever it currently is, if it hasn't finished leaving).
     */
    fun playUndo(action: DeckAction, newPos: Int) { undoImpl?.invoke(action, newPos) }
}

@Composable
fun rememberSwipeStackState(reduceMotion: Boolean): SwipeStackState = remember(reduceMotion) { SwipeStackState(reduceMotion) }

/** One shared, silent video preview player. Created lazily and only started once a card has rested for a beat. */
@Stable
internal class VideoHost(private val context: Context) {
    private var exo: ExoPlayer? = null
    var renderedKey by mutableLongStateOf(Long.MIN_VALUE)
        private set
    var aspect by mutableFloatStateOf(1.78f)
        private set
    private var playingKey = Long.MIN_VALUE

    private val listener = object : Player.Listener {
        override fun onRenderedFirstFrame() { renderedKey = playingKey }
        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width > 0 && videoSize.height > 0) aspect = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
        }
    }

    private fun player(): ExoPlayer = exo ?: ExoPlayer.Builder(context).build().apply {
        repeatMode = Player.REPEAT_MODE_ONE
        volume = 0f
        addListener(listener)
    }.also { exo = it }

    fun play(item: MediaItem, view: TextureView) {
        if (playingKey == item.key && exo?.isPlaying == true) return
        playingKey = item.key
        renderedKey = Long.MIN_VALUE
        player().apply {
            setVideoTextureView(view)
            setMediaItem(ExoMediaItem.fromUri(item.uri))
            prepare()
            playWhenReady = true
        }
    }

    fun setPaused(paused: Boolean) {
        exo?.playWhenReady = !paused && playingKey != Long.MIN_VALUE
    }

    fun stop() {
        exo?.stop()
        exo?.clearMediaItems()
        playingKey = Long.MIN_VALUE
        renderedKey = Long.MIN_VALUE
    }

    fun release() {
        exo?.removeListener(listener)
        exo?.release()
        exo = null
    }
}

/** Owns the commit and undo animations. Everything it touches is read at call time, so it never goes stale. */
private class StackEngine(
    val state: SwipeStackState,
    val scope: kotlinx.coroutines.CoroutineScope,
    val pos: () -> Int,
    val queue: () -> List<MediaItem>,
    val decide: () -> (DeckAction) -> Unit,
    val haptics: () -> Haptics,
) {
    fun commit(action: DeckAction, start: Offset, velocity: Offset) {
        val index = pos()
        val item = queue().getOrNull(index) ?: return
        if (state.flights.containsKey(index)) return
        val w = state.width
        val h = state.height
        val dirX = when (action) { DeckAction.DELETE -> -1f; DeckAction.KEEP -> 1f; DeckAction.MAYBE -> 0f }
        val dist = if (action == DeckAction.MAYBE) h * 1.15f else w * 1.35f
        val drift = when {
            action == DeckAction.MAYBE -> 0f
            velocity == Offset.Zero -> if (action == DeckAction.KEEP) -h * 0.05f else h * 0.03f
            else -> (velocity.y / max(abs(velocity.x), 1f) * dist).coerceIn(-h * 0.4f, h * 0.4f)
        }
        val target = if (action == DeckAction.MAYBE) Offset(start.x * 0.4f, -dist) else Offset(dirX * dist, drift)
        val speed = max(hypot(velocity.x, velocity.y), 2600f)
        val travel = hypot(target.x - start.x, target.y - start.y)
        val duration = if (state.reduceMotion) 140 else (travel / speed * 1000).toInt().coerceIn(200, 340)
        val lift = state.dragProgress()
        val rotation = (start.x / w * 14f).coerceIn(-12f, 12f)

        val flight = Flight(index, item, start, target, duration, action, rotation)
        state.flights = state.flights + (index to flight)
        state.armedAxis = 0
        // The next card takes the (now empty) top slot in the same frame the data advances.
        scope.launch(start = CoroutineStart.UNDISPATCHED) { state.offset.snapTo(Offset.Zero) }
        if (!state.reduceMotion) {
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                state.settle.snapTo(1f - lift)
                state.settle.animateTo(0f, spring(0.8f, 500f))
            }
        }
        when (action) {
            DeckAction.DELETE -> haptics().delete()
            DeckAction.KEEP -> haptics().keep()
            DeckAction.MAYBE -> haptics().maybe()
        }
        decide()(action)
        flight.job = scope.launch {
            flight.progress.animateTo(1f, tween(duration, easing = Accelerate))
            state.flights = state.flights - index
        }
    }

    fun undo(action: DeckAction, index: Int) {
        val w = state.width
        val h = state.height
        val flying = state.flights[index]
        val start = if (flying != null) {
            flying.job?.cancel()
            state.flights = state.flights - index
            flying.currentOffset()
        } else when (action) {
            DeckAction.DELETE -> Offset(-w * 1.15f, 0f)
            DeckAction.KEEP -> Offset(w * 1.15f, 0f)
            DeckAction.MAYBE -> Offset(0f, -h * 0.9f)
        }
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            if (state.reduceMotion) {
                state.offset.snapTo(Offset.Zero)
            } else {
                state.offset.snapTo(start)
                state.offset.animateTo(Offset.Zero, spring(0.8f, 380f))
            }
        }
    }
}

/**
 * The card stack. The card follows the finger 1:1 and rotates up to 12 degrees about its bottom centre; releasing
 * past 32% of the width (or with a quick flick) sends it along the release velocity, otherwise it springs back.
 */
@Composable
fun SwipeStack(
    state: SwipeStackState,
    queue: List<MediaItem>,
    pos: Int,
    notes: Map<Long, String>,
    haptics: Haptics,
    wiggleHint: Boolean,
    /** Easy mode turns off the swipe-up "maybe" gesture, leaving just delete and keep. */
    allowMaybe: Boolean = true,
    onDecide: (DeckAction) -> Unit,
    onTap: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val posNow by rememberUpdatedState(pos)
    val queueNow by rememberUpdatedState(queue)
    val decideNow by rememberUpdatedState(onDecide)
    val tapNow by rememberUpdatedState(onTap)
    val hapticsNow by rememberUpdatedState(haptics)
    val allowMaybeNow by rememberUpdatedState(allowMaybe)
    val engine = remember(state, scope) {
        StackEngine(state, scope, { posNow }, { queueNow }, { decideNow }, { hapticsNow })
    }
    SideEffect {
        state.commitImpl = { a -> engine.commit(a, Offset.Zero, Offset.Zero) }
        state.undoImpl = { a, i -> engine.undo(a, i) }
    }
    val host = remember { VideoHost(context) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(host, lifecycleOwner) {
        // Don't keep decoding video while the app is in the background.
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> host.setPaused(true)
                androidx.lifecycle.Lifecycle.Event.ON_START -> host.setPaused(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer); host.release() }
    }

    val topItem = queue.getOrNull(pos)
    // Stop the preview once the top card is no longer a video (after the leaving card has cleared).
    LaunchedEffect(topItem?.key, topItem?.isVideo) {
        if (topItem?.isVideo != true) { delay(380); host.stop() }
    }

    // Warm the image cache a few cards ahead so fast swipes never reveal an empty card.
    LaunchedEffect(pos, queue.size) {
        val loader = SingletonImageLoader.get(context)
        for (k in 3..5) {
            val ahead = queue.getOrNull(pos + k) ?: break
            if (!ahead.isVideo) loader.enqueue(ImageRequest.Builder(context).data(ahead.uri).size(Size(1080, 1440)).build())
        }
    }

    // First-run nudge. Any touch cancels it (the drag's snapTo interrupts the animation).
    LaunchedEffect(wiggleHint) {
        if (wiggleHint && !state.reduceMotion) {
            delay(800)
            if (state.touching || state.busy || posNow != 0) return@LaunchedEffect
            val w = state.width
            state.offset.animateTo(Offset(-w * 0.14f, 0f), tween(320))
            state.offset.animateTo(Offset(w * 0.14f, 0f), tween(520))
            state.offset.animateTo(Offset.Zero, spring(0.65f, 380f))
        }
    }

    BoxWithConstraints(modifier.systemGestureExclusion()) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        SideEffect { state.width = w; state.height = h }
        val cardRatio = if (h > 0) w / h else 0.7f

        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    val slop = viewConfiguration.touchSlop
                    val flingPx = 700.dp.toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val index = posNow
                        val item = queueNow.getOrNull(index) ?: return@awaitEachGesture
                        state.touching = true
                        // Grab the card even if it is still springing back or gliding in.
                        scope.launch(start = CoroutineStart.UNDISPATCHED) { state.offset.snapTo(state.offset.value) }
                        val grab = state.offset.value
                        val tracker = VelocityTracker()
                        tracker.addPosition(down.uptimeMillis, down.position)
                        var total = Offset.Zero
                        var current = grab
                        var axis = 0 // 1 horizontal, 2 up
                        var armed = false
                        var cancelled = false
                        try {
                            // Hand-rolled loop so the final (lift-off) position is never lost.
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null || (change.isConsumed && axis == 0)) { cancelled = true; break }
                                tracker.addPosition(change.uptimeMillis, change.position)
                                total = change.position - down.position
                                if (axis == 0 && hypot(total.x, total.y) > slop) {
                                    axis = if (allowMaybeNow && total.y < 0 && abs(total.y) > abs(total.x)) 2 else 1
                                }
                                if (axis != 0) {
                                    change.consume()
                                    current = if (axis == 1) Offset(grab.x + total.x, grab.y + total.y * 0.2f)
                                    else Offset(grab.x + total.x * 0.2f, (grab.y + total.y).coerceAtMost(0f))
                                    val o = current
                                    scope.launch(start = CoroutineStart.UNDISPATCHED) { state.offset.snapTo(o) }
                                    val p = if (axis == 1) abs(o.x) / state.thrX else (-o.y).coerceAtLeast(0f) / state.thrY
                                    val nowArmed = p >= 1f
                                    if (nowArmed && !armed) haptics.thresholdActivate()
                                    if (!nowArmed && armed) haptics.thresholdDeactivate()
                                    armed = nowArmed
                                    state.armedAxis = if (!nowArmed) 0 else if (axis == 2) 3 else if (o.x < 0) 1 else 2
                                }
                                if (!change.pressed) break
                            }
                        } finally {
                            state.touching = false
                            state.armedAxis = 0
                        }
                        val v = tracker.calculateVelocity()
                        val velocity = Offset(v.x, v.y)
                        fun springBack() { scope.launch { state.offset.animateTo(Offset.Zero, spring(0.65f, 380f)) } }

                        if (cancelled || posNow != index) { springBack(); return@awaitEachGesture }
                        if (axis == 0) {
                            if (hypot(total.x, total.y) <= slop) tapNow(item)
                            return@awaitEachGesture
                        }
                        val cur = current
                        if (axis == 1) {
                            val fling = abs(velocity.x) > flingPx && abs(cur.x) > state.width * 0.12f && (velocity.x > 0) == (cur.x > 0)
                            if (abs(cur.x) > state.thrX || fling) {
                                engine.commit(if (cur.x < 0) DeckAction.DELETE else DeckAction.KEEP, cur, velocity)
                                return@awaitEachGesture
                            }
                        } else {
                            val fling = velocity.y < -flingPx && -cur.y > state.height * 0.08f
                            if (-cur.y > state.thrY || fling) {
                                engine.commit(DeckAction.MAYBE, cur, velocity)
                                return@awaitEachGesture
                            }
                        }
                        springBack()
                    }
                },
        ) {
            // Far-to-near, then anything still leaving on top.
            val window = (pos + 2 downTo pos).filter { it in queue.indices }
            val leaving = state.flights.keys.sorted().filter { it !in window }
            (window + leaving).forEach { i ->
                key(i) {
                    val flight = state.flights[i]
                    val item = flight?.item ?: queue.getOrNull(i)
                    if (item != null) {
                    val role = when {
                        flight != null -> CardRole.LEAVING
                        i == pos -> CardRole.TOP
                        i == pos + 1 -> CardRole.NEXT
                        else -> CardRole.FAR
                    }
                    val layerStrategy = if (item.isVideo) CompositingStrategy.Auto else CompositingStrategy.Offscreen
                    Box(
                        Modifier
                            .fillMaxSize()
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                            .graphicsLayer {
                                compositingStrategy = layerStrategy
                                transformOrigin = TransformOrigin(0.5f, 1f)
                                shape = CardShape
                                clip = false
                                shadowElevation = if (role == CardRole.TOP || role == CardRole.LEAVING) 10.dp.toPx() else 0f
                                when (role) {
                                    CardRole.LEAVING -> {
                                        val f = flight!!
                                        val t = f.progress.value
                                        translationX = f.start.x + (f.target.x - f.start.x) * t
                                        translationY = f.start.y + (f.target.y - f.start.y) * t
                                        rotationZ = if (state.reduceMotion) 0f
                                        else f.rotation + (if (f.action == DeckAction.DELETE) -8f else if (f.action == DeckAction.KEEP) 8f else 0f) * t
                                        val sc = if (f.action == DeckAction.DELETE) 1f - 0.08f * t else 1f
                                        scaleX = sc; scaleY = sc
                                        alpha = if (state.reduceMotion) 1f - t else 1f - ((t - 0.7f) / 0.3f).coerceIn(0f, 1f)
                                    }
                                    else -> {
                                        val slot = if (role == CardRole.TOP) state.settle.value.coerceAtLeast(0f)
                                        else ((i - pos) - state.dragProgress() + state.settle.value).coerceAtLeast(0f)
                                        val s = 1f - 0.04f * slot
                                        scaleX = s; scaleY = s
                                        translationY = 12.dp.toPx() * slot
                                        if (role == CardRole.TOP) {
                                            val o = state.offset.value
                                            translationX = o.x
                                            translationY += o.y
                                            rotationZ = (o.x / max(state.width, 1f) * 14f).coerceIn(-12f, 12f)
                                        }
                                    }
                                }
                            },
                    ) {
                        MediaCard(
                            item = item,
                            note = notes[item.key],
                            role = role,
                            cardRatio = cardRatio,
                            infoAlpha = {
                                when (role) {
                                    CardRole.NEXT -> state.dragProgress()
                                    CardRole.FAR -> 0f
                                    else -> 1f
                                }
                            },
                            deleteStamp = { if (role == CardRole.LEAVING) (if (flight?.action == DeckAction.DELETE) 1f else 0f) else stampCurve(state.deleteProgress()) },
                            keepStamp = { if (role == CardRole.LEAVING) (if (flight?.action == DeckAction.KEEP) 1f else 0f) else stampCurve(state.keepProgress()) },
                            maybeStamp = { if (!allowMaybe) 0f else if (role == CardRole.LEAVING) (if (flight?.action == DeckAction.MAYBE) 1f else 0f) else stampCurve(state.maybeProgress()) },
                            armedAxis = { state.armedAxis },
                            host = host,
                        )
                    }
                    }
                }
            }
        }
    }
}

/** Marks something as a video and says how long it is. */
@Composable
fun VideoBadge(durationMs: Long, modifier: Modifier = Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(50)).background(Color(0xB3000000)).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.PlayArrow, "Video", tint = Color.White, modifier = Modifier.size(14.dp))
        Text(formatDuration(durationMs), style = MaterialTheme.typography.labelMedium, color = Color.White, maxLines = 1)
    }
}

private fun stampCurve(p: Float) = ((p - 0.1f) / 0.5f).coerceIn(0f, 1f)

/**
 * A single photo or video card. Cost is tiered by [role]: the top and leaving cards are full, the next card is
 * image-only with its info fading in as it is revealed, and the card behind that is a flat placeholder.
 */
@Composable
internal fun MediaCard(
    item: MediaItem,
    note: String?,
    role: CardRole,
    cardRatio: Float,
    infoAlpha: () -> Float,
    deleteStamp: () -> Float,
    keepStamp: () -> Float,
    maybeStamp: () -> Float,
    armedAxis: () -> Int,
    host: VideoHost,
    modifier: Modifier = Modifier,
) {
    val colors = Dotroo.colors
    val flat = role == CardRole.FAR
    val cardModifier = modifier
        .fillMaxSize()
        .clip(CardShape)
        .background(colors.surfaceHigh)
        .border(1.dp, colors.outline.copy(alpha = 0.5f), CardShape)
    if (flat) {
        Box(cardModifier)
        return
    }

    val ctx = LocalContext.current
    // Odd aspect ratios (screenshots, panoramas) are shown whole instead of cropped.
    val ratio = if (item.height > 0) item.width.toFloat() / item.height else cardRatio
    val scale = if (item.isVideo || abs(ratio / cardRatio - 1f) > 0.45f) ContentScale.Fit else ContentScale.Crop
    Box(cardModifier) {
        if (scale == ContentScale.Fit) {
            // A tiny copy of the photo, stretched to fill the card, stands in for letterbox bars.
            AsyncImage(
                model = ImageRequest.Builder(ctx).data(item.uri).size(Size(40, 54)).build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(Modifier.fillMaxSize().background(Color(0x66000000)))
        }
        AsyncImage(
            model = ImageRequest.Builder(ctx).data(item.uri).size(Size(1080, 1440)).build(),
            contentDescription = null,
            contentScale = scale,
            modifier = Modifier.fillMaxSize(),
        )
        if (item.isVideo && (role == CardRole.TOP || role == CardRole.LEAVING)) VideoLayer(item, host, active = role == CardRole.TOP)

        Box(Modifier.fillMaxSize().graphicsLayer { alpha = infoAlpha() }) {
            Box(
                Modifier.fillMaxWidth().align(Alignment.BottomCenter).height(150.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000)))),
            )
            Column(Modifier.align(Alignment.BottomStart).padding(20.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    item.bucket.ifEmpty { if (item.isVideo) "Video" else "Photo" },
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = Color.White, maxLines = 1,
                )
                Text(
                    "${formatBytes(item.size)}  ·  ${relativeAge(item.dateMillis)}",
                    style = MaterialTheme.typography.bodyMedium, color = Color(0xE6FFFFFF), maxLines = 1,
                )
            }
            Row(Modifier.align(Alignment.TopStart).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (note != null) Pill(note, Color(0xB3000000))
            }
            if (item.isVideo) {
                VideoBadge(item.durationMs, Modifier.align(Alignment.TopEnd).padding(16.dp))
            }
        }
        if (role == CardRole.TOP || role == CardRole.LEAVING) {
            Stamp("DELETE", colors.delete, Alignment.TopEnd, 12f, 1, armedAxis, deleteStamp)
            Stamp("KEEP", colors.keep, Alignment.TopStart, -12f, 2, armedAxis, keepStamp)
            Stamp("MAYBE", colors.maybe, Alignment.TopCenter, 0f, 3, armedAxis, maybeStamp)
        }
    }
}

@Composable
private fun Stamp(text: String, color: Color, align: Alignment, rotation: Float, axis: Int, armedAxis: () -> Int, alphaOf: () -> Float) {
    val pop by animateFloatAsState(
        if (armedAxis() == axis) 1.1f else 1f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "stamp",
    )
    Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = align) {
        Text(
            text,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp),
            color = color,
            modifier = Modifier
                .graphicsLayer {
                    alpha = alphaOf()
                    rotationZ = rotation
                    scaleX = pop; scaleY = pop
                }
                .border(3.dp, color, RoundedCornerShape(12.dp))
                .background(Color(0x66000000), RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = 6.dp),
        )
    }
}

/** Silent looping preview. The shared player only starts once the card has rested for a moment on top. */
@Composable
private fun VideoLayer(item: MediaItem, host: VideoHost, active: Boolean) {
    var view by remember(item.key) { mutableStateOf<TextureView?>(null) }
    LaunchedEffect(active, view) {
        val v = view
        if (active && v != null) {
            delay(400)
            host.play(item, v)
        }
    }
    val itemAspect = if (item.height > 0) item.width.toFloat() / item.height else 1.78f
    BoxWithConstraints(
        Modifier.fillMaxSize().graphicsLayer { alpha = if (host.renderedKey == item.key) 1f else 0f },
        contentAlignment = Alignment.Center,
    ) {
        val aspect = if (host.renderedKey == item.key) host.aspect else itemAspect
        val boxRatio = maxWidth / maxHeight
        val (vw, vh) = if (aspect > boxRatio) maxWidth to maxWidth / aspect else maxHeight * aspect to maxHeight
        AndroidView(factory = { ctx -> TextureView(ctx).also { view = it } }, modifier = Modifier.size(vw, vh))
    }
}
