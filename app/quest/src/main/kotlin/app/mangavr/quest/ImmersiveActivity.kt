package app.mangavr.quest

import android.app.PendingIntent
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import app.mangavr.core.Screen
import app.mangavr.platform.ReadingRoom
import app.mangavr.ui.RoomControls
import kotlinx.coroutines.flow.map

class ImmersiveActivity : ReadingRoom() {
    private val model get() = (application as MangaVrApplication).model
    override val readers get() = model.screen.map { (it as? Screen.Reader)?.model }
    override val room get() = model.room

    @Composable
    override fun Controls() {
        val screen by model.screen.collectAsState()
        val reader = (screen as? Screen.Reader)?.model ?: return
        val room by room.collectAsState()
        RoomControls(
            model = reader,
            room = room,
            onRoom = { this.room.value = it },
            onZoom = ::zoomBy,
            onLeave = ::leave,
            // The room closes by itself once no chapter is open.
            onManga = model::back,
        )
    }

    /** Horizon OS opens a window from an immersive app through Home. */
    override fun openWindow() {
        val window = Intent(this, PanelActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pending = PendingIntent.getActivity(
            this,
            0,
            window,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        startActivity(
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra("extra_launch_in_home_pending_intent", pending),
        )
        finish()
    }
}
