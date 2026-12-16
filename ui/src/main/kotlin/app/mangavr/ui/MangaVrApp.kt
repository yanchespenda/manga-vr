package app.mangavr.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import app.mangavr.core.AppModel
import app.mangavr.core.Screen
import app.mangavr.core.Tab
import coil3.compose.setSingletonImageLoaderFactory

/** Everything inside the window, which is transparent itself: the menu and the content float next to each other. */
@Composable
fun MangaVrApp(model: AppModel, onImmersive: () -> Unit) {
    setSingletonImageLoaderFactory(::serverImageLoader)
    val screen by model.screen.collectAsState()
    val savedPositions = rememberSaveableStateHolder()
    val tab = screen.tab

    MangaTheme {
        Row(Modifier.fillMaxSize()) {
            if (tab != null) SideMenu(tab, model::openTab)
            AnimatedContent(
                targetState = screen,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .then(if (tab != null) Modifier.glass(Corners.Window) else Modifier)
                    .clip(Corners.Window),
                transitionSpec = {
                    val arrival = fadeIn(tween(Motion.ARRIVE)) + scaleIn(tween(Motion.ARRIVE), initialScale = 0.97f)
                    arrival togetherWith fadeOut(tween(Motion.LEAVE)) + scaleOut(tween(Motion.LEAVE), targetScale = 1.02f)
                },
            ) { Content(model, it, savedPositions, onImmersive) }
        }
    }
}

@Composable
private fun Content(
    model: AppModel,
    screen: Screen,
    savedPositions: SaveableStateHolder,
    onImmersive: () -> Unit,
) {
    /** Keeps the scroll position of [owner] while something opened from it is on screen. */
    @Composable
    fun Keeping(owner: Any, content: @Composable () -> Unit) =
        savedPositions.SaveableStateProvider(System.identityHashCode(owner), content)

    when (screen) {
        Screen.Starting -> Unit
        is Screen.Connect -> ConnectScreen(screen.model, onBack = model::back.takeIf { screen.canGoBack })
        is Screen.Library -> Keeping(screen.model) {
            LibraryScreen(screen.model, model::openManga, model::continueReading, model::changeServer)
        }

        is Screen.Updates -> Keeping(screen.model) {
            UpdatesScreen(screen.model, model::openEntry, model::changeServer)
        }

        is Screen.Sources -> Keeping(screen.model) {
            SourcesScreen(screen.model, model::openSource, model::changeServer)
        }

        is Screen.SourceManga -> Keeping(screen.model) {
            SourceScreen(screen.model, model::openManga, model::back, model::changeServer)
        }

        is Screen.History -> Keeping(screen.model) {
            HistoryScreen(screen.model, model::openEntry, model::changeServer)
        }

        is Screen.Settings -> {
            val room by model.room.collectAsState()
            SettingsScreen(screen.serverAddress, room, { model.room.value = it }, model::changeServer)
        }

        is Screen.Manga -> Keeping(screen.model) {
            MangaScreen(screen.model, model::openChapter, model::back, model::changeServer)
        }

        is Screen.Reader -> ReaderScreen(
            model = screen.model,
            onImmersive = onImmersive,
            onBack = model::back,
            onLibrary = { model.openTab(Tab.Library) },
            onChangeServer = model::changeServer,
        )
    }
}
