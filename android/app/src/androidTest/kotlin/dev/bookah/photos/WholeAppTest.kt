package dev.bookah.photos

import android.content.ContentUris
import android.content.ContentValues
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.bookah.photos.data.KeystoreSessionStore
import dev.bookah.photos.data.Session
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * The real app, from its start: phone photos (plain colours made here) and a Nextcloud address where nothing answers, so it runs as it does offline.
 * It never runs in an app where somebody is signed in, and it removes only the pictures it made.
 */
@OptIn(ExperimentalTestApi::class)
class WholeAppTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext
    private val sessions = KeystoreSessionStore(ctx)
    private val made = ArrayList<Uri>()
    private var ours = false

    private fun picture(n: Int): Long {
        val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "whole-app-test-$n-${System.nanoTime()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/BookahPhotosTest")
        })!!
        made += uri
        ctx.contentResolver.openOutputStream(uri)!!.use {
            Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF000000.toInt() or (n * 40_503)) }.compress(Bitmap.CompressFormat.JPEG, 90, it)
        }
        return ContentUris.parseId(uri)
    }

    private fun waitForTile(mediaId: Long) = rule.waitUntil("photo $mediaId in the library", 15_000) {
        rule.onAllNodesWithTag("cell-${-mediaId}").fetchSemanticsNodes().isNotEmpty()
    }

    @Before fun setUp() {
        assumeTrue("somebody is signed in here", runBlocking { sessions.load() } == null)
        ours = true
        LocalAccess.required().forEach { inst.uiAutomation.grantRuntimePermission(ctx.packageName, it) }
        runBlocking { sessions.save(Session("http://127.0.0.1:9", "nobody", "not-a-password")) }
    }

    @After fun tearDown() {
        made.forEach { ctx.contentResolver.delete(it, null, null) }
        if (ours) runBlocking { sessions.clear() }
    }

    @Test fun phonePhotosShowAtTheStartAndOnesTakenWhileTheAppWasAwayShowWhenItComesBack() {
        val before = (1..8).map(::picture)
        ActivityScenario.launch(MainActivity::class.java).use { app ->
            waitForTile(before.last())
            app.moveToState(Lifecycle.State.CREATED)                             // the home button: the app is stopped
            val taken = picture(99)
            app.moveToState(Lifecycle.State.RESUMED)
            waitForTile(taken)
        }
    }

    @Test fun collectionsFillsAndSearchOpens() {
        val last = (1..8).map(::picture).last()
        ActivityScenario.launch(MainActivity::class.java).use {
            waitForTile(last)
            rule.onNodeWithTag("search-button").performClick()
            rule.waitUntil("the search page", 10_000) { rule.onAllNodesWithTag("search-field").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithTag("search-field").performTextInput("sea")
            rule.waitForIdle()
            it.onActivity { a -> a.onBackPressedDispatcher.onBackPressed() }
            rule.waitUntil("the library again", 10_000) { rule.onAllNodesWithTag("search-field").fetchSemanticsNodes().isEmpty() }
            rule.onNodeWithContentDescription(ctx.getString(dev.bookah.photos.library.R.string.library)).performClick()
            rule.onNodeWithText(ctx.getString(R.string.collections)).performClick()
            val recent = ctx.getString(dev.bookah.photos.collections.R.string.recently_added)
            rule.waitUntil("the Recently added card", 10_000) { runCatching { rule.onNodeWithText(recent).fetchSemanticsNode() }.isSuccess }
        }
    }
}
