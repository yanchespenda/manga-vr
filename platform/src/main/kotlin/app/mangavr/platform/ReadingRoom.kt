package app.mangavr.platform

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.os.SystemClock
import android.view.animation.DecelerateInterpolator
import android.window.OnBackInvokedDispatcher
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import app.mangavr.core.Background
import app.mangavr.core.Glide
import app.mangavr.core.ReaderModel
import app.mangavr.core.ReaderState
import app.mangavr.core.ReadingDirection
import app.mangavr.core.RoomSettings
import app.mangavr.core.Side
import app.mangavr.core.StickZoom
import app.mangavr.core.StripPosition
import app.mangavr.core.Zoom
import app.mangavr.core.approach
import com.meta.spatial.compose.ComposeFeature
import com.meta.spatial.compose.ComposeViewPanelRegistration
import com.meta.spatial.core.Entity
import com.meta.spatial.core.Pose
import com.meta.spatial.core.Quaternion
import com.meta.spatial.core.Query
import com.meta.spatial.core.SpatialFeature
import com.meta.spatial.core.SystemBase
import com.meta.spatial.core.Vector3
import com.meta.spatial.core.Vector4
import com.meta.spatial.runtime.ButtonBits
import com.meta.spatial.runtime.PanelSceneObject
import com.meta.spatial.toolkit.AppSystemActivity
import com.meta.spatial.toolkit.Controller
import com.meta.spatial.toolkit.DpPerMeterDisplayOptions
import com.meta.spatial.toolkit.MediaPanelRenderOptions
import com.meta.spatial.toolkit.MediaPanelSettings
import com.meta.spatial.toolkit.Panel
import com.meta.spatial.toolkit.PanelRegistration
import com.meta.spatial.toolkit.PanelStyleOptions
import com.meta.spatial.toolkit.PixelDisplayOptions
import com.meta.spatial.toolkit.QuadShapeOptions
import com.meta.spatial.toolkit.Scale
import com.meta.spatial.toolkit.Transform
import com.meta.spatial.toolkit.UIPanelSettings
import com.meta.spatial.toolkit.VideoSurfacePanelRegistration
import com.meta.spatial.toolkit.Visible
import com.meta.spatial.vr.LocomotionSystem
import com.meta.spatial.vr.VRFeature
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sign

private const val CONTROLS_WIDTH_METERS = 1.1f
private const val CONTROLS_HEIGHT_METERS = 0.45f
private const val DP_PER_METER = 833f

/** Where the top edge of the controls is. The settings make them longer towards the reader. */
private val CONTROLS_TOP = Pose(Vector3(0f, -0.48f, 0.88f), Quaternion(35f, 0f, 0f))
private val CONTROLS_POSE = CONTROLS_TOP * Pose(Vector3(0f, -CONTROLS_HEIGHT_METERS / 2, 0f))

private const val NOT_TRACKED = 1e-4f

/** In page widths, and page widths per second. Letting go after either of them turns the page. */
private const val SWIPE_DISTANCE = 0.2f
private const val SWIPE_SPEED = 0.8f

/** How far a page gives way where there is nothing to turn to. */
private const val END_RESISTANCE = 0.25f

private const val TURN_MILLIS = 260L
private const val FADE_MILLIS = 200L

/** How fast the page follows a change of its size or place, per second. */
private const val FOLLOW_RATE = 10f
private const val CLOSE_ENOUGH = 0.001f
private const val ZOOM_STEP = 1.25f
private const val ZOOM_PER_SECOND = 2.5f
private const val SMALLEST_SPAN = 0.02f

/** How much two hands have to move apart or together before that zooms, so that pressing with both does not. */
private const val SPAN_TOLERANCE = 0.12f

/** In page widths: most of the view at once, and a comfortable speed for reading along. */
private const val STRIP_STEP = STRIP_VIEW_HEIGHT * 0.8f
private const val STRIP_PER_SECOND = 1.2f

