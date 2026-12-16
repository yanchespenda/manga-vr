package app.mangavr.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.mangavr.core.Background
import app.mangavr.core.RoomSettings

@Composable
internal fun SettingsScreen(
    serverAddress: String,
    room: RoomSettings,
    onRoom: (RoomSettings) -> Unit,
    onChangeServer: () -> Unit,
) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        ScreenHeader(stringResource(R.string.tab_settings))
        Column(
            modifier = Modifier
                .fadingTop()
                .verticalScroll(rememberScrollState())
                .widthIn(max = 720.dp)
                .padding(start = Space.Edge, top = Space.Medium, end = Space.Edge, bottom = Space.Edge),
            verticalArrangement = Arrangement.spacedBy(Space.Large),
        ) {
            Group(stringResource(R.string.settings_server)) {
                Column(Modifier.padding(Space.Medium), Arrangement.spacedBy(Space.Medium)) {
                    Text(serverAddress, style = MaterialTheme.typography.titleMedium)
                    SideButton(stringResource(R.string.change_server), onChangeServer)
                }
            }
            Group(stringResource(R.string.settings_room)) {
                BackgroundChoice(room, onRoom)
                Line()
                RoomSliders(room, onRoom)
            }
        }
    }
}

@Composable
internal fun BackgroundChoice(room: RoomSettings, onRoom: (RoomSettings) -> Unit) = Choice(
    label = stringResource(R.string.room_background),
    options = listOf(
        Background.Dark to stringResource(R.string.room_dark),
        Background.Passthrough to stringResource(R.string.room_passthrough),
    ),
    selected = room.background,
    onSelect = { onRoom(room.copy(background = it)) },
)

@Composable
internal fun RoomSliders(room: RoomSettings, onRoom: (RoomSettings) -> Unit) {
    Column(Modifier.padding(vertical = Space.Small)) {
        SettingSlider(stringResource(R.string.room_height), " cm", room.heightCm, RoomSettings.HEIGHTS_CM) {
            onRoom(room.copy(heightCm = it))
        }
        SettingSlider(stringResource(R.string.room_distance), " cm", room.distanceCm, RoomSettings.DISTANCES_CM) {
            onRoom(room.copy(distanceCm = it))
        }
        SettingSlider(stringResource(R.string.room_tilt), "°", room.tiltDegrees, RoomSettings.TILTS_DEGREES) {
            onRoom(room.copy(tiltDegrees = it))
        }
    }
}
