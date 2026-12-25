package dev.bookah.photos.library

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.test.platform.app.InstrumentationRegistry
import coil3.ImageLoader
import dev.bookah.photos.data.AssetRow
import dev.bookah.photos.data.LibraryIndex
import dev.bookah.photos.design.BookahPhotosTheme
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The reader's place in the library and the handle at the right edge. Generated data only. */
class LibraryPositionTest {
    @get:Rule val rule = createComposeRule()

    private var lib by mutableStateOf(rows(3_000))
    private val controller = LibraryController()

    /** All on one day, so the text in the header stays the same while scrolling. */
    private fun rows(n: Int) = LibraryIndex.build((0 until n).map { AssetRow(1_000L + it, 20240101, it.toLong(), 0, null, it, false) })

    private fun show(startAt: Int) {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val loader = ImageLoader.Builder(ctx).build()
        val previews = object : Previews { override fun url(fileId: Long, size: Int) = "http://127.0.0.1:9/p/$fileId" }
        rule.setContent { BookahPhotosTheme { LibraryScreen(lib, previews, loader, {}, {}, {}, startAtItem = startAt, controller = controller) } }
        rule.waitForIdle()
    }

    private fun topOf(id: Long): Float? = rule.onAllNodesWithTag("cell-$id").fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.top

    @Test fun aNewPhotoDoesNotMoveTheReaderWhoScrolled() {
        show(1_500)
        val start = topOf(2_500L)
        assertTrue("start photo not on screen", start != null)
        rule.runOnUiThread { MainScope().launch { controller.scrollBy(-4_000f) } }
        rule.waitForIdle()
        assertTrue("did not scroll away", topOf(2_500L) == null)
        val visible = (1_000L until 4_000L).filter { topOf(it) != null }
        val middle = visible[visible.size / 2]
        rule.runOnUiThread { lib = rows(3_001) }                                 // a new photo at the newest end
        rule.waitForIdle()
        assertTrue("photo $middle was on screen and is gone after a new photo arrived", topOf(middle) != null)
    }

    @Test fun theHandleIsAtTheBottomAfterTheLibraryGrew() {
        lib = rows(300)
        show(299)
        rule.runOnUiThread { lib = rows(6_000) }                                 // the reader was at the newest photo and stays there
        rule.waitForIdle()
        val track = rule.onNodeWithTag("fast-scroller").fetchSemanticsNode().boundsInRoot
        val handle = rule.onNodeWithTag("fast-scroll-handle").fetchSemanticsNode().boundsInRoot
        assertTrue("the handle left its track: $handle in $track", handle.bottom <= track.bottom + 1f)
        assertTrue("the handle is not near the bottom: $handle in $track", handle.bottom > track.bottom - track.height * 0.1f)
    }

    @Test fun draggingTheHandleToTheTopReachesTheOldestPhoto() {
        show(2_999)
        rule.onNodeWithTag("fast-scroller").performTouchInput {
            down(Offset(width / 2f, height * 0.95f))
            for (i in 1..30) { moveTo(Offset(width / 2f, height * (0.95f - i * 0.0333f))); advanceEventTime(8) }
            up()
        }
        rule.waitForIdle()
        assertTrue("the oldest photo is not on screen", topOf(1_000L) != null)
        assertEquals(null, topOf(3_999L))
    }
}
