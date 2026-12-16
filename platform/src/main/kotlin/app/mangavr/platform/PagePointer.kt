package app.mangavr.platform

import com.meta.spatial.core.Entity
import com.meta.spatial.core.Vector2
import com.meta.spatial.core.Vector3
import com.meta.spatial.runtime.HitInfo
import com.meta.spatial.runtime.InputListener
import com.meta.spatial.runtime.PointerEventType
import com.meta.spatial.runtime.SceneObject
import com.meta.spatial.runtime.SemanticType
import kotlin.math.hypot

/** Further than this, as a fraction of the page, a press is a drag and not a tap. */
private const val TAP_TOLERANCE = 0.04f

/** A spot on the page, as fractions from its top left corner. */
internal data class Spot(val x: Float, val y: Float)

/** Turns a trigger or a pinch on the page into taps and drags. [spotOf] converts from a point in the room. */
internal class PagePointer(
    private val spotOf: (Vector3) -> Spot,
    private val onPoint: (Spot?) -> Unit,
    private val onTap: (Spot) -> Unit,
    private val onDrag: (x: Float, y: Float) -> Unit,
    private val onSwipe: (x: Float) -> Unit,
) : InputListener {
    private var source: Entity? = null
    private var start = Spot(0f, 0f)
    private var last = start
    private var isDrag = false

    override fun onPointerEvent(
        receiver: SceneObject,
        hitInfo: HitInfo,
        type: Int,
        sourceOfInput: Entity,
        scrollInfo: Vector2,
        semanticType: Int,
    ) {
        if (semanticType == SemanticType.Scroll.id || semanticType == SemanticType.Grab.id) return
        val spot = spotOf(hitInfo.point)
        when (type) {
            PointerEventType.Select.id -> if (source == null) press(sourceOfInput, spot)
            PointerEventType.Move.id -> {
                onPoint(spot)
                if (source == sourceOfInput) move(spot)
            }

            PointerEventType.Unselect.id -> if (source == sourceOfInput) release()
            PointerEventType.Cancel.id -> if (source == sourceOfInput) source = null
            PointerEventType.Unhover.id -> onPoint(null)
        }
    }

    /** Forgets a press, because it turned out to be part of something else. */
    fun cancel() {
        source = null
    }

    private fun press(by: Entity, spot: Spot) {
        source = by
        start = spot
        last = spot
        isDrag = false
    }

    private fun move(spot: Spot) {
        if (!isDrag && hypot(spot.x - start.x, spot.y - start.y) < TAP_TOLERANCE) return
        isDrag = true
        onDrag(spot.x - last.x, spot.y - last.y)
        last = spot
    }

    private fun release() {
        source = null
        if (isDrag) onSwipe(last.x - start.x) else onTap(start)
    }
}
