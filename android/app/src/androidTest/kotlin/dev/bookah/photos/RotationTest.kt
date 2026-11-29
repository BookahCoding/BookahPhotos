package dev.bookah.photos

import android.content.ComponentName
import android.content.pm.ActivityInfo
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Turning the phone must not restart the main screen (that closed the open photo). Android restarts an activity on rotation unless the manifest
 * says the app handles those changes itself, so this checks the manifest entry.
 */
class RotationTest {
    @Test fun theMainActivityHandlesRotationItselfSoAnOpenPhotoStaysOpen() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val info = ctx.packageManager.getActivityInfo(ComponentName(ctx, MainActivity::class.java), 0)
        for ((name, flag) in listOf(
            "orientation" to ActivityInfo.CONFIG_ORIENTATION, "screenSize" to ActivityInfo.CONFIG_SCREEN_SIZE,
            "smallestScreenSize" to ActivityInfo.CONFIG_SMALLEST_SCREEN_SIZE, "screenLayout" to ActivityInfo.CONFIG_SCREEN_LAYOUT,
        )) assertTrue("MainActivity handles $name changes", info.configChanges and flag != 0)
    }
}
