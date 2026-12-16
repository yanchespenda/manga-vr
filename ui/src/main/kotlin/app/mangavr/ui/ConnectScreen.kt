package app.mangavr.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.mangavr.core.ConnectModel
import app.mangavr.core.ConnectProblem
import app.mangavr.core.ConnectState
import app.mangavr.core.FoundServer
import app.mangavr.core.Login
import com.meta.spatial.uiset.theme.icons.SpatialIcons
import com.meta.spatial.uiset.theme.icons.regular.WifiOn

/** [onBack] is null when there is no library to return to. */
@Composable
internal fun ConnectScreen(model: ConnectModel, onBack: (() -> Unit)?) {
    val state by model.state.collectAsState()

    // The network is only searched while this is on screen.
    DisposableEffect(model) {
        model.search()
        onDispose(model::stopSearch)
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Pane {
            val loginFor = state.loginFor
            if (loginFor == null) ServerChoice(model, state, onBack) else LoginForm(model, state, loginFor)
        }
    }
}

@Composable
private fun ColumnScope.ServerChoice(model: ConnectModel, state: ConnectState, onBack: (() -> Unit)?) {
    var address by rememberSaveable { mutableStateOf(model.initialAddress) }
    val isChecking = state.checking != null
    val canConnect = address.isNotBlank() && !isChecking

    Header(stringResource(R.string.connect_title)) {
        if (onBack != null) SideButton(stringResource(R.string.back), onBack)
    }

    Header(stringResource(if (state.isSearching) R.string.connect_searching else R.string.connect_found), isSmall = true) {
        if (state.isSearching) Spinner()
        SideButton(stringResource(R.string.connect_search_again), model::search, enabled = !state.isSearching)
    }
    state.found.forEach { server ->
        FoundServerCard(server, enabled = !isChecking, onClick = { model.connect(server.address) })
    }
    if (state.found.isEmpty() && !state.isSearching) {
        Text(stringResource(R.string.connect_none_found), style = MaterialTheme.typography.bodyLarge)
    }

    Text(stringResource(R.string.connect_manual), style = MaterialTheme.typography.titleLarge)
    OutlinedTextField(
        value = address,
        onValueChange = { address = it },
        label = { Text(stringResource(R.string.connect_address)) },
        supportingText = { Text(stringResource(R.string.connect_address_hint)) },
        singleLine = true,
        shape = Corners.Card,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { if (canConnect) model.connect(address) }),
        modifier = Modifier.fillMaxWidth(),
    )
    Progress(state)
    MainButton(
        stringResource(R.string.connect_button),
        onClick = { model.connect(address) },
        enabled = canConnect,
        modifier = Modifier.align(Alignment.End),
    )
}

@Composable
private fun FoundServerCard(server: FoundServer, enabled: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(Corners.Group)
            .background(Palette.Fill)
            .clickable(enabled, onClick = onClick)
            .padding(horizontal = Space.Large, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(Space.Medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(SpatialIcons.Regular.WifiOn, null, Modifier.size(24.dp))
        Column {
            val info = server.info
            Text(
                if (info == null) stringResource(R.string.connect_probably) else "${info.name} ${info.version}",
                style = MaterialTheme.typography.titleMedium,
            )
            Text(server.address, color = Palette.Dim)
        }
    }
}

@Composable
private fun ColumnScope.LoginForm(model: ConnectModel, state: ConnectState, address: String) {
    var username by remember { mutableStateOf("") }
    val password = rememberTextFieldState()
    val canLogIn = username.isNotEmpty() && state.checking == null
    val logIn = { if (canLogIn) model.connect(address, Login(username, password.text.toString())) }

    Header(stringResource(R.string.login_title, address)) {
        SideButton(stringResource(R.string.back), model::cancelLogin)
    }
    OutlinedTextField(
        value = username,
        onValueChange = { username = it },
        label = { Text(stringResource(R.string.login_username)) },
        singleLine = true,
        shape = Corners.Card,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Next),
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedSecureTextField(
        state = password,
        label = { Text(stringResource(R.string.login_password)) },
        shape = Corners.Card,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
        onKeyboardAction = { logIn() },
        modifier = Modifier.fillMaxWidth(),
    )
    Progress(state)
    MainButton(
        stringResource(R.string.login_button),
        onClick = { logIn() },
        enabled = canLogIn,
        modifier = Modifier.align(Alignment.End),
    )
}

@Composable
private fun Header(title: String, isSmall: Boolean = false, buttons: @Composable () -> Unit) {
    val style = if (isSmall) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = style, modifier = Modifier.weight(1f))
        buttons()
    }
}

@Composable
private fun Progress(state: ConnectState) {
    val checking = state.checking
    val problem = state.problem
    if (checking != null) {
        Text(stringResource(R.string.connect_checking, checking), style = MaterialTheme.typography.bodyLarge)
    } else if (problem != null) {
        Text(
            stringResource(problem.text()),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

private fun ConnectProblem.text(): Int = when (this) {
    ConnectProblem.InvalidAddress -> R.string.problem_invalid_address
    ConnectProblem.Unreachable -> R.string.problem_unreachable
    ConnectProblem.NotSuwayomi -> R.string.problem_not_suwayomi
    ConnectProblem.WrongLogin -> R.string.problem_wrong_login
    ConnectProblem.UnsupportedLogin -> R.string.problem_unsupported_login
}
