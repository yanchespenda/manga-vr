package app.mangavr.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import app.mangavr.core.AppModel
import app.mangavr.core.Screen
import coil3.compose.setSingletonImageLoaderFactory

/** Everything inside the window. */
@Composable
fun MangaVrApp(model: AppModel, onImmersive: () -> Unit) {
    setSingletonImageLoaderFactory(::serverImageLoader)
    val screen by model.screen.collectAsState()
    val savedPositions = rememberSaveableStateHolder()

    MaterialTheme(colorScheme = darkColorScheme()) {
        Surface(Modifier.fillMaxSize()) {
            when (val current = screen) {
                Screen.Starting -> Unit
                is Screen.Connect -> ConnectScreen(current.model, onBack = model::back.takeIf { current.canGoBack })

                // Keeps the scroll position while a manga or chapter is open.
                is Screen.Library -> savedPositions.SaveableStateProvider("library") {
                    LibraryScreen(
                        current.model,
                        onOpen = model::openManga,
                        onContinue = model::continueReading,
                        onChangeServer = model::changeServer,
                    )
                }

                is Screen.Manga -> savedPositions.SaveableStateProvider("manga ${current.model.summary.id}") {
                    MangaScreen(
                        current.model,
                        onRead = model::openChapter,
                        onBack = model::back,
                        onChangeServer = model::changeServer,
                    )
                }

                // Another chapter starts with fresh controls and scrolling.
                is Screen.Reader -> key(current.model) {
                    ReaderScreen(
                        current.model,
                        onImmersive = onImmersive,
                        onBack = model::back,
                        onChangeServer = model::changeServer,
                    )
                }
            }
        }
    }
}
