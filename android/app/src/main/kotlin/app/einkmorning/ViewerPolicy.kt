package app.einkmorning

import android.os.FileObserver

internal fun keepScreenOnWhilePlugged(plugged: Int): Boolean = plugged != 0

internal fun isDashboardReplacement(event: Int, path: String?): Boolean =
    path == "dashboard.png" && event and (FileObserver.MOVED_TO or FileObserver.CLOSE_WRITE) != 0

/** A drag of at least 80 dp in any direction counts as "leave the dashboard". */
internal fun isExitSwipe(dx: Float, dy: Float, density: Float): Boolean {
    val min = 80f * density
    return dx * dx + dy * dy >= min * min
}
