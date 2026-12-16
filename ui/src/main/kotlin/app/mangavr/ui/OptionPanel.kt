package app.mangavr.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** A sheet with options over the right side of a screen, below its header. */
@Composable
internal fun BoxScope.OptionPanel(isOpen: Boolean, content: @Composable ColumnScope.() -> Unit) {
    AnimatedVisibility(
        visible = isOpen,
        modifier = Modifier.align(Alignment.TopEnd),
        enter = fadeIn(tween(Motion.ARRIVE)) + slideInHorizontally(tween(Motion.ARRIVE)) { it / 6 },
        exit = fadeOut(tween(Motion.LEAVE)) + slideOutHorizontally(tween(Motion.LEAVE)) { it / 6 },
    ) {
        Column(
            modifier = Modifier
                .padding(top = 80.dp, end = Space.Large, bottom = Space.Large)
                .width(420.dp)
                .fillMaxHeight()
                // Without this, a click between two options would open what is below them.
                .pointerInput(Unit) {}
                .sheet()
                .padding(Space.Small),
            content = content,
        )
    }
}

@Composable
internal fun OptionRow(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    indent: Dp = 0.dp,
    isDim: Boolean = false,
    end: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(Corners.Group)
            .clickable(onClick = onClick)
            .heightIn(min = TargetHeight)
            .padding(start = Space.Medium + indent, end = Space.Medium),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            modifier = Modifier.weight(1f),
            color = if (isDim) Palette.Dim else Palette.Text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        end()
    }
}

/** What a click on a filter with three states leads to. */
internal fun Boolean?.nextState(): Boolean? = when (this) {
    null -> true
    true -> false
    false -> null
}
