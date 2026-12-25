package dev.bookah.photos.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.composed
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import coil3.ImageLoader
import dev.bookah.photos.data.LibraryIndex
import dev.bookah.photos.design.PhotoTheme
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt

/** Column counts of the pinch steps (plan 6.3): big cells to the overview. */
val ColumnSteps = intArrayOf(3, 5, 9, 16)

/**
 * The continuous grid. Items are padded at the very start so the last row is full: the newest photo sits at the bottom right.
 * The grid opens scrolled to the newest. Pinching resizes the tiles with the fingers and ends on one of the column steps; the photo between the fingers stays there.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AllGrid(
    lib: LibraryIndex,
    previews: Previews,
    loader: ImageLoader,
    columns: Int,
    onColumns: (Int) -> Unit,
    selecting: Boolean,
    selected: Set<Long>,
    onToggle: (Int) -> Unit,
    onStartSelect: (Int) -> Unit,
    /** Selects or deselects every tile from position [from] to [to] (either order), as the finger moves across them. */
    onRangeSelect: (from: Int, to: Int, select: Boolean) -> Unit,
    onOpen: (Int) -> Unit,
    favourites: Set<Long>,
    topPadding: Dp,
    bottomPadding: Dp,
    state: LazyGridState,
    modifier: Modifier = Modifier,
) {
    val pad = (columns - lib.size % columns) % columns
    val total = lib.size + pad
    // the drag-select handler keeps running across recompositions, so it must read the CURRENT values, never the ones from the first composition
    val libNow = rememberUpdatedState(lib)
    val padNowState = rememberUpdatedState(pad)
    val selectingNow = rememberUpdatedState(selecting)
    val selectedNow = rememberUpdatedState(selected)
    val onStartNow = rememberUpdatedState(onStartSelect)
    val onRangeNow = rememberUpdatedState(onRangeSelect)
    val countNow = rememberUpdatedState(lib.size)
    val idAtNow = rememberUpdatedState<(Int) -> Long>({ i -> libNow.value.ids[i] })
    val sizePx = if (columns <= 3) 512 else 256
    val labeller = rememberPhotoLabeller()
    val zoom = remember { PinchZoom() }
    val shownColumns = remember { intArrayOf(columns) }
    SideEffect {
        // Here and not in the gesture: the next touch can lay the grid out before the new columns have reached it, and the request would be used up on the old ones.
        if (shownColumns[0] != columns) {
            shownColumns[0] = columns
            if (zoom.keepAnchor) {
                val info = state.layoutInfo
                state.requestScrollToItem(zoom.anchor + pad, (info.beforeContentPadding - (zoom.origin.y - info.viewportSize.width / columns / 2f)).roundToInt())
            }
            zoom.keepAnchor = false
        }
    }
    Box(
        modifier.fillMaxSize().pinchColumns(zoom, lib, state, columns, onColumns).dragSelect(state, countNow, idAtNow, padNowState, selectingNow, selectedNow, onStartNow, onRangeNow).semantics { stateDescription = "columns=$columns" }.testTag("grid"),
    ) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = state,
            contentPadding = PaddingValues(top = topPadding, bottom = bottomPadding),
            horizontalArrangement = Arrangement.spacedBy(1.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp),
            modifier = Modifier.fillMaxSize().graphicsLayer {
                val k = zoom.scale(columns)
                scaleX = k; scaleY = k
                if (k != 1f && size.width > 0f && size.height > 0f) transformOrigin = TransformOrigin(zoom.origin.x / size.width, zoom.origin.y / size.height)
            },
        ) {
            items(total, contentType = { 0 }) { cell ->
                val i = cell - pad
                if (i < 0) {
                    Box(Modifier.aspectRatio(1f))
                } else {
                    val isSel = lib.ids[i] in selected
                    Box(
                        Modifier.aspectRatio(1f)
                            .testTag("cell-${lib.ids[i]}")
                            .semantics { contentDescription = labeller(lib, i); this.selected = isSel }
                            .combinedClickable(onClick = { if (selecting) onToggle(i) else onOpen(i) }),
                    ) {
                        PhotoImage(i, lib, sizePx, previews, loader, Modifier.fillMaxSize())
                        CellBadges(lib, i, columns, lib.ids[i] in favourites)
                        if (selecting) SelectMark(isSel)
                    }
                }
            }
        }
    }
}

