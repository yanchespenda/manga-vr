package app.mangavr.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.mangavr.core.Tab
import com.meta.spatial.uiset.theme.icons.SpatialIcons
import com.meta.spatial.uiset.theme.icons.regular.Compass
import com.meta.spatial.uiset.theme.icons.regular.History
import com.meta.spatial.uiset.theme.icons.regular.Library
import com.meta.spatial.uiset.theme.icons.regular.Notifications
import com.meta.spatial.uiset.theme.icons.regular.Settings
import kotlinx.coroutines.delay

private val ItemSize = 48.dp
private val IconSize = 24.dp
private val MenuWidth = ItemSize + Space.Small * 2

/** Passing over the menu on the way to something else should not open it. */
private const val OPEN_DELAY_MILLIS = 300L

/** Icons beside the window. Pointing at them shows their names, over the window rather than pushing it aside. */
@Composable
internal fun SideMenu(selected: Tab, onOpen: (Tab) -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    val isHovered by interactions.collectIsHoveredAsState()
    var isOpen by remember { mutableStateOf(false) }
    LaunchedEffect(isHovered) {
        if (isHovered) delay(OPEN_DELAY_MILLIS)
        isOpen = isHovered
    }

    Box(
        modifier = Modifier.zIndex(1f).fillMaxHeight().width(MenuWidth + Space.Medium),
        contentAlignment = Alignment.CenterStart,
    ) {
        Column(
            modifier = Modifier
                .wrapContentWidth(Alignment.Start, unbounded = true)
                .hoverable(interactions)
                .glass(RoundedCornerShape(MenuWidth / 2))
                .animateContentSize(tween(Motion.LEAVE))
                .padding(Space.Small)
                .width(IntrinsicSize.Max)
                .selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(Space.Small),
        ) {
            Tab.entries.forEach { tab ->
                MenuItem(tab.icon(), stringResource(tab.label()), tab == selected, isOpen) { onOpen(tab) }
            }
        }
    }
}

@Composable
private fun MenuItem(icon: ImageVector, label: String, isSelected: Boolean, isOpen: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(ItemSize)
            .clip(Corners.Pill)
            .background(if (isSelected) Palette.Selected else Color.Transparent)
            .selectable(isSelected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = (ItemSize - IconSize) / 2),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, label.takeIf { !isOpen }, Modifier.size(IconSize))
        if (isOpen) {
            Text(label, Modifier.padding(end = Space.Small), style = MaterialTheme.typography.titleMedium, maxLines = 1)
        }
    }
}

@Composable
private fun Tab.icon(): ImageVector = when (this) {
    Tab.Library -> SpatialIcons.Regular.Library
    Tab.Updates -> SpatialIcons.Regular.Notifications
    Tab.Browse -> SpatialIcons.Regular.Compass
    Tab.History -> SpatialIcons.Regular.History
    Tab.Settings -> SpatialIcons.Regular.Settings
}

private fun Tab.label(): Int = when (this) {
    Tab.Library -> R.string.tab_library
    Tab.Updates -> R.string.tab_updates
    Tab.Browse -> R.string.tab_browse
    Tab.History -> R.string.tab_history
    Tab.Settings -> R.string.tab_settings
}
