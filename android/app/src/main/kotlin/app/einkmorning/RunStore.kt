package app.einkmorning

import android.content.Context
import android.content.SharedPreferences
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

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

    fun configuredTime(): LocalTime = LocalTime.of(prefs.getInt("hour", 7), prefs.getInt("minute", 0))

    fun setTime(time: LocalTime) {
        prefs.edit().putInt("hour", time.hour).putInt("minute", time.minute)
            .remove("attempt_date").commit()
    }

    fun attempt(): AttemptState? {
        val date = prefs.getString("attempt_date", null) ?: return null
        return AttemptState(
            LocalDate.parse(date), Instant.ofEpochMilli(prefs.getLong("finished_at", 0)),
            prefs.getInt("retries", 0), prefs.getBoolean("needs_retry", false),
        )
    }

    fun saveAttempt(attempt: AttemptState) {
        prefs.edit().putString("attempt_date", attempt.date.toString())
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
