package app.mangavr.platform

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.os.SystemClock
import android.window.OnBackInvokedDispatcher
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import app.mangavr.core.Background
import app.mangavr.core.ReaderModel
import app.mangavr.core.ReaderState
import app.mangavr.core.ReadingDirection
import app.mangavr.core.RoomSettings
import app.mangavr.core.Side
import app.mangavr.core.StripPosition
import app.mangavr.core.Zoom
import com.meta.spatial.compose.ComposeFeature
import com.meta.spatial.compose.ComposeViewPanelRegistration
import com.meta.spatial.core.Entity
import com.meta.spatial.core.Pose
import com.meta.spatial.core.Quaternion
import com.meta.spatial.core.Query
import com.meta.spatial.core.SpatialFeature
import com.meta.spatial.core.SystemBase
import com.meta.spatial.core.Vector3
import com.meta.spatial.runtime.ButtonBits
import com.meta.spatial.toolkit.AppSystemActivity
import com.meta.spatial.toolkit.Controller
import com.meta.spatial.toolkit.DpPerMeterDisplayOptions
import com.meta.spatial.toolkit.MediaPanelRenderOptions
import com.meta.spatial.toolkit.MediaPanelSettings
import com.meta.spatial.toolkit.Panel
import com.meta.spatial.toolkit.PanelRegistration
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
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.pow

private const val CONTROLS_WIDTH_METERS = 1.1f
private const val CONTROLS_HEIGHT_METERS = 0.3f
private const val DP_PER_METER = 833f
private val CONTROLS_POSE = Pose(Vector3(0f, -0.6f, 0.8f), Quaternion(35f, 0f, 0f))

