package dev.bookah.photos.searchui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.bookah.photos.data.LibraryIndex
import dev.bookah.photos.data.PeopleIndex
import dev.bookah.photos.data.Person
import dev.bookah.photos.data.PhotoFilter
import dev.bookah.photos.data.Place
import dev.bookah.photos.design.PhotoTheme
import java.time.Month
import java.time.format.TextStyle

private enum class Picking { Person, Place, When, Kind }
private class Option(val label: String, val count: Int?, val pick: () -> Unit)

/** The four filters of the search page. A chip shows what is chosen; tapping it opens the choices, with "any" on top to take the filter away. */
@Composable
internal fun FilterRow(filter: PhotoFilter, onFilter: (PhotoFilter) -> Unit, lib: LibraryIndex, people: List<Person>, places: List<Place>, greek: Boolean, modifier: Modifier = Modifier) {
    val locale = LocalConfiguration.current.locales[0]
    var picking by remember { mutableStateOf<Picking?>(null) }
    var year by remember { mutableStateOf<Int?>(null) }           // the year tapped in the date dialog, while its months are offered
    fun monthName(m: Int) = Month.of(m).getDisplayName(TextStyle.FULL_STANDALONE, locale)
    val named = remember(people) { people.filter { !it.name.isNullOrBlank() } }

    Row(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 4.dp).testTag("filters"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (named.isNotEmpty()) FilterChip(filter.person?.name ?: stringResource(R.string.filter_person), filter.person != null, "filter-person") { picking = Picking.Person }
        FilterChip(filter.year?.let { y -> filter.month?.let { "${monthName(it)} $y" } ?: "$y" } ?: stringResource(R.string.filter_when), filter.year != null, "filter-when") { year = null; picking = Picking.When }
        if (places.isNotEmpty()) FilterChip(filter.place?.title(greek) ?: stringResource(R.string.filter_place), filter.place != null, "filter-place") { picking = Picking.Place }
        FilterChip(
            stringResource(when (filter.kind) { PhotoFilter.Kind.Any -> R.string.filter_kind; PhotoFilter.Kind.Photos -> R.string.filter_photos; PhotoFilter.Kind.Videos -> R.string.filter_videos }),
            filter.kind != PhotoFilter.Kind.Any, "filter-kind",
        ) { picking = Picking.Kind }
        if (filter.isActive) FilterChip(stringResource(R.string.search_clear), false, "filter-clear") { onFilter(PhotoFilter()) }
    }

    fun choose(f: PhotoFilter) { onFilter(f); picking = null }
    val any = stringResource(R.string.filter_any)
    when (picking) {
        Picking.Person -> OptionsDialog(stringResource(R.string.filter_person), listOf(Option(any, null) { choose(filter.copy(person = null)) }) + named.map { p -> Option(p.name!!, p.photoCount) { choose(filter.copy(person = p)) } }) { picking = null }
        Picking.Place -> OptionsDialog(stringResource(R.string.filter_place), listOf(Option(any, null) { choose(filter.copy(place = null)) }) + places.map { p -> Option(p.title(greek), p.photoCount) { choose(filter.copy(place = p)) } }) { picking = null }
        Picking.When -> {
            val y = year
            if (y == null) OptionsDialog(stringResource(R.string.filter_when), listOf(Option(any, null) { choose(filter.copy(year = null, month = null)) }) + lib.years.asReversed().map { g -> Option("${g.year}", g.count) { year = g.year } }) { picking = null }
            else OptionsDialog("$y", listOf(Option(stringResource(R.string.filter_whole_year), null) { choose(filter.copy(year = y, month = null)) }) + lib.months.filter { it.year == y }.map { g -> Option(monthName(g.month), g.count) { choose(filter.copy(year = y, month = g.month)) } }) { picking = null }
        }
        Picking.Kind -> OptionsDialog(stringResource(R.string.filter_kind), listOf(
            Option(any, null) { choose(filter.copy(kind = PhotoFilter.Kind.Any)) },
            Option(stringResource(R.string.filter_photos), null) { choose(filter.copy(kind = PhotoFilter.Kind.Photos)) },
            Option(stringResource(R.string.filter_videos), null) { choose(filter.copy(kind = PhotoFilter.Kind.Videos)) },
        )) { picking = null }
        null -> Unit
    }
}

@Composable
private fun FilterChip(label: String, on: Boolean, tag: String, onClick: () -> Unit) {
    val c = PhotoTheme.colors
    Row(
        Modifier.testTag(tag).heightIn(min = 48.dp).clip(CircleShape).background(if (on) c.textPrimary else c.surface).semantics { selected = on }.clickable(onClick = onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { Text(label, style = MaterialTheme.typography.bodyMedium, color = if (on) c.background else c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

/** A list to choose one from; a long one can be narrowed by typing (accents do not matter). */
@Composable
private fun OptionsDialog(title: String, options: List<Option>, onDismiss: () -> Unit) {
    val c = PhotoTheme.colors
    var typed by remember(title) { mutableStateOf("") }
    val shown = remember(options, typed) {
        val key = PeopleIndex.foldName(typed)
        if (key.isEmpty()) options else options.drop(1).filter { PeopleIndex.foldName(it.label).contains(key) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                if (options.size > 14) OutlinedTextField(typed, { typed = it }, Modifier.fillMaxWidth().padding(bottom = 8.dp).testTag("filter-typed"), singleLine = true, label = { Text(stringResource(R.string.filter_find)) })
                LazyColumn(Modifier.heightIn(max = 360.dp).testTag("filter-options")) {
                    items(shown) { o ->
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).background(Color.Transparent).clickable(onClick = o.pick), verticalAlignment = Alignment.CenterVertically) {
                            Text(o.label, Modifier.weight(1f), color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (o.count != null) Text(o.count.toString(), color = c.textSecondary)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.filter_cancel)) } },
    )
}
