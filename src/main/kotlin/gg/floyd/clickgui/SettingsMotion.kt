package gg.floyd.clickgui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Desktop wheel events at a boundary can be skipped by the scrollable itself.
 * Observe before dispatch, without consuming the event or changing the list position. */
@Composable
internal fun Modifier.elasticEdge(list: ScrollableState): Modifier {
    val limit = with(LocalDensity.current) { 18.dp.toPx() }
    val shift = remember(list) { Animatable(0f) }
    val scope = rememberCoroutineScope()
    return clipToBounds().pointerInput(list, limit) {
        var rebound: Job? = null
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type != PointerEventType.Scroll) continue
                val dy = event.changes.firstOrNull()?.scrollDelta?.y ?: continue
                if (!list.canScrollBackward && !list.canScrollForward) continue
                if ((dy < 0 && !list.canScrollBackward) || (dy > 0 && !list.canScrollForward)) {
                    rebound?.cancel()
                    rebound = scope.launch {
                        val pull = (shift.value - dy * limit * .35f).coerceIn(-limit, limit)
                        shift.snapTo(pull)
                        shift.animateTo(0f, spring(dampingRatio = .86f, stiffness = 420f))
                    }
                }
            }
        }
    }.offset { IntOffset(0, shift.value.roundToInt()) }
}
