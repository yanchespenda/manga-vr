package app.mangavr.ui

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.meta.spatial.uiset.button.PrimaryButton
import com.meta.spatial.uiset.button.PrimaryCircleButton
import com.meta.spatial.uiset.button.SecondaryButton
import com.meta.spatial.uiset.button.SecondaryCircleButton
import com.meta.spatial.uiset.theme.icons.SpatialIcons
import com.meta.spatial.uiset.theme.icons.regular.ChevronLeft
import com.meta.spatial.uiset.theme.icons.regular.Close
import com.meta.spatial.uiset.theme.icons.regular.Search
import kotlinx.coroutines.flow.drop

/** Smallest height of anything that can be pressed: pointing from a distance is less exact than touch. */
internal val TargetHeight = 48.dp

@Composable
internal fun MainButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) = PrimaryButton(text, onClick, modifier, leading = icon?.let { { Icon(it, null) } }, isEnabled = enabled)

@Composable
internal fun SideButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) = SecondaryButton(text, onClick, modifier, leading = icon?.let { { Icon(it, null) } }, isEnabled = enabled)

/** Filled while [isOn]. */
@Composable
internal fun IconAction(icon: ImageVector, label: String, onClick: () -> Unit, isOn: Boolean = false) {
    if (isOn) PrimaryCircleButton({ Icon(icon, label) }, onClick) else SecondaryCircleButton({ Icon(icon, label) }, onClick)
}

@Composable
internal fun BackButton(onClick: () -> Unit) =
    IconAction(SpatialIcons.Regular.ChevronLeft, stringResource(R.string.back), onClick)

@Composable
internal fun ScreenHeader(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 80.dp)
            .padding(start = if (onBack == null) Space.Edge else Space.Large, end = Space.Edge),
        horizontalArrangement = Arrangement.spacedBy(Space.Medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) BackButton(onBack)
        Text(
            title,
            style = MaterialTheme.typography.headlineMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        actions()
    }
}

/** A title above content that belongs together, on a lighter sheet. */
@Composable
internal fun Group(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.Small)) {
        GroupTitle(title, Modifier.padding(horizontal = Space.Medium))
        Column(Modifier.fillMaxWidth().clip(Corners.Group).background(Palette.Fill), content = content)
    }
}

@Composable
internal fun GroupTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, color = Palette.Dim, style = MaterialTheme.typography.titleMedium)

@Composable
internal fun Line() = Box(
    Modifier.padding(horizontal = Space.Medium).fillMaxWidth().height(1.dp).background(Palette.Line),
)

/** One of a few options, all in view. */
@Composable
internal fun <T> Choice(label: String, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Column(
        Modifier.padding(horizontal = Space.Medium, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(Space.Small),
    ) {
        Text(label)
        Row(Modifier.fillMaxWidth().background(Palette.Well, Corners.Pill).selectableGroup()) {
            options.forEach { (option, name) ->
                val interactions = remember { MutableInteractionSource() }
                val isSelected = option == selected
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(TargetHeight)
                        .selectable(isSelected, interactions, indication = null, role = Role.RadioButton) { onSelect(option) }
                        .padding(4.dp)
                        .fillMaxSize()
                        .clip(Corners.Pill)
                        .background(if (isSelected) Palette.Selected else Palette.Fill.copy(alpha = 0f))
                        .indication(interactions, LocalIndication.current),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        name,
                        color = if (isSelected) Palette.Text else Palette.Dim,
                        style = MaterialTheme.typography.run { if (isSelected) titleMedium else bodyLarge },
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** Chips in a row that scrolls sideways when it has to. */
@Composable
internal fun <T> Chips(
    options: List<Pair<T, String>>,
    selected: T?,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    LazyRow(
        modifier = modifier.selectableGroup(),
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(options) { (option, name) ->
            if (option == selected) MainButton(name, { onSelect(option) }) else SideButton(name, { onSelect(option) })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Seeker(
    value: Float,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    onDone: () -> Unit = {},
    enabled: Boolean = true,
) {
    val slider = remember { SliderState(value) }
    slider.value = value
    Slider(
        state = slider,
        onValueChange = onChange,
        onValueChangeFinished = onDone,
        enabled = enabled,
        modifier = modifier.height(TargetHeight),
        thumb = { Box(Modifier.size(22.dp).background(Palette.Text, Corners.Pill)) },
        track = {
            Box(Modifier.fillMaxWidth().height(8.dp).clip(Corners.Pill).background(Palette.Selected)) {
                Box(Modifier.fillMaxWidth(value).height(8.dp).background(Palette.Accent))
            }
        },
    )
}

/** A slider with its name and its value, for whole numbers. */
@Composable
internal fun SettingSlider(label: String, unit: String, value: Int, range: IntRange, onChange: (Int) -> Unit) {
    val length = range.last - range.first
    Row(
        modifier = Modifier.padding(horizontal = Space.Medium),
        horizontalArrangement = Arrangement.spacedBy(Space.Medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.width(72.dp), maxLines = 1)
        Seeker(
            value = (value - range.first) / length.toFloat(),
            onChange = { onChange(range.first + Math.round(it * length)) },
            modifier = Modifier.weight(1f),
        )
        Text("$value$unit", Modifier.width(64.dp), color = Palette.Dim, textAlign = TextAlign.End)
    }
}

@Composable
internal fun SearchField(
    state: TextFieldState,
    hint: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = SpatialIcons.Regular.Search,
    onChange: (String) -> Unit = {},
    onSubmit: () -> Unit = {},
) {
    val focus = LocalFocusManager.current
    val changed by rememberUpdatedState(onChange)
    LaunchedEffect(state) { snapshotFlow { state.text.toString() }.drop(1).collect { changed(it) } }

    BasicTextField(
        state = state,
        lineLimits = TextFieldLineLimits.SingleLine,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = Palette.Text),
        cursorBrush = SolidColor(Palette.Text),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        onKeyboardAction = {
            // Closes the keyboard, which would cover the results.
            focus.clearFocus()
            onSubmit()
        },
        modifier = modifier.height(TargetHeight),
        decorator = { field ->
            Row(
                modifier = Modifier.glass(Corners.Pill).padding(start = Space.Medium, end = Space.Small),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (icon != null) Icon(icon, null, Modifier.size(20.dp), tint = Palette.Dim)
                Box(Modifier.weight(1f)) {
                    if (state.text.isEmpty()) Text(hint, color = Palette.Dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    field()
                }
                if (state.text.isNotEmpty()) {
                    Box(Modifier.size(36.dp).clip(Corners.Pill).clickable(onClick = state::clearText), Alignment.Center) {
                        Icon(SpatialIcons.Regular.Close, stringResource(R.string.clear_search), Modifier.size(18.dp))
                    }
                }
            }
        },
    )
}

@Composable
internal fun Spinner(size: Dp = 28.dp) =
    CircularProgressIndicator(Modifier.size(size), Palette.Text, strokeWidth = 3.dp, trackColor = Palette.Fill)

/** A pane in the middle of an otherwise empty window. */
@Composable
internal fun Pane(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth().glass(Corners.Window).padding(Space.Edge),
        verticalArrangement = Arrangement.spacedBy(Space.Medium),
        content = content,
    )
}
