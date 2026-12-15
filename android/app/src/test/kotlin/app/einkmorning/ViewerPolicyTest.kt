package app.einkmorning

import android.os.FileObserver
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewerPolicyTest {
    @Test fun unpluggedDoesNotKeepScreenOn() {
        assertFalse(keepScreenOnWhilePlugged(0))
    }

    @Test fun everyPluggedSourceKeepsScreenOnIncludingCombinedFlags() {
        for (plugged in listOf(1, 2, 4, 8, 3)) assertTrue(keepScreenOnWhilePlugged(plugged))
    }

    @Test fun finalImageRenameAndCompletedWriteReload() {
        assertTrue(isDashboardReplacement(FileObserver.MOVED_TO, "dashboard.png"))
        assertTrue(isDashboardReplacement(FileObserver.CLOSE_WRITE, "dashboard.png"))
        assertTrue(isDashboardReplacement(FileObserver.MOVED_TO or FileObserver.CLOSE_WRITE, "dashboard.png"))
    }

    @Test fun temporaryAndUnrelatedPathsNeverReload() {
        for (path in listOf(".dashboard.tmp", "other.png", null)) {
            assertFalse(isDashboardReplacement(FileObserver.MOVED_TO, path))
            assertFalse(isDashboardReplacement(FileObserver.CLOSE_WRITE, path))
        }
    }

    @Test fun incompleteWritesAndReadsDoNotReload() {
        for (event in listOf(FileObserver.CREATE, FileObserver.MODIFY, FileObserver.OPEN, FileObserver.MOVED_FROM)) {
            assertFalse(isDashboardReplacement(event, "dashboard.png"))
        }
    }

    @Test fun swipeOfEightyDpInAnyDirectionExits() {
        val density = 1.875f
        val distance = 80f * density
        for ((dx, dy) in listOf(distance to 0f, -distance to 0f, 0f to distance, 0f to -distance)) {
            assertTrue(isExitSwipe(dx, dy, density))
        }
    }

    @Test fun shortDragDoesNotExit() {
        assertFalse(isExitSwipe(40f, 40f, 1.875f))
    }
}
