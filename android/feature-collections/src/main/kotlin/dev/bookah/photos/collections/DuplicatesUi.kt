package dev.bookah.photos.collections

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import dev.bookah.photos.data.AssetDetails
import dev.bookah.photos.data.Formats
import dev.bookah.photos.data.LibraryIndex
import dev.bookah.photos.design.PhotoTheme
import dev.bookah.photos.library.LocalThumb
import dev.bookah.photos.library.Previews

/**
 * The copies of one picture next to each other, with what the index knows about each; what differs is in bold. The index only compares size, time, dimensions and
 * type, never the picture itself, so the page says "possible" and leaves the choice to the reader. Deleting asks first, like everywhere else.
 */
@Composable
fun DuplicateComparePage(
    lib: LibraryIndex, copies: List<Long>, previews: Previews, loader: ImageLoader, details: suspend (Long) -> AssetDetails?,
    onOpen: (Long) -> Unit, onDelete: (Long) -> Unit, onBack: () -> Unit, bottomPadding: Dp, modifier: Modifier = Modifier,
) {
    val c = PhotoTheme.colors
    val locale = LocalConfiguration.current.locales[0]
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val labeller = dev.bookah.photos.library.rememberPhotoLabeller()
    var known by remember(copies) { mutableStateOf<Map<Long, AssetDetails>>(emptyMap()) }
    LaunchedEffect(copies) { known = copies.mapNotNull { id -> details(id)?.let { id to it } }.toMap() }
    val where = stringResource(R.string.compare_folder); val name = stringResource(R.string.compare_name); val taken = stringResource(R.string.compare_taken)
    val size = stringResource(R.string.compare_size); val camera = stringResource(R.string.compare_camera); val phone = stringResource(R.string.compare_phone)
    val yes = stringResource(R.string.compare_yes); val no = stringResource(R.string.compare_no)
    fun facts(d: AssetDetails): List<Pair<String, String>> = listOf(
        where to (d.folder ?: d.path.substringBeforeLast('/', "").ifEmpty { "–" }),
        name to d.fileName,
        size to listOfNotNull(Formats.size(d.size), if (d.width != null && d.height != null) "${d.width} × ${d.height}" else null).joinToString(" · "),
        taken to (Formats.dateTimeFull(d.takenUtc, d.offsetMin, locale) ?: "–"),
        camera to (d.camera ?: "–"),
        phone to if (d.onPhone || d.phoneOnly) yes else no,
    )
    val table = remember(known, locale) { known.mapValues { facts(it.value) } }

    Box(modifier.fillMaxSize().background(c.background).testTag("compare-page")) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val cardW = (maxWidth - 40.dp - 12.dp) / 2                     // two fit exactly; a third is reached by sliding sideways
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = top + 72.dp, bottom = bottomPadding)) {
                Text(stringResource(R.string.compare_note), Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (id in copies) {
                        val i = lib.indexOfId(id) ?: continue
                        Column(Modifier.width(cardW).testTag("compare-$id"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(Modifier.fillMaxWidth().aspectRatio(0.75f).clip(RoundedCornerShape(16.dp)).background(c.surface).semantics { contentDescription = labeller(lib, i) }.clickable { onOpen(id) }) {
                                val uri = lib.localUri[i]
                                if (uri != null) LocalThumb(uri, 1024, fit = true)
                                else {
                                    val context = LocalContext.current
                                    val key = "v1024-$id-${lib.etagHash[i]}"             // the viewer's own copy, so nothing is downloaded twice
                                    AsyncImage(remember(key) { ImageRequest.Builder(context).data(previews.fitUrl(id, 1024)).memoryCacheKey(key).diskCacheKey(key).build() }, null, loader, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                                }
                            }
                            table[id]?.forEachIndexed { row, (label, value) ->
                                val differs = table.values.any { it[row].second != value }
                                Column {
                                    Text(label, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                                    Text(value, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary, fontWeight = if (differs) FontWeight.Bold else FontWeight.Normal)
                                }
                            }
                            TextButton(onClick = { onDelete(id) }, modifier = Modifier.heightIn(min = 48.dp).testTag("compare-delete-$id")) { Text(stringResource(R.string.compare_delete)) }
                        }
                    }
                }
            }
        }
        PageHeader(stringResource(R.string.compare_title), onBack, Modifier.align(Alignment.TopStart).background(c.background).padding(top = top))
    }
}