/** Spreads kept decoded around the visible one, the most urgent first. */
private val NEARBY = listOf(0, 1, 2, -1)

private const val FAILED_WIDTH = 1000
private const val FAILED_HEIGHT = 1400
private const val FAILED_TEXT_SIZE = 32f

private const val PREVIOUS_SIDE_END = 1 / 3f
private const val NEXT_SIDE_START = 2 / 3f

/**
 * The immersive reading room: the page as a sharp compositor layer, with a panel of controls below it. What is being
 * read lives in a [ReaderModel], outside this activity, so moving between window and room never loads the chapter again.
 */
abstract class ReadingRoom : AppSystemActivity() {
    /** The open chapter, or null when the room is opened without one. */
    protected abstract val readers: Flow<ReaderModel?>
    protected abstract val room: MutableStateFlow<RoomSettings>

    @Composable
    protected abstract fun Controls()

    /** Opens the window again and finishes this activity. Called once, after the panels are gone. */
    protected abstract fun openWindow()

    private val scope = MainScope()
    private val frame = MutableStateFlow<Frame?>(null)
    private val zoom = MutableStateFlow(Zoom())

    private var reader: ReaderModel? = null
    private var strip: StripScroller? = null
    private var pointer: PagePointer? = null

    /** What lies on a side of the visible pages, or null when nothing does or it is not loaded yet. */
    private var picturesBeside: (Side) -> Picture? = { null }

    /** The side the next picture slides in from. */
    private var arrivesFrom: Side? = null
    private val scrolling = Glide()
    private val zooming = Glide()
    private var slide: Animator? = null
    private var zoomChange: Animator? = null
    private var controlsFade: Animator? = null
    private var controlsPanel: PanelSceneObject? = null
    private var controlsAlpha = 1f
    private var needsPlacing = true
    private var isLeaving = false
    private var board: PageBoard? = null
    private var controls: Entity? = null
    private var showsControls = true
    private var pointedAt: Spot? = null

    override fun registerFeatures(): List<SpatialFeature> = listOf(VRFeature(this), ComposeFeature())

