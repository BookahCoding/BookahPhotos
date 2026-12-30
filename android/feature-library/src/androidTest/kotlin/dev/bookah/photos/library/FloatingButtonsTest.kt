package dev.bookah.photos.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import dev.bookah.photos.design.BookahPhotosTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.hypot

/** How the floating buttons look, pixel by pixel. */
class FloatingButtonsTest {
    @get:Rule val rule = createComposeRule()

    /** From the real phone (30 December 2026): the shadow showed through the see-through fill as a polygon behind the icon. */
    @Test fun nothingShowsBehindTheIconOfARoundButton() {
        rule.setContent {
            BookahPhotosTheme {
                Box(Modifier.testTag("around").background(Color.White).padding(24.dp)) { RoundButton(null, "test", {}, size = 48) {} }
            }
        }
        val bmp = rule.onNodeWithTag("around").captureToImage().asAndroidBitmap()
        val c = bmp.width / 2; val r = bmp.width / 4f                      // the button is half as wide as the box around it
        var low = 255; var high = 0
        for (x in 0 until bmp.width) for (y in 0 until bmp.height) if (hypot((x - c).toFloat(), (y - c).toFloat()) < r * 0.88f) {
            val v = android.graphics.Color.green(bmp.getPixel(x, y)); low = minOf(low, v); high = maxOf(high, v)
        }
        println("BUTTON inside: $low..$high")
        assertTrue("shades inside an empty button: $low..$high", high - low <= 1)
        val below = android.graphics.Color.green(bmp.getPixel(c, (c + r + 3 * bmp.width / 96f).toInt()))
        assertTrue("the shadow under the button is gone ($below)", below < 250)
    }

    private fun bar(count: Int) = rule.setContent {
        BookahPhotosTheme {
            Box(Modifier.requiredWidth(393.dp), contentAlignment = Alignment.Center) {
                SelectBottomBar(count, {}, {}, onHide = {}, onFavourite = {}, onAddToAlbum = {})
            }
        }
    }

    private fun lines(): TextLayoutResult {
        val out = ArrayList<TextLayoutResult>()
        rule.onNodeWithTag("select-count", useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode().config.getOrNull(SemanticsActions.GetTextLayoutResult)!!.action!!(out)
        return out.single()
    }

    /** One line, and the pill gives the text all the width it needs. */
    private fun assertWhole(t: TextLayoutResult) {
        assertEquals(1, t.lineCount)
        val needs = t.getLineRight(0) - t.getLineLeft(0); val shown = rule.onNodeWithTag("select-count", useUnmergedTree = true).fetchSemanticsNode().size.width
        println("COUNT '${t.layoutInput.text}' needs $needs, has $shown (${t.size}, ${t.layoutInput.constraints}, ${t.didOverflowWidth}, ${t.didOverflowHeight})")
        assertTrue("needs $needs px, has $shown", needs <= shown + 1f)
    }

    @Test fun theNumberOfSelectedPhotosIsReadableBetweenAllTheButtons() {
        bar(1)
        val t = lines()
        assertWhole(t); assertTrue(t.layoutInput.text.text.contains("1"))
    }

    @Test fun aHugeSelectionStillFits() {
        bar(24_566)
        val t = lines()
        assertWhole(t); assertTrue(t.layoutInput.text.text.contains("24566"))
    }

    /** A picture of the bar over a light and a dark ground, to look at. */
    @Test fun pictureOfTheSelectBar() {
        rule.setContent {
            BookahPhotosTheme {
                androidx.compose.foundation.layout.Column(Modifier.testTag("bars").requiredWidth(393.dp)) {
                    for (ground in listOf(Color.White, Color(0xFF6B7F4A))) Box(Modifier.background(ground).padding(vertical = 24.dp)) { SelectBottomBar(1, {}, {}, onHide = {}, onFavourite = {}, onAddToAlbum = {}) }
                }
            }
        }
        val dir = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null)!!
        java.io.File(dir, "bars.png").outputStream().use { rule.onNodeWithTag("bars").captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
}
