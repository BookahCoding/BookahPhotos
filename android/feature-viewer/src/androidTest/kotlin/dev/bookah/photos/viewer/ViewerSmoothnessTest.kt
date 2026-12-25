package dev.bookah.photos.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import coil3.ImageLoader
import dev.bookah.photos.data.AssetRow
import dev.bookah.photos.data.LibraryIndex
import dev.bookah.photos.design.BookahPhotosTheme
import dev.bookah.photos.library.LibraryController
import dev.bookah.photos.library.Previews
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.Collections

/** What makes the viewer feel smooth, checked with numbers that do not depend on how fast the machine is. Generated data only. */
class ViewerSmoothnessTest {
    @get:Rule val rule = createComposeRule()

    /** Every (file id, size) the viewer asked a square preview for. */
    private val asked: MutableList<Pair<Long, Int>> = Collections.synchronizedList(ArrayList())

    private fun lib(n: Int) = LibraryIndex.build((0 until n).map { AssetRow(100L + it, 20240101, it.toLong(), 0, null, it, false) })

    private fun show(n: Int = 300, start: Int = 150) {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val env = ViewerEnv(
            previews = object : Previews {
                override fun url(fileId: Long, size: Int): String { asked.add(fileId to size); return "http://127.0.0.1:9/p/$fileId" }
                override fun fitUrl(fileId: Long, size: Int) = "http://127.0.0.1:9/f/$fileId"
            },
            loader = ImageLoader.Builder(ctx).build(), okHttp = okhttp3.OkHttpClient(), originalUrl = { "http://127.0.0.1:9/o/$it" }, details = { null },
        )
        val library = lib(n)
        rule.setContent {
            BookahPhotosTheme {
                Box(Modifier.fillMaxSize().background(Color.Red)) {
                    ViewerOverlay(library, start, env, LibraryController(), onShare = {}, onClose = {})
                }
            }
        }
        rule.waitForIdle()
    }

    private fun changes(): Long = Recomposer.runningRecomposers.value.sumOf { it.changeCount }

    @Test fun followingTheFingerDoesNotRebuildTheScreen() {
        show()
        rule.onRoot().performTouchInput { down(Offset(width / 2f, height * 0.3f)); moveBy(Offset(0f, 60f)); moveBy(Offset(0f, 20f)) }
        rule.waitForIdle()
        val before = changes()
        repeat(40) { rule.onRoot().performTouchInput { moveBy(Offset(0f, 5f)) }; rule.waitForIdle() }
        val used = changes() - before
        println("SMOOTH drag: $used screen rebuilds for 40 finger moves")
        rule.onRoot().performTouchInput { cancel() }
        assertTrue("$used rebuilds for 40 moves", used <= 5)
    }

    @Test fun thePhotosBehindShowThroughWhileSwipingDown() {
        show()
        rule.onRoot().performTouchInput { down(Offset(width / 2f, height * 0.2f)); moveBy(Offset(0f, 60f)); moveBy(Offset(0f, height * 0.45f)) }
        rule.waitForIdle()
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        val red = android.graphics.Color.red(bmp.getPixel(4, 4))
        rule.onRoot().performTouchInput { cancel() }
        assertTrue("the corner is still black (red=$red)", red > 40)
    }

    @Test fun theStripAsksOnlyForNeighboursInTheSizeTheGridAlreadyHas() {
        show()
        val sizes = asked.map { it.second }.toSet()
        val far = asked.map { it.first }.filter { it < 100L + 130 || it > 100L + 175 }
        println("SMOOTH strip: sizes=$sizes far-away requests=${far.size}")
        assertEquals("far-away photos were asked for", emptyList<Long>(), far)
        assertEquals(setOf(256), sizes)
    }

    @Test fun doubleTapZoomsInSteps() {
        val zoom = ZoomState()
        rule.setContent { Box(Modifier.size(300.dp).testTag("z").onSizeChanged { zoom.size = it }.zoomable(zoom) {}) }
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("z").performTouchInput { doubleClick(center) }
        val seen = ArrayList<Float>()
        repeat(60) { rule.mainClock.advanceTimeByFrame(); rule.runOnUiThread { seen.add(zoom.scale) } }
        assertTrue("no step between 1 and 2.5: ${seen.distinct()}", seen.any { it > 1.05f && it < 2.4f })
        assertEquals(2.5f, seen.last(), 0.02f)
    }

