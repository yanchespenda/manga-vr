package app.mangavr.platform

import android.os.SystemClock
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

/** How much of the speed of a drag comes from its latest part, and how long that part may be ago. */
private const val LATEST_SHARE = 0.4f
private const val REST_MILLIS = 80L

/** A spot on the page, as fractions from its top left corner. Also a distance or a speed in those units. */
internal data class Spot(val x: Float, val y: Float)

/** Turns a trigger or a pinch on the page into taps and drags. [spotOf] converts from a point in the room. */
internal class PagePointer(
    private val spotOf: (Vector3) -> Spot,
    private val onPoint: (Spot?) -> Unit,
    private val onTap: (Spot) -> Unit,
    private val onDrag: (x: Float, y: Float) -> Unit,
    private val onRelease: (speed: Spot) -> Unit,
) : InputListener {
    private var source: Entity? = null
    private var start = Spot(0f, 0f)
    private var last = start
    private var isDrag = false
    private var speed = Spot(0f, 0f)
    private var lastMillis = 0L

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
            PointerEventType.Cancel.id -> if (source == sourceOfInput) cancel()
            PointerEventType.Unhover.id -> onPoint(null)
        }
    }

    /** Forgets a press, because it turned out to be part of something else. */
    fun cancel() {
        if (source != null && isDrag) onRelease(Spot(0f, 0f))
        source = null
    }

    private fun press(by: Entity, spot: Spot) {
        source = by
        start = spot
        last = spot
        isDrag = false
        speed = Spot(0f, 0f)
        lastMillis = SystemClock.uptimeMillis()
    }

    private fun move(spot: Spot) {
        if (!isDrag && hypot(spot.x - start.x, spot.y - start.y) < TAP_TOLERANCE) return
        isDrag = true
        val x = spot.x - last.x
        val y = spot.y - last.y
        val now = SystemClock.uptimeMillis()
        val seconds = (now - lastMillis).coerceAtLeast(1) / 1000f
        speed = Spot(
            speed.x + (x / seconds - speed.x) * LATEST_SHARE,
            speed.y + (y / seconds - speed.y) * LATEST_SHARE,
        )
        last = spot
        lastMillis = now
        onDrag(x, y)
    }

    private fun release() {
        source = null
        val isResting = SystemClock.uptimeMillis() - lastMillis > REST_MILLIS
        if (isDrag) onRelease(if (isResting) Spot(0f, 0f) else speed) else onTap(start)
    }
}
