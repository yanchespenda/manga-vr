package app.mangavr.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.mangavr.core.LibraryOptions
import app.mangavr.core.LibrarySort
import app.mangavr.core.ServerException
import com.meta.spatial.uiset.theme.icons.SpatialIcons
import com.meta.spatial.uiset.theme.icons.regular.ArrowDown
import com.meta.spatial.uiset.theme.icons.regular.ArrowUp

private val SORTS = listOf(
    LibrarySort.Title to R.string.sort_title,
    LibrarySort.DateAdded to R.string.sort_added,
    LibrarySort.LastRead to R.string.sort_read,
    LibrarySort.Unread to R.string.sort_unread,
    LibrarySort.Chapters to R.string.sort_chapters,
    LibrarySort.LatestFetched to R.string.sort_fetched,
    LibrarySort.LatestUploaded to R.string.sort_uploaded,
    LibrarySort.Random to R.string.sort_random,
)

/** How one category is sorted and filtered. Every change counts at once. */
@Composable
internal fun LibraryOptionsPanel(
    options: LibraryOptions,
    error: ServerException?,
    onChange: (LibraryOptions) -> Unit,
) {
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Text(
            stringResource(R.string.options_shared),
            color = Palette.Dim,
            modifier = Modifier.padding(Space.Medium),
        )
        if (error != null) {
            ErrorLine(error, Modifier.padding(Space.Medium), onRetry = { onChange(options) })
        }
        OptionsTitle(stringResource(R.string.options_sort))
        SORTS.forEach { (sort, name) ->
            val isChosen = sort == (options.sort ?: LibrarySort.Title)
            OptionRow(
                text = stringResource(name),
                onClick = {
                    val isDescending = if (isChosen && options.sort != null) !options.isDescending else options.isDescending
                    onChange(options.copy(sort = sort, isDescending = isDescending))
                },
                isDim = !isChosen,
            ) {
                if (isChosen && sort != LibrarySort.Random) Direction(isUp = options.sort == null || !options.isDescending)
            }
        }
        OptionsTitle(stringResource(R.string.options_filter))
        Filter(R.string.filter_unread, options.unread) { onChange(options.copy(unread = it)) }
        Filter(R.string.filter_started, options.started) { onChange(options.copy(started = it)) }
        Filter(R.string.filter_downloaded, options.downloaded) { onChange(options.copy(downloaded = it)) }
        Filter(R.string.filter_bookmarked, options.bookmarked) { onChange(options.copy(bookmarked = it)) }
        Filter(R.string.filter_duplicates, options.duplicates) { onChange(options.copy(duplicates = it)) }
        if (options.hasMoreFilters) {
            Text(
                stringResource(R.string.filter_more),
                color = Palette.Dim,
                modifier = Modifier.padding(Space.Medium),
            )
        }
        if (options.isFiltering) {
            SideButton(
                stringResource(R.string.filter_clear),
                onClick = { onChange(options.withoutFilters()) },
                modifier = Modifier.padding(Space.Medium),
            )
        }
    }
}

@Composable
internal fun OptionsTitle(text: String) = GroupTitle(
    text,
    Modifier.padding(start = Space.Medium, top = Space.Medium, bottom = Space.Small),
)

@Composable
internal fun Direction(isUp: Boolean) = Icon(
    if (isUp) SpatialIcons.Regular.ArrowUp else SpatialIcons.Regular.ArrowDown,
    stringResource(if (isUp) R.string.sort_ascending else R.string.sort_descending),
)

@Composable
private fun Filter(name: Int, isWanted: Boolean?, onChange: (Boolean?) -> Unit) {
    OptionRow(stringResource(name), onClick = { onChange(isWanted.nextState()) }, isDim = isWanted == null) {
        when (isWanted) {
            true -> Text(stringResource(R.string.filter_only), color = Palette.Accent)
            false -> Text(stringResource(R.string.filter_hidden), color = Palette.Danger)
            null -> Unit
        }
    }
}