private const val NOT_TRACKED = 1e-4f
private const val SWIPE_DISTANCE = 0.1f
private const val ZOOM_STEP = 1.25f
private const val ZOOM_PER_SECOND = 2.5f
private const val SMALLEST_SPAN = 0.02f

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
    private val origin = MutableStateFlow<Pose?>(null)
    private val shown = MutableStateFlow<Pair<PageBoard, Picture>?>(null)
    private val _zoom = MutableStateFlow(Zoom())
    protected val zoom: StateFlow<Zoom> = _zoom.asStateFlow()

    private var reader: ReaderModel? = null
    private var strip: StripScroller? = null
    private var pointer: PagePointer? = null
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
                )
            },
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
        scope.launch { combine(origin.filterNotNull(), room, shown, ::Triple).collect { place(it.first, it.second) } }
        scope.launch(Dispatchers.Default) {
            combine(shown.filterNotNull(), _zoom, ::Pair).collectLatest { (page, zoom) -> page.first.draw(page.second, zoom) }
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
        // Finishing with panels still in the scene can crash, or keep the window from opening.
        board?.destroy()
        board = null
        controls?.destroy()
        openWindow()
    }

    /** Zooms in for positive [steps], towards the middle of what is in view. */
    protected fun zoomBy(steps: Int) = _zoom.update { it.by(ZOOM_STEP.pow(steps), 0.5f, 0.5f) }

    /** Puts the room in front of the reader. The head pose stays at zero until tracking starts. */
    private inner class PlacementSystem : SystemBase() {
        override fun execute() {
            if (!needsPlacing) return
            val head = scene.getViewerPose()
            if (head.isApproximatelyEqual(Pose(), NOT_TRACKED, NOT_TRACKED)) return
            needsPlacing = false
            origin.value = head.removePitchAndRoll()
        }
    }

    private fun place(origin: Pose, room: RoomSettings) {
        scene.enablePassthrough(room.background == Background.Passthrough)
        controls?.setComponents(listOf(Transform(origin * CONTROLS_POSE), Visible(showsControls)))
        board?.entity?.setComponents(
            listOf(Transform(pagePose(origin, room)), Scale(Vector3(room.heightCm / 100f)), Visible(true)),
        )
    }

    /** A panel shows its back to where it looks, so one that looks the same way as the reader faces them. */
    private fun pagePose(origin: Pose, room: RoomSettings): Pose =
        origin * Pose(Vector3(0f, 0f, room.distanceCm / 100f), Quaternion(-room.tiltDegrees.toFloat(), 0f, 0f))

    private fun showControls(isVisible: Boolean) {
        showsControls = isVisible
        controls?.setComponent(Visible(isVisible))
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

            val pages = state.fromLeft().map { page ->
                val bitmap = bitmaps.get(state.pages[page]) ?: failedPage(page)
                reader.measured(page, bitmap.width, bitmap.height)
                bitmap
            }
            _zoom.value = Zoom()
            show(Spread(pages))
        }
    }

    /** Runs until the reader leaves the strip. */
    private suspend fun showStrip(reader: ReaderModel, state: ReaderState, bitmaps: PageBitmaps): Nothing = coroutineScope {
        _zoom.value = Zoom()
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
        if (current != null && current.width == picture.width && current.height == picture.height) {
            shown.value = current to picture
            return
        }

        val next = PageBoard(picture.width, picture.height, picture.aspect)
        registerPanel(pagePanel(next, picture, replaces = current))
        next.entity = Entity.create(Panel(R.id.page_panel), Transform(), Scale(Vector3(1f)), Visible(false))
        board = next
        shown.value = next to picture
    }

    /** The old page stays up until the new one is drawn, so nothing flashes in between. */
    private fun pagePanel(board: PageBoard, picture: Picture, replaces: PageBoard?) = VideoSurfacePanelRegistration(
        R.id.page_panel,
        surfaceConsumer = { _, surface ->
            board.attach(surface)
            // The reader may have turned on to a page of the same size while this panel was being made.
            val newest = shown.value?.takeIf { it.first === board }?.second
            board.draw(newest ?: picture, _zoom.value)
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
            if (strip != null) strip.scroll(-y * STRIP_VIEW_HEIGHT) else _zoom.update { it.drag(x, y) }
        },
        onSwipe = { x ->
            // Dragging the page to the right brings in what lies on the left. A zoomed page only moves.
            if (strip == null && _zoom.value.scale == 1f && abs(x) > SWIPE_DISTANCE) turn(if (x > 0) Side.Left else Side.Right)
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
    private fun turn(side: Side) {
        val reader = reader ?: return
        val strip = strip
        val hasTurned = when {
            strip == null -> reader.turnTowards(side)
            reader.state.value.isForward(side) -> strip.scroll(STRIP_STEP) || reader.next()
            else -> strip.scroll(-STRIP_STEP)
        }
        if (!hasTurned) showControls(true)
    }

    /**
     * Left and right on the thumbstick turn the page once per push. Up and down zoom, or scroll a webtoon, for as long
     * as the stick is held. Pinching or pulling both triggers and moving the hands apart zooms too.
     */
    private inner class ControllerSystem : SystemBase() {
        private var lastSpan: Float? = null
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
            controllers.map { it.getComponent<Controller>() }.forEach { controller ->
                val held = controller.buttonState
                val pushed = held and controller.changedButtons
                if (pushed and LEFT != 0) turn(Side.Left)
                if (pushed and RIGHT != 0) turn(Side.Right)
                if (held and UP != 0) push(-seconds)
                if (held and DOWN != 0) push(seconds)
            }
        }

        private fun push(down: Float) {
            val strip = strip
            if (strip != null) strip.scroll(down * STRIP_PER_SECOND) else zoom(ZOOM_PER_SECOND.pow(-down))
        }

        private fun zoomWithBothHands(controllers: List<Entity>) {
            val hands = controllers
                .filter { it.getComponent<Controller>().buttonState and GRIP != 0 }
                .mapNotNull { it.tryGetComponent<Transform>()?.transform?.t }
            if (hands.size != 2 || strip != null) {
                lastSpan = null
                return
            }

            // The first hand pressed on the page before the second one joined.
            pointer?.cancel()
            val span = (hands[0] - hands[1]).length().coerceAtLeast(SMALLEST_SPAN)
            lastSpan?.let { zoom(span / it) }
            lastSpan = span
        }

        private fun zoom(factor: Float) {
            val spot = pointedAt ?: Spot(0.5f, 0.5f)
            _zoom.update { it.by(factor, spot.x, spot.y) }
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
    if (isWebtoon) listOf(settings.layout, pages) else listOf(settings, visible, pages)

private fun ReaderState.fromLeft(): List<Int> = when (settings.direction) {
    ReadingDirection.RightToLeft -> visible.reversed()
    ReadingDirection.LeftToRight -> visible
}
