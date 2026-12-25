package dev.bookah.photos.collections

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import coil3.ImageLoader
import dev.bookah.photos.data.AssetDetails
import dev.bookah.photos.data.AssetRow
import dev.bookah.photos.data.LibraryIndex
import dev.bookah.photos.design.BookahPhotosTheme
import dev.bookah.photos.library.Previews
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class DuplicateCompareTest {
    @get:Rule val rule = createComposeRule()
    private val lib = LibraryIndex.build((1L..4L).map { AssetRow(it, 20240101, it, 0, null, 0, false) })

    @Test fun bothCopiesStandSideBySideAndEachButtonActsOnItsOwnCopy() {
        rule.enableAccessibilityChecks()
        var opened = 0L; var deleted = 0L
        rule.setContent {
            BookahPhotosTheme {
                DuplicateComparePage(
                    lib, listOf(2L, 3L), object : Previews { override fun url(fileId: Long, size: Int) = "http://127.0.0.1:9/p/$fileId" },
                    ImageLoader.Builder(InstrumentationRegistry.getInstrumentation().targetContext).build(),
                    details = { AssetDetails(it, "Photos/folder$it/same.jpg", "image/jpeg", 2_097_152, 4000, 3000, null, 0, 0, false, "Cam", null, null, null, null, null, null, 0) },
                    onOpen = { opened = it }, onDelete = { deleted = it }, onBack = {}, bottomPadding = 20.dp,
                )
            }
        }
        rule.onNodeWithText("Photos/folder2").assertIsDisplayed(); rule.onNodeWithText("Photos/folder3").assertIsDisplayed()
        val a = rule.onNodeWithTag("compare-2").fetchSemanticsNode().boundsInRoot; val b = rule.onNodeWithTag("compare-3").fetchSemanticsNode().boundsInRoot
        assertEquals(a.top, b.top); assert(b.left >= a.right && b.right <= rule.onRoot().fetchSemanticsNode().boundsInRoot.right)
        rule.onRoot().tryPerformAccessibilityChecks()
        rule.onNodeWithTag("compare-delete-3").performScrollTo().performClick()
        assertEquals(3L, deleted); assertEquals(0L, opened)
    }
}
