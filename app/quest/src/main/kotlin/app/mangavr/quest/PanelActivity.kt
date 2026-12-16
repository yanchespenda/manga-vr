package app.mangavr.quest

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import app.mangavr.core.Screen
import app.mangavr.ui.MangaVrApp

class PanelActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val model = (application as MangaVrApplication).model
        setContent {
            val screen by model.screen.collectAsState()
            val current = screen
            val canGoBack = when (current) {
                Screen.Starting, is Screen.Library -> false
                is Screen.Connect -> current.canGoBack
                is Screen.Manga, is Screen.Reader -> true
            }
            BackHandler(canGoBack) { model.back() }
            MangaVrApp(model, onImmersive = ::openImmersive)
        }
    }

    /** What is being read lives in the application, so the room picks up where the window stops. */
    private fun openImmersive() {
        startActivity(
            Intent(this, ImmersiveActivity::class.java)
                .setAction(Intent.ACTION_MAIN)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        finishAndRemoveTask()
    }
}
