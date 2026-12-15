package app.einkmorning

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeParseException

data class AttemptState(
    val date: LocalDate,
    val finishedAt: Instant,
    val retriesUsed: Int,
    val needsRetry: Boolean,
)

data class NextTrigger(val time: Instant, val retryNumber: Int = 0)

/** Local time controls the alarm; the publisher's date always uses Seoul. */
fun nextTriggerTime(now: ZonedDateTime, configuredTime: LocalTime, attempt: AttemptState?): NextTrigger {
    val today = now.toLocalDate()
    if (attempt != null && attempt.date == today) {
        if (attempt.needsRetry && attempt.retriesUsed < 3) {
            val retry = attempt.finishedAt.plus(Duration.ofMinutes(30))
            val candidate = maxOf(retry, now.toInstant().plusSeconds(1))
            if (candidate.atZone(now.zone).toLocalDate() == today) {
                return NextTrigger(candidate, attempt.retriesUsed + 1)
            }
        }
        return NextTrigger(today.plusDays(1).atTime(configuredTime).atZone(now.zone).toInstant())
    }
    val scheduled = today.atTime(configuredTime).atZone(now.zone)
    return NextTrigger(
        (if (scheduled.isAfter(now)) scheduled else today.plusDays(1).atTime(configuredTime).atZone(now.zone))
            .toInstant(),
    )
}

fun isPublishedToday(date: String?, now: Instant): Boolean = try {
    date != null && LocalDate.parse(date) == now.atZone(ZoneId.of("Asia/Seoul")).toLocalDate()
} catch (_: DateTimeParseException) {
    false
}
