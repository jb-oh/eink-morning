package app.einkmorning

import android.content.Context
import android.content.SharedPreferences
import java.io.File
import java.time.Instant

data class RunStatus(
    val time: Long = 0,
    val result: String = "",
    val metaDate: String = "",
    val note: String = "",
    val nextTime: Long = 0,
)

class RunStore internal constructor(private val prefs: SharedPreferences, private val logFile: File) {
    constructor(context: Context) : this(
        context.getSharedPreferences("dashboard", Context.MODE_PRIVATE), File(context.filesDir, "run.log"),
    )

    fun attempt(): AttemptState? {
        if (!prefs.contains("attempt_slot")) return null
        return AttemptState(
            Instant.ofEpochMilli(prefs.getLong("attempt_slot", 0)), Instant.ofEpochMilli(prefs.getLong("finished_at", 0)),
            prefs.getInt("retries", 0), prefs.getBoolean("needs_retry", false),
        )
    }

    fun saveAttempt(attempt: AttemptState) {
        prefs.edit().putLong("attempt_slot", attempt.slot.toEpochMilli())
            .putLong("finished_at", attempt.finishedAt.toEpochMilli())
            .putInt("retries", attempt.retriesUsed).putBoolean("needs_retry", attempt.needsRetry).commit()
    }

    fun saveNext(trigger: NextTrigger) {
        prefs.edit().putLong("next_time", trigger.time.toEpochMilli())
            .putInt("next_retry", trigger.retryNumber).commit()
    }

    fun status() = RunStatus(
        prefs.getLong("last_time", 0), prefs.getString("result", "").orEmpty(),
        prefs.getString("meta_date", "").orEmpty(), prefs.getString("note", "").orEmpty(),
        prefs.getLong("next_time", 0),
    )

    fun redrawResult(): String = prefs.getString("redraw_result", "").orEmpty()

    fun saveRedrawResult(result: RedrawResult) {
        prefs.edit().putString("redraw_result", result.key).commit()
    }

    fun record(time: Instant, result: String, metaDate: String, note: String) {
        prefs.edit().putLong("last_time", time.toEpochMilli()).putString("result", result)
            .putString("meta_date", metaDate).putString("note", note).commit()
        // Only controlled status values and the validated public date reach this log.
        val previous = if (logFile.exists()) logFile.readLines().takeLast(199) else emptyList()
        logFile.writeText((previous + "$time result=$result date=$metaDate note=$note next=${status().nextTime}")
            .joinToString("\n", postfix = "\n"))
    }
}