    @Test fun aPhotoOfThisPhoneStaysOnScreenWhileTheSharpVersionLoads() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val file = java.io.File(ctx.cacheDir, "zoom-test.jpg")
        android.graphics.Bitmap.createBitmap(3200, 4000, android.graphics.Bitmap.Config.ARGB_8888).also { it.eraseColor(android.graphics.Color.GREEN) }
            .let { b -> file.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, it) } }
        // the sharp version (3000 px) is made to take three seconds, as a big photo can on a busy phone
        val slowSharp = coil3.intercept.Interceptor { chain ->
            if (chain.size.width == coil3.size.Dimension.Pixels(3000)) kotlinx.coroutines.delay(3_000)
            chain.proceed()
        }
        val env = ViewerEnv(
            previews = object : Previews { override fun url(fileId: Long, size: Int) = "http://127.0.0.1:9/p/$fileId" },
            loader = ImageLoader.Builder(ctx).components { add(slowSharp) }.build(), okHttp = okhttp3.OkHttpClient(), originalUrl = { it }, details = { null },
        )
        val library = LibraryIndex.build(listOf(AssetRow(-1, 20240101, 1, 0, null, 1, false, localUri = android.net.Uri.fromFile(file).toString())))
        rule.setContent { BookahPhotosTheme { ViewerOverlay(library, 0, env, LibraryController(), onShare = {}, onClose = {}) } }
        fun green(): Int = rule.onRoot().captureToImage().asAndroidBitmap().let { android.graphics.Color.green(it.getPixel(it.width / 2, it.height / 2)) }
        rule.waitUntil(10_000) { green() > 200 }
        rule.onRoot().performTouchInput { doubleClick(center) }
        Thread.sleep(900); rule.waitForIdle()
        assertTrue("the photo disappeared while zooming (green=${green()})", green() > 200)
    }

    private fun showForSharp(allowed: Boolean, mime: String = "image/jpeg"): MutableList<Pair<Long, Int>> {
        val fits: MutableList<Pair<Long, Int>> = Collections.synchronizedList(ArrayList())
        val env = ViewerEnv(
            previews = object : Previews {
                override fun url(fileId: Long, size: Int) = "http://127.0.0.1:9/p/$fileId"
                override fun fitUrl(fileId: Long, size: Int): String { fits.add(fileId to size); return "http://127.0.0.1:9/f/$fileId/$size" }
            },
            // every picture loads (a plain colour): without the first preview there is nothing to sharpen
            loader = ImageLoader.Builder(InstrumentationRegistry.getInstrumentation().targetContext).components {
                add(coil3.intercept.Interceptor { chain ->
                    coil3.request.SuccessResult(coil3.ColorImage(0xFF336699.toInt()), chain.request, coil3.decode.DataSource.MEMORY)
                })
            }.build(),
            okHttp = okhttp3.OkHttpClient(), originalUrl = { "http://127.0.0.1:9/o/$it" }, sharpPreviews = { allowed },
            details = { id -> dev.bookah.photos.data.AssetDetails(id, "Photos/x", mime, 1, 10, 10, null, 0, 0, false, null, null, null, null, null, null, null, 0) },
        )
        rule.setContent { BookahPhotosTheme { ViewerOverlay(lib(30), 10, env, LibraryController(), onShare = {}, onClose = {}) } }
        rule.waitForIdle(); Thread.sleep(SHARP_AFTER_MS * 3); rule.waitForIdle()
        return fits
    }

    @Test fun aPhotoTheReaderRestsOnGetsABiggerPreviewAndItsNeighboursDoNot() =
        assertEquals(listOf(110L), showForSharp(allowed = true).filter { it.second == 2048 }.map { it.first }.distinct())

    @Test fun onMobileDataTheSmallPreviewIsEnough() = assertEquals(0, showForSharp(allowed = false).count { it.second == 2048 })

    @Test fun aScanDoesNotAskForItsSlowBigPreview() = assertEquals(0, showForSharp(allowed = true, mime = "image/tiff").count { it.second == 2048 })

    @Test fun swipingAwayStopsTheBiggerPreviewThatIsStillLoading() {
        val running = Collections.synchronizedSet(HashSet<String>()); val stopped = Collections.synchronizedSet(HashSet<String>())
        val env = ViewerEnv(
            previews = object : Previews {
                override fun url(fileId: Long, size: Int) = "p/$fileId"
                override fun fitUrl(fileId: Long, size: Int) = "f/$fileId/$size"
            },
            loader = ImageLoader.Builder(InstrumentationRegistry.getInstrumentation().targetContext).components {
                add(coil3.intercept.Interceptor { chain ->
                    val what = chain.request.data.toString()
                    if (what.endsWith("/2048")) {                                  // a server that never finishes
                        running += what
                        try { kotlinx.coroutines.awaitCancellation() } finally { running -= what; stopped += what }
                    }
                    coil3.request.SuccessResult(coil3.ColorImage(0xFF336699.toInt()), chain.request, coil3.decode.DataSource.MEMORY)
                })
            }.build(),
            okHttp = okhttp3.OkHttpClient(), originalUrl = { "o/$it" },
            details = { id -> dev.bookah.photos.data.AssetDetails(id, "Photos/x", "image/jpeg", 1, 10, 10, null, 0, 0, false, null, null, null, null, null, null, null, 0) },
        )
        rule.setContent { BookahPhotosTheme { ViewerOverlay(lib(30), 10, env, LibraryController(), onShare = {}, onClose = {}) } }
        rule.waitUntil(5_000) { "f/110/2048" in running }
        rule.onRoot().performTouchInput { swipe(centerRight, centerLeft, 200) }
        rule.waitUntil(5_000) { "f/110/2048" in stopped }
        rule.waitUntil(5_000) { "f/111/2048" in running }
        assertEquals(setOf("f/111/2048"), running.toSet())
    }
}