    override fun registerPanels(): List<PanelRegistration> = listOf(
        ComposeViewPanelRegistration(
            R.id.controls_panel,
            composeViewCreator = { _, context ->
                ComposeView(context).apply { setContent { Controls() } }
            },
            settingsCreator = {
                UIPanelSettings(
                    shape = QuadShapeOptions(CONTROLS_WIDTH_METERS, CONTROLS_HEIGHT_METERS),
                    display = DpPerMeterDisplayOptions(DP_PER_METER),
                    style = PanelStyleOptions(themeResourceId = R.style.Panel),
                )
            },
            panelSetupWithComposeView = { _, panel, _ -> controlsPanel = panel },
        ),
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // An immersive activity has no OnBackPressedDispatcher.
        onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, ::leave)
    }

    override fun onSceneReady() {
        super.onSceneReady()
        systemManager.findSystem<LocomotionSystem>().enableLocomotion(false)
        controls = Entity.create(Panel(R.id.controls_panel), Transform(), Visible(false))
        systemManager.registerSystem(PlacementSystem())
        systemManager.registerSystem(ControllerSystem())

        scope.launch {
            readers.collectLatest { opened ->
                reader = opened
                if (opened == null) leave() else showPages(opened)
            }
        }
        scope.launch {
            room.map { it.background }
                .distinctUntilChanged()
                .collect { scene.enablePassthrough(it == Background.Passthrough) }
        }
        scope.launch(Dispatchers.Default) {
            combine(frame.filterNotNull(), zoom, ::Pair)
                .conflate()
                .collect { (frame, zoom) -> frame.board.draw(frame, zoom) }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onRecenter(isUserInitiated: Boolean) {
        super.onRecenter(isUserInitiated)
        needsPlacing = true
    }

    protected fun leave() {
        if (isLeaving) return
        isLeaving = true
        scope.cancel()
        listOf(slide, zoomChange, controlsFade).forEach { it?.cancel() }
        // Finishing with panels still in the scene can crash, or keep the window from opening.
        board?.destroy()
        board = null
        controls?.destroy()
        openWindow()
    }

    /** Zooms in for positive [steps], towards the middle of what is in view. */
    protected fun zoomBy(steps: Int) {
        val start = zoom.value
        zoomChange?.cancel()
        zoomChange = animate(0f, 1f, FADE_MILLIS, { zoom.value = start.by(ZOOM_STEP.pow(steps * it), 0.5f, 0.5f) })
    }

    /**
     * Puts the room in front of the reader, and moves the page smoothly to the size and place they choose. The head pose
     * stays at zero until tracking starts.
     */
    private inner class PlacementSystem : SystemBase() {
        private var origin: Pose? = null
        private var height = 0f
        private var distance = 0f
        private var tilt = 0f
        private var placed: PageBoard? = null
        private var lastMillis = SystemClock.uptimeMillis()

        override fun execute() {
            if (isLeaving) return
            val now = SystemClock.uptimeMillis()
            val part = approach(FOLLOW_RATE, (now - lastMillis) / 1000f)
            lastMillis = now
            val hasNewOrigin = needsPlacing && findOrigin()
            val origin = origin ?: return
            if (hasNewOrigin) controls?.setComponents(listOf(Transform(origin * CONTROLS_POSE), Visible(showsControls)))

            val target = room.value
            val isFirst = height == 0f
            fun follow(from: Float, to: Float) = if (isFirst || abs(to - from) < CLOSE_ENOUGH) to else from + (to - from) * part
            val newHeight = follow(height, target.heightCm / 100f)
            val newDistance = follow(distance, target.distanceCm / 100f)
            val newTilt = follow(tilt, target.tiltDegrees.toFloat())
            val board = board ?: return
            val hasMoved = newHeight != height || newDistance != distance || newTilt != tilt
            if (!hasMoved && !hasNewOrigin && board === placed) return

            height = newHeight
            distance = newDistance
            tilt = newTilt
            placed = board
            // A panel shows its back to where it looks, so one that looks the same way as the reader faces them.
            val pose = origin * Pose(Vector3(0f, 0f, distance), Quaternion(-tilt, 0f, 0f))
            board.entity.setComponents(listOf(Transform(pose), Scale(Vector3(height)), Visible(true)))
        }

        private fun findOrigin(): Boolean {
            val head = scene.getViewerPose()
            if (head.isApproximatelyEqual(Pose(), NOT_TRACKED, NOT_TRACKED)) return false
            needsPlacing = false
            origin = head.removePitchAndRoll()

            return true
        }
    }

    private fun showControls(isVisible: Boolean) {
        if (isVisible == showsControls) return
        showsControls = isVisible
        if (isVisible) controls?.setComponent(Visible(true))
        controlsFade?.cancel()
        controlsFade = animate(
            from = controlsAlpha,
            to = if (isVisible) 1f else 0f,
            millis = FADE_MILLIS,
            step = {
                controlsAlpha = it
                controlsPanel?.layer?.setColorScaleBias(Vector4(it), Vector4(0f))
            },
            onEnd = { if (!isVisible) controls?.setComponent(Visible(false)) },
        )
    }

    /** [onEnd] is left out when the animation is cancelled. */
    private fun animate(from: Float, to: Float, millis: Long, step: (Float) -> Unit, onEnd: () -> Unit = {}): Animator =
        ValueAnimator.ofFloat(from, to).apply {
            duration = millis
            interpolator = DecelerateInterpolator()
            addUpdateListener { step(it.animatedValue as Float) }
            addListener(
                object : AnimatorListenerAdapter() {
                    private var isCancelled = false

                    override fun onAnimationCancel(animation: Animator) {
                        isCancelled = true
                    }

                    override fun onAnimationEnd(animation: Animator) {
                        if (!isCancelled) onEnd()
                    }
                },
            )
            start()
        }

    private suspend fun showPages(reader: ReaderModel) = coroutineScope {
        val bitmaps = PageBitmaps(reader.server, this)
        reader.state.distinctUntilChangedBy { it.whatIsShown() }.collectLatest { state ->
            strip = null
            if (state.visible.isEmpty()) return@collectLatest
            if (state.isWebtoon) {
                showStrip(reader, state, bitmaps)
                return@collectLatest
            }

            val nearby = NEARBY.flatMap { state.spreads.getOrElse(state.position + it) { emptyList() } }
            bitmaps.keep(nearby.map { state.pages[it] })

            val pages = state.fromLeft(state.visible).map { page ->
                val bitmap = bitmaps.get(state.pages[page]) ?: failedPage(page)
                reader.measured(page, bitmap.width, bitmap.height)
                bitmap
            }
            picturesBeside = { side ->
                val position = state.position + if (state.isForward(side)) 1 else -1
                val beside = state.spreads.getOrNull(position)?.let(state::fromLeft).orEmpty()
                val ready = beside.mapNotNull { bitmaps.ready(state.pages[it]) }
                if (ready.isNotEmpty() && ready.size == beside.size) Spread(ready) else null
            }
            zoomChange?.cancel()
            zoom.value = Zoom()
            show(Spread(pages))
        }
    }

    /** Runs until the reader leaves the strip. */
    private suspend fun showStrip(reader: ReaderModel, state: ReaderState, bitmaps: PageBitmaps): Nothing = coroutineScope {
        zoom.value = Zoom()
        arrivesFrom = null
        scrolling.stop()
        strip = StripScroller(
            pages = state.pages,
            start = StripPosition(state.page, reader.pageOffset),
            bitmaps = bitmaps,
            scope = this,
            failedPage = ::failedPage,
            onShow = ::show,
            onScroll = reader::scrolledTo,
            onEnd = { showControls(true) },
        )
        awaitCancellation()
    }

    private fun show(picture: Picture) {
        val current = board
        val side = arrivesFrom
        arrivesFrom = null
        slide?.cancel()
        if (current != null && current.fits(picture)) {
            val before = frame.value
            if (side == null || before == null) {
                frame.value = Frame(current, picture)
            } else {
                // Goes on from where the hand let go of the last page.
                val start = (before.offset + if (side == Side.Left) -1 else 1).coerceIn(-1f, 1f)
                slideHome(Frame(current, picture, start, neighbour = before.picture))
            }
            return
        }

        val next = PageBoard(picture.width, picture.height, picture.aspect)
        registerPanel(pagePanel(next, picture, replaces = current))
        next.entity = Entity.create(Panel(R.id.page_panel), Transform(), Scale(Vector3(1f)), Visible(false))
        board = next
        frame.value = Frame(next, picture)
    }

    private fun slideHome(from: Frame) {
        slide?.cancel()
        slide = animate(
            from = from.offset,
            to = 0f,
            millis = TURN_MILLIS,
            step = { frame.value = from.copy(offset = it) },
            onEnd = { frame.value = Frame(from.board, from.picture) },
        )
    }

    /** Moves the page along with the hand, and lets what is next to it come into view. */
    private fun dragPage(x: Float) {
        val current = frame.value ?: return
        slide?.cancel()
        val offset = (current.offset + x).coerceIn(-1f, 1f)
        val beside = picturesBeside(sideOf(offset))
        frame.value = current.copy(
            offset = if (beside == null) (current.offset + x * END_RESISTANCE).coerceIn(-1f, 1f) else offset,
            neighbour = beside,
        )
    }

    private fun releasePage(speed: Float) {
        val current = frame.value ?: return
        if (current.offset == 0f) return
        val isFar = abs(current.offset) > SWIPE_DISTANCE
        val isFast = abs(speed) > SWIPE_SPEED && sign(speed) == sign(current.offset)
        val hasTurned = (isFar || isFast) && turn(sideOf(current.offset))
        if (!hasTurned) slideHome(current)
    }

    /** Dragging the page to the right brings in what lies on the left. */
    private fun sideOf(offset: Float) = if (offset > 0) Side.Left else Side.Right

    /** The old page stays up until the new one is drawn, so nothing flashes in between. */
    private fun pagePanel(board: PageBoard, picture: Picture, replaces: PageBoard?) = VideoSurfacePanelRegistration(
        R.id.page_panel,
        surfaceConsumer = { _, surface ->
            board.attach(surface)
            // The reader may have turned on to a page of the same size while this panel was being made.
            val newest = frame.value?.takeIf { it.board === board }
            board.draw(newest ?: Frame(board, picture), zoom.value)
            replaces?.destroy()
        },
        settingsCreator = {
            MediaPanelSettings(
                // One meter high; the Scale component makes it the height the reader chose.
                shape = QuadShapeOptions(width = board.aspect, height = 1f),
                display = PixelDisplayOptions(board.width, board.height),
                // Below the controls, wherever they overlap.
                rendering = MediaPanelRenderOptions(zIndex = -1),
            )
        },
        panelSetup = { panel, _ -> panel.addInputListener(pointerFor(board).also { pointer = it }) },
    )

    private fun pointerFor(board: PageBoard) = PagePointer(
        spotOf = { point -> board.spotAt(point) },
        onPoint = { pointedAt = it },
        onTap = { spot ->
            when {
                spot.x < PREVIOUS_SIDE_END -> turn(Side.Left)
                spot.x > NEXT_SIDE_START -> turn(Side.Right)
                else -> showControls(!showsControls)
            }
        },
        onDrag = { x, y ->
            val strip = strip
            when {
                strip != null -> {
                    scrolling.stop()
                    strip.scroll(-y * STRIP_VIEW_HEIGHT)
                }

                zoom.value.scale > 1f -> zoom.update { it.drag(x, y) }
                else -> dragPage(x)
            }
        },
        onRelease = { speed ->
            if (strip != null) scrolling.fling(-speed.y * STRIP_VIEW_HEIGHT) else releasePage(speed.x)
        },
    )

    private fun PageBoard.spotAt(point: Vector3): Spot {
        val height = entity.getComponent<Scale>().scale.y
        val local = entity.getComponent<Transform>().transform.inverse() * point

        return Spot(
            x = (local.x / (height * aspect) + 0.5f).coerceIn(0f, 1f),
            y = (0.5f - local.y / height).coerceIn(0f, 1f),
        )
    }

    /** Turning past either end brings the controls up, so it does not look as if the input was lost. */
    private fun turn(side: Side): Boolean {
        val reader = reader ?: return false
        val strip = strip
        val isForward = reader.state.value.isForward(side)
        val hasTurned = when {
            strip == null -> {
                arrivesFrom = side
                reader.turnTowards(side)
            }

            strip.canScroll(isDown = isForward) -> {
                scrolling.travel(if (isForward) STRIP_STEP else -STRIP_STEP)
                true
            }

            else -> isForward && reader.next()
        }
        if (!hasTurned) {
            arrivesFrom = null
            showControls(true)
        }

        return hasTurned
    }

    /**
     * Left and right on the thumbstick turn the page once per push. Up and down zoom, or scroll a webtoon, for as long
     * as the stick is held. Pinching or pulling both triggers and moving the hands apart zooms too.
     */
    private inner class ControllerSystem : SystemBase() {
        private val stickZoom = StickZoom()
        private var lastSpan: Float? = null
        private var isSpreading = false
        private var lastMillis = SystemClock.uptimeMillis()

        override fun execute() {
            val now = SystemClock.uptimeMillis()
            val seconds = (now - lastMillis).coerceAtMost(100) / 1000f
            lastMillis = now
            if (isLeaving) return

            val controllers = Query.where { has(Controller.id) }
                .eval()
                .filter { it.isLocal() && it.getComponent<Controller>().isActive }
                .toList()
            zoomWithBothHands(controllers)
            var down = 0f
            var isSideways = false
            controllers.map { it.getComponent<Controller>() }.forEach { controller ->
                val held = controller.buttonState
                val pushed = held and controller.changedButtons
                if (pushed and LEFT != 0) turn(Side.Left)
                if (pushed and RIGHT != 0) turn(Side.Right)
                if (held and (LEFT or RIGHT) != 0) isSideways = true
                if (held and UP != 0) down = -1f
                if (held and DOWN != 0) down = 1f
            }
            push(down, isSideways, seconds)
        }

        private fun push(down: Float, isSideways: Boolean, seconds: Float) {
            val strip = strip
            if (strip != null) {
                val distance = scrolling.step(seconds, down * STRIP_PER_SECOND)
                if (distance != 0f && !strip.scroll(distance)) scrolling.stop()
            } else {
                val power = zooming.step(seconds, stickZoom.step(isSideways, -down, seconds))
                if (power != 0f) zoom(ZOOM_PER_SECOND.pow(power))
            }
        }

        private fun zoomWithBothHands(controllers: List<Entity>) {
            val hands = controllers
                .filter { it.getComponent<Controller>().buttonState and GRIP != 0 }
                .mapNotNull { it.tryGetComponent<Transform>()?.transform?.t }
            if (hands.size != 2 || strip != null) {
                lastSpan = null
                isSpreading = false
                return
            }

            // The first hand pressed on the page before the second one joined.
            pointer?.cancel()
            val span = (hands[0] - hands[1]).length().coerceAtLeast(SMALLEST_SPAN)
            val last = lastSpan
            when {
                last == null -> lastSpan = span
                isSpreading -> {
                    zoom(span / last)
                    lastSpan = span
                }

                abs(span / last - 1) > SPAN_TOLERANCE -> {
                    isSpreading = true
                    lastSpan = span
                }
            }
        }

        private fun zoom(factor: Float) {
            val spot = pointedAt ?: Spot(0.5f, 0.5f)
            zoom.update { it.by(factor, spot.x, spot.y) }
        }
    }

    private fun failedPage(page: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(FAILED_WIDTH, FAILED_HEIGHT, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            textSize = FAILED_TEXT_SIZE
        }
        Canvas(bitmap).apply {
            drawColor(Color.DKGRAY)
            drawText(getString(R.string.page_failed, page + 1), FAILED_WIDTH / 2f, FAILED_HEIGHT / 2f, paint)
        }

        return bitmap
    }
}

private val LEFT = ButtonBits.ButtonThumbLL or ButtonBits.ButtonThumbRL
private val RIGHT = ButtonBits.ButtonThumbLR or ButtonBits.ButtonThumbRR
private val UP = ButtonBits.ButtonThumbLU or ButtonBits.ButtonThumbRU
private val DOWN = ButtonBits.ButtonThumbLD or ButtonBits.ButtonThumbRD

/** A trigger, or the pinch of a hand, which arrives as button X or A. */
private val GRIP =
    ButtonBits.ButtonTriggerL or ButtonBits.ButtonTriggerR or ButtonBits.ButtonX or ButtonBits.ButtonA

/** Scrolling a webtoon does not show anything else, only another part of it. */
private fun ReaderState.whatIsShown(): List<Any> =
    if (isWebtoon) listOf(settings.layout, pages, jumps) else listOf(settings, visible, pages)

private fun ReaderState.fromLeft(spread: List<Int>): List<Int> = when (settings.direction) {
    ReadingDirection.RightToLeft -> spread.reversed()
    ReadingDirection.LeftToRight -> spread
}
