package app.pocketkoan.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInParent
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Hit-test data for a long-press drag selection inside a lazy list.
 *
 * Rows record their box relative to the list itself, and the gesture reports pointer
 * positions in the same space, so no window offset has to be tracked. A LazyColumn has
 * no "which item is under the finger" query, so this map is that query.
 */
class DragSelectionState {
    /** Row boxes in root (screen) coordinates. */
    internal val bounds = mutableStateMapOf<String, Rect>()

    /** List origin in root coordinates, derived from the first measured row. */
    internal val origin = androidx.compose.runtime.mutableStateOf(Offset.Zero)

    /** Key whose row contains [point] (list-local), or null between rows. */
    internal fun keyAt(point: Offset): String? {
        val absolute = point + origin.value
        return bounds.entries.firstOrNull { it.value.contains(absolute) }?.key
    }
}

@Composable
fun rememberDragSelectionState(): DragSelectionState = remember { DragSelectionState() }

/**
 * Long press starts a selection; every row the finger crosses afterwards is reported to
 * [onKeyEntered]. A plain swipe still scrolls and a tap still clicks, because the gesture
 * is only taken over after the long-press timeout, and only then are events consumed.
 */
fun Modifier.dragSelect(
    state: DragSelectionState,
    onKeyEntered: (String) -> Unit,
): Modifier = this.pointerInput(state) {
    awaitEachGesture {
        // The row's clickable consumes the down; this gesture still needs it.
        val down = awaitFirstDown(requireUnconsumed = false)
        var pointer = down.position
        val longPressed = withTimeoutOrNull(
            viewConfiguration.longPressTimeoutMillis,
        ) {
            var moved = false
            while (!moved) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id }
                    ?: return@withTimeoutOrNull false
                pointer = change.position
                if (!change.pressed) return@withTimeoutOrNull false
                moved = (change.position - down.position).getDistance() >
                    viewConfiguration.touchSlop
            }
            false
        } == null
        if (!longPressed) return@awaitEachGesture

        state.keyAt(pointer)?.let(onKeyEntered)
        while (true) {
            // Consuming in Initial keeps the row click and the list scroll out of it.
            val event = awaitPointerEvent(PointerEventPass.Initial)
            event.changes.forEach { it.consume() }
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) break
            pointer = change.position
            state.keyAt(pointer)?.let(onKeyEntered)
        }
    }
}

/**
 * Records this row's box so [Modifier.dragSelect] can hit-test it.
 *
 * Rows report their root box and their parent-relative position; the difference is the
 * list's own origin, which the gesture needs because pointer positions arrive in
 * list-local coordinates. Deriving it from a row avoids trusting the list node itself,
 * whose reported box is not the space of its pointer input inside a drawer sheet.
 */
fun Modifier.trackDragKey(state: DragSelectionState, key: String): Modifier =
    onGloballyPositioned { coords ->
        val rootRect = coords.boundsInRoot()
        state.bounds[key] = rootRect
        state.origin.value = rootRect.topLeft - coords.positionInParent()
    }
