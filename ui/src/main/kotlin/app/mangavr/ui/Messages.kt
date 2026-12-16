package app.mangavr.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.mangavr.core.ServerException

/** Smallest height of anything that can be pressed: pointing from a distance is less exact than touch. */
internal val TargetHeight = 56.dp

@Composable
internal fun MainButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(onClick, modifier.heightIn(min = TargetHeight), enabled) {
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
internal fun SideButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    OutlinedButton(onClick, modifier.heightIn(min = TargetHeight), enabled) {
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
internal fun Loading() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
internal fun Message(text: String, buttons: @Composable RowScope.() -> Unit = {}) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 640.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), content = buttons)
    }
}

/** The connect dialog behind "Change server" both searches again and takes another address. */
@Composable
internal fun ErrorMessage(error: ServerException, onRetry: () -> Unit, onChangeServer: () -> Unit) {
    Message(error.describe()) {
        MainButton(stringResource(R.string.try_again), onRetry)
        SideButton(stringResource(R.string.change_server), onChangeServer)
    }
}

@Composable
internal fun ServerException.describe(): String = when (this) {
    is ServerException.Unreachable -> stringResource(R.string.error_unreachable)
    is ServerException.LoginRequired -> stringResource(R.string.error_login_required)
    is ServerException.Failed -> stringResource(R.string.error_failed, message.orEmpty())
}