@Composable
private fun CellBadges(lib: LibraryIndex, i: Int, columns: Int, favourite: Boolean) {
    if (columns > 9) return          // too small to read
    Box(Modifier.fillMaxSize()) {
        if (lib.isLocalOnly(i)) {
            // only on this phone: not backed up yet
            Box(Modifier.align(Alignment.TopEnd).padding(6.dp)) { PhoneGlyph(Color.White) }
        }
        if (favourite) {
            Icon(Icons.Filled.Favorite, null, Modifier.align(Alignment.BottomEnd).padding(6.dp).size(14.dp), tint = Color.White)
        }
        if (lib.isRaw[i]) {
            Text(stringResource(R.string.raw_tile), Modifier.align(Alignment.Center), color = PhotoTheme.colors.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        if (lib.isVideo(i)) {
            Box(
                Modifier.align(Alignment.BottomStart).fillMaxSize()
                    .background(Brush.verticalGradient(0.7f to Color.Transparent, 1f to Color(0x80000000))),
            )
            androidx.compose.foundation.layout.Row(Modifier.align(Alignment.BottomStart).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.PlayArrow, null, Modifier.size(14.dp), tint = Color.White)
                val ms = lib.durationMs[i]
                if (ms > 0 && columns <= 5) Text(durationText(ms), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

internal fun durationText(ms: Int): String {
    val s = (ms + 500) / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

@Composable
fun SelectMark(selected: Boolean) {
    val c = PhotoTheme.colors
    Box(Modifier.fillMaxSize().background(if (selected) Color(0x33FFFFFF) else Color.Transparent)) {
        Box(
            Modifier.align(Alignment.BottomEnd).padding(6.dp).size(22.dp).clip(CircleShape)
                .background(if (selected) c.accent else Color(0x66000000)),
            contentAlignment = Alignment.Center,
        ) { if (selected) Icon(Icons.Filled.Check, null, Modifier.size(15.dp), tint = Color.White) }
    }
}

/**
 * The grid while two fingers pinch it. [effective] is how many columns would fit at the size the fingers ask for, for example 6.3; NaN when nobody pinches.
 * The grid is laid out with the next step that has at least that many columns and drawn enlarged, so it always fills the screen and nothing is laid out per frame.
 */
@Stable
internal class PinchZoom {
    var effective by mutableFloatStateOf(Float.NaN)
    var origin by mutableStateOf(Offset.Zero)
    var settling: Job? = null
    /** The photo between the fingers: it stays there when the columns change. */
    var anchor = 0
    /** The columns are about to change: put [anchor] back between the fingers as soon as they have. */
    var keepAnchor = false

    fun scale(columns: Int): Float = effective.let { if (it.isNaN()) 1f else (columns / it).coerceAtLeast(1f) }

    companion object {
        fun stepFor(effective: Float): Int = ColumnSteps.firstOrNull { it >= effective * 0.9999f } ?: ColumnSteps.last()
        fun nearestStep(effective: Float): Int = ColumnSteps.minBy { abs(ln(it / effective)) }
    }
}

/**
 * Two-finger pinch: the tiles grow and shrink with the fingers, and settle on the nearest column step when they are lifted. It watches the events first and takes
 * over only while two fingers are down; after that it keeps consuming until every finger is lifted, otherwise the last finger would scroll the grid and throw the
 * reader up or down the timeline. The pointer block never restarts (current values are read through State), because a restart would drop the fingers.
 */
private fun Modifier.pinchColumns(zoom: PinchZoom, lib: LibraryIndex, state: LazyGridState, columns: Int, onColumns: (Int) -> Unit): Modifier = composed {
    val libNow by rememberUpdatedState(lib)
    val columnsNow by rememberUpdatedState(columns)
    val onColumnsNow by rememberUpdatedState(onColumns)
    val scope = rememberCoroutineScope()
    Modifier.pointerInput(Unit) {
        var laidOut = columnsNow
        fun padOf(c: Int) = (c - libNow.size % c) % c
        fun show(effective: Float, final: Boolean = false) {
            zoom.effective = effective
            var step = PinchZoom.stepFor(effective)
            // a little past the step before going to fewer columns, so fingers that hover there do not flip the grid back and forth
            if (!final && step < laidOut && effective > step * 0.96f) step = ColumnSteps.first { it > step }.coerceAtMost(laidOut)
            if (step == laidOut) return
            laidOut = step
            onColumnsNow(step)
            zoom.keepAnchor = true
        }
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var scale = 1f
            var from = Float.NaN                                                       // set once the second finger is down
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (from.isNaN() && event.changes.count { it.pressed } >= 2 && libNow.size > 0) {
                    zoom.settling?.cancel()
                    laidOut = columnsNow
                    from = if (zoom.effective.isNaN()) laidOut.toFloat() else zoom.effective
                    if (zoom.effective.isNaN()) {
                        val at = event.calculateCentroid(useCurrent = true)
                        zoom.origin = at
                        val y = at.y - state.layoutInfo.beforeContentPadding
                        val hit = state.layoutInfo.visibleItemsInfo.minByOrNull { (Offset(it.offset.x + it.size.width / 2f, it.offset.y + it.size.height / 2f) - Offset(at.x, y)).getDistanceSquared() }
                        zoom.anchor = ((hit?.index ?: state.firstVisibleItemIndex) - padOf(laidOut)).coerceIn(0, libNow.size - 1)
                    }
                }
                if (!from.isNaN()) {
                    event.changes.forEach { it.consume() }
                    scale *= event.calculateZoom()
                    var e = (from / scale).coerceIn(ColumnSteps.first() / 1.12f, ColumnSteps.last().toFloat())
                    if (e > from && e < from * 1.05f) e = from                        // fingers are never quite still: do not flick to the next step and back
                    show(e)
                }
            } while (event.changes.any { it.pressed })
            if (!from.isNaN()) {
                val start = zoom.effective
                val target = PinchZoom.nearestStep(start).toFloat()
                zoom.settling = scope.launch {
                    animate(start, target, animationSpec = tween(180)) { v, _ -> show(v) }
                    show(target, final = true)
                    zoom.effective = Float.NaN
                }
            }
        }
    }
}

/** A thin handle at the right edge; dragging it scrolls through the whole library and shows the month in a bubble. */
@Composable
fun FastScroller(
    lib: LibraryIndex,
    state: LazyGridState,
    columns: Int,
    topPadding: Dp,
    bottomPadding: Dp,
    locale: Locale,
    modifier: Modifier = Modifier,
) {
    var dragging by remember { mutableStateOf(false) }
    var fraction by remember { mutableFloatStateOf(0f) }
    val unknown = stringResource(R.string.unknown_date)
    val pad = (columns - lib.size % columns) % columns
    // read through State: the gesture block and the calculations below outlive a change of the columns, the filter or the library
    val last by rememberUpdatedState((lib.size + pad - 1).coerceAtLeast(0))
    /** Where the handle is, 0 to 1. Only read while placing or drawing, so scrolling moves the handle without rebuilding anything. */
    fun shown(): Float = if (dragging) fraction else if (last == 0) 0f else (state.firstVisibleItemIndex.toFloat() / last).coerceIn(0f, 1f)
    // the grid follows the newest finger position, one jump per frame; positions it could not keep up with are skipped, not queued
    // (a channel that keeps only the newest: the last position still arrives when the finger is lifted right after a quick drag)
    val jumps = remember { Channel<Int>(Channel.CONFLATED) }
    LaunchedEffect(state) {
        for (item in jumps) launch { state.scrollToItem(item) }.join()       // its own job: a finger on the grid may end this jump, not the ones after it
    }
    fun dragTo(y: Float, height: Int) { fraction = (y / height).coerceIn(0f, 1f); jumps.trySend((fraction * last).roundToInt()) }
    val thumbH = 44.dp
    BoxWithConstraints(
        modifier.fillMaxHeight().width(36.dp).padding(top = topPadding, bottom = bottomPadding).testTag("fast-scroller")
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { dragging = true; dragTo(it.y, size.height) },
                    onDragEnd = { dragging = false },
                    onDragCancel = { dragging = false },
                ) { change, _ -> dragTo(change.position.y, size.height) }
            },
    ) {
        val travel = with(LocalDensity.current) { (maxHeight - thumbH).coerceAtLeast(0.dp).toPx() }
        // the visible handle: a slim rounded bar, wider while dragging
        Box(
            Modifier.align(Alignment.TopEnd).offset { IntOffset(0, (travel * shown()).roundToInt()) }.padding(end = 4.dp).width(if (dragging) 6.dp else 4.dp).height(thumbH)
                .testTag("fast-scroll-handle").clip(RoundedCornerShape(3.dp)).background(PhotoTheme.colors.textSecondary.copy(alpha = if (dragging) 0.9f else 0.5f)),
        )
        if (dragging && lib.size > 0) {
            val label by remember(lib, pad, locale, unknown) {
                derivedStateOf { lib.monthYearLabel(((fraction * last).roundToInt() - pad).coerceIn(0, lib.size - 1), locale, unknown) }
            }
            Box(
                Modifier.align(Alignment.TopEnd).offset { IntOffset(-24.dp.roundToPx(), (travel * shown()).roundToInt()) }.clip(RoundedCornerShape(16.dp))
                    .background(PhotoTheme.colors.barFill).padding(horizontal = 14.dp, vertical = 8.dp),
            ) { Text(label, style = MaterialTheme.typography.titleMedium, color = PhotoTheme.colors.textPrimary) }
        }
    }
}


/**
 * Select by dragging. Two ways, both without lifting the finger:
 *  - press and hold a tile (not selecting yet): select mode starts with that tile, and sliding over more tiles adds them;
 *  - already in select mode: drag sideways over tiles: the first tile decides whether the drag selects or deselects.
 * A mostly vertical drag is left alone so the grid scrolls. Near the top or bottom edge the grid scrolls by itself while dragging.
 * The handler watches events first and never restarts mid-gesture (values are read through lambdas).
 */
fun Modifier.dragSelect(
    state: LazyGridState, countS: State<Int>, idAtS: State<(Int) -> Long>, padS: State<Int>, selectingS: State<Boolean>, selectedS: State<Set<Long>>,
    onStartS: State<(Int) -> Unit>, onRangeS: State<(Int, Int, Boolean) -> Unit>,
): Modifier = pointerInput(Unit) {
    // every value is read through State at the moment it is needed (this block lives as long as the grid does)
    fun count() = countS.value
    fun idAt(i: Int) = idAtS.value(i)
    fun pad() = padS.value
    fun selecting() = selectingS.value
    fun selected() = selectedS.value
    fun onStartSelect(i: Int) = onStartS.value(i)
    fun onRange(a: Int, b: Int, select: Boolean) = onRangeS.value(a, b, select)
    val edge = 90.dp.toPx()
    val longPress = viewConfiguration.longPressTimeoutMillis
    val slop = viewConfiguration.touchSlop

    fun cellAt(p: Offset): Int? {
        // item offsets are measured from the start of the content, after the top padding (the header), so the padding is added back
        val top = state.layoutInfo.beforeContentPadding
        val hit = state.layoutInfo.visibleItemsInfo.firstOrNull {
            p.x >= it.offset.x && p.x < it.offset.x + it.size.width && p.y >= it.offset.y + top && p.y < it.offset.y + top + it.size.height
        } ?: return null
        return (hit.index - pad()).takeIf { it in 0 until count() }
    }

    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val startCell = cellAt(down.position) ?: return@awaitEachGesture
        val t0 = System.currentTimeMillis()
        var mode = 0            // 0 undecided, 1 selecting by dragging, 2 left to the grid (scroll, tap, pinch)
        var total = Offset.Zero
        var target = true
        var last = startCell
        var autoDy = 0f
        val scrollJob = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main.immediate).launch {
            while (true) { if (autoDy != 0f) state.scrollBy(autoDy); kotlinx.coroutines.delay(16) }
        }
        try {
            while (true) {
                val event = if (mode == 0 && !selecting()) {
                    val remaining = longPress - (System.currentTimeMillis() - t0)
                    if (remaining <= 0) null else withTimeoutOrNull(remaining) { awaitPointerEvent(PointerEventPass.Initial) }
                } else awaitPointerEvent(PointerEventPass.Initial)
                if (event == null) {
                    // held still long enough: select mode starts with this tile
                    if (mode == 0 && total.getDistance() < slop) { mode = 1; target = true; onStartSelect(startCell); last = startCell }
                    continue
                }
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (event.changes.size > 1 && mode != 1) mode = 2
                if (change.changedToUpIgnoreConsumed()) {
                    // the release that ends a drag-select is ours: without this the tile's own click fires and opens it or toggles it back off
                    if (mode == 1) change.consume()
                    break
                }
                if (mode == 0) {
                    total += change.positionChange()
                    if (total.getDistance() > slop) {
                        if (selecting() && kotlin.math.abs(total.x) * 1.4f > kotlin.math.abs(total.y)) {
                            mode = 1
                            target = idAt(startCell) !in selected()      // the first tile decides: select or deselect
                            onRange(startCell, startCell, target)
                            last = startCell
                        } else mode = 2
                    }
                }
                if (mode == 1) {
                    change.consume()
                    val idx = cellAt(change.position)
                    if (idx != null && idx != last) { onRange(last, idx, target); last = idx }
                    val y = change.position.y
                    autoDy = when {
                        y < edge -> -((edge - y) / edge) * 40f
                        y > size.height - edge -> ((y - (size.height - edge)) / edge) * 40f
                        else -> 0f
                    }
                }
            }
        } finally {
            scrollJob.cancel()
        }
    }
}
