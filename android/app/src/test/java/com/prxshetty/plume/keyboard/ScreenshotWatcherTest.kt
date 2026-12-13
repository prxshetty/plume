package com.prxshetty.plume.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenshotWatcherTest {
    @Test fun mediaStoreSecondsBecomeHistoryMillis() {
        assertEquals(1_765_584_850_000L, ScreenshotRules.dateToMillis(1_765_584_850L))
    }

    @Test fun aProviderAlreadyReturningMillisIsLeftAlone() {
        val millis = 1_765_584_850_123L
        assertEquals(millis, ScreenshotRules.dateToMillis(millis))
    }

    @Test fun pixelScreenshotFolderAndNameAreRecognised() {
        assertTrue(ScreenshotRules.isScreenshot("Pictures/Screenshots", "Screenshot_20261212-185410.png"))
        assertTrue(ScreenshotRules.isScreenshot("DCIM/Screenshots", "shot.png"))
        assertTrue(ScreenshotRules.isScreenshot(null, "screenshot-1.jpg"))
    }

    @Test fun ordinaryPicturesAreNotTaken() {
        assertFalse(ScreenshotRules.isScreenshot("Pictures/Camera", "IMG_1234.jpg"))
        assertFalse(ScreenshotRules.isScreenshot("Download", "picture.png"))
        assertFalse(ScreenshotRules.isScreenshot(null, null))
    }
}
