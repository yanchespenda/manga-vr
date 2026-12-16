package app.mangavr.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.mangavr.core.ServerException

@Composable
internal fun Loading() {
    Box(Modifier.fillMaxSize().padding(Space.Edge), contentAlignment = Alignment.Center) { Spinner(40.dp) }
}

@Composable
internal fun Message(text: String, buttons: @Composable RowScope.() -> Unit = {}) {
    Column(
        modifier = Modifier.fillMaxSize().padding(Space.Edge),
        verticalArrangement = Arrangement.spacedBy(Space.Large, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 640.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Space.Medium), content = buttons)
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

/** An error next to content that is still there. */
@Composable
internal fun ErrorLine(error: ServerException, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Space.Medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(error.describe(), Modifier.weight(1f, fill = false), color = Palette.Danger)
        if (onRetry != null) SideButton(stringResource(R.string.try_again), onRetry)
    }
}

@Composable
internal fun ServerException.describe(): String = when (this) {
    is ServerException.Unreachable -> stringResource(R.string.error_unreachable)
    is ServerException.LoginRequired -> stringResource(R.string.error_login_required)
    is ServerException.Failed -> stringResource(R.string.error_failed, message.orEmpty())
}
